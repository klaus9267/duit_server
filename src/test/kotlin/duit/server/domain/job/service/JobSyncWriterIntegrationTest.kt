package duit.server.domain.job.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.job.dto.JobDeadline
import duit.server.domain.job.dto.JobDeadlineChange
import duit.server.domain.job.dto.JobPostingChange
import duit.server.domain.job.dto.JobPostingResponse
import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.FacilityType
import duit.server.domain.job.entity.JobBookmark
import duit.server.domain.job.entity.JobCareer
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.JobShiftTime
import duit.server.domain.job.entity.JobTraits
import duit.server.domain.job.entity.SourceType
import duit.server.domain.job.repository.JobPostingRepository
import duit.server.infrastructure.external.job.dto.CompanyFetchResult
import duit.server.infrastructure.external.job.dto.JobFetchBatch
import duit.server.infrastructure.external.job.dto.JobFetchResult
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@DisplayName("JobSyncWriter 통합 테스트")
class JobSyncWriterIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var writer: JobSyncWriter

    @Autowired
    private lateinit var jobPostingRepository: JobPostingRepository

    private val deadline = LocalDate.now().plusDays(7).atStartOfDay()
    private val posted = LocalDate.now().minusDays(2).atStartOfDay()

    private fun work24(externalId: String, title: String, companyName: String) = JobFetchResult(
        externalId = externalId,
        isActive = true,
        detail = JobPostingWork24Detail(
            wantedTitle = title,
            jobsCd = "304000",
            receiptCloseDt = deadline.format(DateTimeFormatter.BASIC_ISO_DATE),
            expiresAt = deadline,
            postedAt = posted,
        ),
        company = CompanyFetchResult(businessNumber = "biz-$externalId", corpNm = companyName),
    )

    private fun alio(serialNumber: Long, title: String, institutionName: String) = JobFetchResult(
        externalId = "ALIO-$serialNumber",
        isActive = true,
        detail = JobPostingWork24Detail(
            jobsNm = "간호사",
            wantedTitle = title,
            receiptCloseDt = deadline.format(DateTimeFormatter.BASIC_ISO_DATE),
            expiresAt = deadline,
            postedAt = posted,
            regionCd = "R3011",
            empTpCd = "R1040",
        ),
        company = CompanyFetchResult(corpNm = institutionName),
    )

    private fun complete(vararg results: JobFetchResult) =
        JobFetchBatch(results.toList(), results.mapTo(mutableSetOf(), JobFetchResult::externalId), isCompleteSnapshot = true)

    // 저장한 공고의 updatedAt 보다 뒤여야 누락 공고 비활성화 대상이 된다
    private fun later() = LocalDateTime.now().plusMinutes(1)

    @Test
    fun `출처별로 반영하고 고용24와 겹치는 잡알리오 공고를 목록에서 숨겼다가 고용24 공고가 내려가면 다시 보인다`() {
        val work24Created = writer.write(
            SourceType.WORK24,
            complete(
                work24("K-SAKHALIN", "대한적십자사 인천사할린동포복지회관 비정규직(간호사) 직원채용을 아래와 같이 공고합니다.", "인천사할린동포복지회관"),
                work24("K-OTHER", "부평 요양병원 간호사 모집", "부평요양병원"),
            ),
            later(),
        ).createdIds
        val alioCreated = writer.write(
            SourceType.ALIO,
            complete(
                alio(306545, "대한적십자사 인천사할린동포복지회관 계약직원(간호사) 채용 공고_육아휴직 대체", "대한적십자사"),
                alio(306804, "인천혈액원 비정규직 한시적근로 간호사 모집 공고", "대한적십자사"),
            ),
            later(),
        ).createdIds
        assertThat(work24Created).hasSize(2)
        assertThat(alioCreated).hasSize(2)

        val sakhalinWork24 = jobPostingRepository.findAllByWantedAuthNoIn(listOf("K-SAKHALIN")).single()
        val sakhalinAlio = jobPostingRepository.findAllByWantedAuthNoIn(listOf("ALIO-306545")).single()
        assertThat(sakhalinAlio.sourceType).isEqualTo(SourceType.ALIO)

        assertThat(writer.refreshDuplicates()).isEqualTo(mapOf(sakhalinAlio.id to sakhalinWork24.id))
        assertThat(listedAuthNos("인천")).containsExactlyInAnyOrder("K-SAKHALIN", "ALIO-306804")

        // 고용24 snapshot 에서 사할린 공고가 빠지면 고용24 공고만 내려가고, 잡알리오 공고는 다시 목록에 나온다
        writer.write(SourceType.WORK24, complete(work24("K-OTHER", "부평 요양병원 간호사 모집", "부평요양병원")), later())
        assertThat(jobPostingRepository.findById(sakhalinAlio.id!!).orElseThrow().isActive).isTrue()

        assertThat(writer.refreshDuplicates()).isEmpty()
        assertThat(jobPostingRepository.findById(sakhalinAlio.id!!).orElseThrow().duplicateOfId).isNull()
        assertThat(listedAuthNos("인천")).containsExactlyInAnyOrder("ALIO-306545", "ALIO-306804")
    }

    @Test
    fun `반영할 때 기관 종류·경력·근무를 읽어 두고, 글이 바뀌면 다시 읽는다`() {
        fun result(career: String, hours: String) = work24("K-TRAITS", "병동 간호사 모집", "듀잇요양병원").let {
            it.copy(detail = it.detail.copy(enterTpNm = career, workdayWorkhrCont = hours))
        }
        fun traits() = jobPostingRepository.findAllByWantedAuthNoIn(listOf("K-TRAITS")).single().traits

        writer.write(SourceType.WORK24, complete(result("신입", "3교대")), later())
        assertThat(traits()).isEqualTo(
            JobTraits(
                facilityType = FacilityType.CARE_HOSPITAL,
                careerBits = JobCareer.bitsOf(listOf(JobCareer.GRADUATE, JobCareer.ENTRY)),
                shiftBits = JobShiftTime.bitsOf(listOf(JobShiftTime.entries.toSet())),
            )
        )

        writer.write(SourceType.WORK24, complete(result("경력 (최소3년) 필수", "상근")), later())
        assertThat(traits()).isEqualTo(
            JobTraits(
                facilityType = FacilityType.CARE_HOSPITAL,
                careerBits = JobCareer.bitsOf(listOf(JobCareer.THREE_TO_FIVE)),
                shiftBits = JobShiftTime.bitsOf(listOf(setOf(JobShiftTime.DAY))),
            )
        )
    }

    @Test
    fun `다시 읽으면 달라진 공고만 고치고 수정 시각은 그대로 둔다`() {
        writer.write(
            SourceType.WORK24,
            complete(work24("K-STALE", "병동 간호사 모집", "듀잇병원"), work24("K-SAME", "병동 간호사 모집", "듀잇의원")),
            later(),
        )
        val (stale, same) = listOf("K-STALE", "K-SAME")
            .map { jobPostingRepository.findAllByWantedAuthNoIn(listOf(it)).single() }
        val before = stale.updatedAt
        val traits = requireNotNull(stale.traits)

        // 예전 규칙으로 읽은 값과, 전환 중 이전 버전 서버가 넣어 비어 있는 값
        jobPostingRepository.updateTraits(listOf(stale.id!!), FacilityType.OTHER, careerBits = 0, shiftBits = 0)
        assertThat(writer.findIdsToReadTraits()).contains(stale.id, same.id)
        assertThat(writer.refreshTraits(listOf(stale.id!!, same.id!!))).isEqualTo(1)

        val refreshed = jobPostingRepository.findById(stale.id!!).orElseThrow()
        assertThat(refreshed.traits).isEqualTo(traits)
        assertThat(refreshed.updatedAt).isCloseTo(before, within(1, ChronoUnit.MILLIS))
        assertThat(writer.refreshTraits(listOf(stale.id!!, same.id!!))).isZero()
    }

    @Test
    fun `내려간 공고는 아직 읽지 않았을 때만 다시 읽는다`() {
        val unread = TestFixtures.jobPosting(isActive = false).also(entityManager::persist)
        val read = TestFixtures.jobPosting(isActive = false).also(entityManager::persist)
        entityManager.flush()
        writer.refreshTraits(listOf(read.id!!))

        assertThat(writer.findIdsToReadTraits()).contains(unread.id).doesNotContain(read.id)
    }

    @Test
    fun `저장된 공고와 마감이나 자격이 달라진 공고를 돌려주고, 같은 글을 다시 읽거나 띄어쓰기만 다르면 돌려주지 않는다`() {
        val original = work24("K-CHANGED", "병동 간호사 모집", "듀잇병원").let {
            it.copy(detail = it.detail.copy(certificate = "간호사 면허", enterTpNm = "신입"))
        }
        fun sync(detail: JobPostingWork24Detail): List<JobPostingChange> =
            writer.write(SourceType.WORK24, complete(original.copy(detail = detail)), later()).changes.also {
                entityManager.flush()
                entityManager.clear()
            }

        assertThat(sync(original.detail)).isEmpty()
        assertThat(sync(original.detail)).isEmpty()
        assertThat(sync(original.detail.copy(certificate = " 간호사  면허. "))).isEmpty()

        val id = jobPostingRepository.findAllByWantedAuthNoIn(listOf("K-CHANGED")).single().id!!
        val extended = deadline.plusDays(7)
        val changed = original.detail.copy(
            receiptCloseDt = extended.format(DateTimeFormatter.BASIC_ISO_DATE),
            expiresAt = extended,
            enterTpNm = "경력 (최소3년) 필수",
        )
        assertThat(sync(changed)).containsExactly(
            JobPostingChange(
                jobPostingId = id,
                deadline = JobDeadlineChange(
                    before = JobDeadline(CloseType.FIXED, deadline.toLocalDate()),
                    after = JobDeadline(CloseType.FIXED, extended.toLocalDate()),
                ),
                requirementsChanged = true,
            )
        )
        assertThat(sync(changed)).isEmpty()
    }

    private fun hospital(
        id: String,
        title: String,
        hospitalName: String,
        address: String,
        expiresAt: LocalDateTime? = deadline,
        hints: Set<Long> = emptySet(),
    ) = JobFetchResult(
        externalId = id,
        isActive = true,
        detail = JobPostingWork24Detail(
            jobsNm = "간호사",
            wantedTitle = title,
            receiptCloseDt = expiresAt?.format(DateTimeFormatter.BASIC_ISO_DATE) ?: "채용시까지",
            expiresAt = expiresAt,
            postedAt = posted,
            workRegion = address,
        ),
        company = CompanyFetchResult(corpNm = hospitalName, corpAddr = address, homePg = "https://hospital.example/"),
        duplicateHintIds = hints,
    )

    @Test
    fun `처음 본 날을 등록일로 넣은 공고를 표시해 두고, 등록일을 알게 되면 날짜와 함께 고친다`() {
        val id = "HOSP-0000000000000000000000e1"
        val undated = hospital(id, "병동 간호사 채용", "한림병원", "인천광역시 계양구 장제로 722", expiresAt = null)
        fun sync(detail: JobPostingWork24Detail): JobPostingResponse {
            writer.write(SourceType.HOSPITAL, complete(undated.copy(detail = detail)), later())
            entityManager.flush()
            entityManager.clear()
            return JobPostingResponse.from(jobPostingRepository.findAllByWantedAuthNoIn(listOf(id)).single())
        }

        assertThat(sync(undated.detail.copy(postedAtEstimated = true)).postedAtEstimated).isTrue()

        val known = sync(undated.detail.copy(postedAt = posted.minusYears(1)))
        assertThat(known.postedAtEstimated).isFalse()
        assertThat(known.postedAt).isEqualTo(posted.minusYears(1))
        assertThat(known.applicationStartOn).isNull()

        // 접수 시작일은 나중에 알게 되거나 미뤄질 수 있다
        val opensOn = LocalDate.now().plusDays(3)
        assertThat(sync(undated.detail.copy(applicationStartOn = opensOn)).applicationStartOn).isEqualTo(opensOn)
        assertThat(sync(undated.detail.copy(applicationStartOn = opensOn.plusDays(1))).applicationStartOn).isEqualTo(opensOn.plusDays(1))
    }

    @Test
    fun `게시 중단된 병원 공고는 북마크·알람과 함께 지우고, 빠진 공고로 세지 않는다`() {
        val ids = (1..3).map { "HOSP-00000000000000000000000$it" }
        writer.write(
            SourceType.HOSPITAL,
            complete(*ids.map { hospital(it, "병동 간호사 채용 $it", "서울아산병원", "서울특별시 송파구 올림픽로43길 88") }.toTypedArray()),
            later(),
        )
        val withdrawn = jobPostingRepository.findAllByWantedAuthNoIn(ids.take(2))
        val kept = jobPostingRepository.findAllByWantedAuthNoIn(ids.drop(1)).single { it.wantedAuthNo == ids[2] }
        val user = TestFixtures.user(providerId = "takedown-user").also(entityManager::persist)
        withdrawn.forEach { posting ->
            entityManager.persist(JobBookmark(user = user, jobPosting = posting))
            entityManager.persist(Alarm(user = user, jobPosting = posting, type = AlarmType.JOB_SUBSCRIPTION_KEYWORD))
        }
        entityManager.persist(JobBookmark(user = user, jobPosting = kept))
        entityManager.flush()
        entityManager.clear()

        // 두 공고가 한꺼번에 빠져도 급감으로 보지 않고 남은 공고로 정합화한다. 모르는 ID 는 건너뛴다
        val outcome = writer.write(
            SourceType.HOSPITAL,
            complete(hospital(ids[2], "병동 간호사 채용 ${ids[2]}", "서울아산병원", "서울특별시 송파구 올림픽로43길 88"))
                .copy(removedExternalIds = ids.take(2).toSet() + "HOSP-0000000000000000000000ff"),
            later(),
        )
        entityManager.flush()
        entityManager.clear()

        assertThat(outcome.snapshotDrop).isNull()
        assertThat(jobPostingRepository.findAllByWantedAuthNoIn(ids).map { it.wantedAuthNo }).containsExactly(ids[2])
        assertThat(rowCount("SELECT count(*) FROM job_bookmarks WHERE job_posting_id IN (:ids)", withdrawn.map { it.id!! })).isZero()
        assertThat(rowCount("SELECT count(*) FROM alarms WHERE job_posting_id IN (:ids)", withdrawn.map { it.id!! })).isZero()
        assertThat(rowCount("SELECT count(*) FROM job_bookmarks WHERE job_posting_id IN (:ids)", listOf(kept.id!!))).isOne()

        // 불완전한 snapshot 이어도 지운다
        writer.write(
            SourceType.HOSPITAL,
            JobFetchBatch(emptyList(), emptySet(), isCompleteSnapshot = false, removedExternalIds = setOf(ids[2])),
            later(),
        )
        entityManager.flush()
        assertThat(jobPostingRepository.findAllByWantedAuthNoIn(ids)).isEmpty()
    }

    private fun rowCount(sql: String, ids: List<Long>): Long =
        (entityManager.createNativeQuery(sql).setParameter("ids", ids).singleResult as Number).toLong()

    @Test
    fun `병원 공고는 알려 준 공고나 규칙으로 고용24·잡알리오와 겹치면 숨기고, 이름이 같은 다른 지역 병원은 다른 회사로 둔다`() {
        writer.write(
            SourceType.WORK24,
            complete(
                work24("K-AMC", "서울아산병원 2027년 신규간호사 채용", "재단법인 아산사회복지재단"),
                work24("K-JUNGANG", "중앙병원 병동 간호사 모집", "중앙병원"),
            ),
            later(),
        )
        writer.write(SourceType.ALIO, complete(alio(401, "국립중앙의료원 간호사 채용 공고", "국립중앙의료원")), later())
        val amc = jobPostingRepository.findAllByWantedAuthNoIn(listOf("K-AMC")).single()
        val nmc = jobPostingRepository.findAllByWantedAuthNoIn(listOf("ALIO-401")).single()
        val seoulJungang = jobPostingRepository.findAllByWantedAuthNoIn(listOf("K-JUNGANG")).single().company!!
        seoulJungang.corpAddr = "서울특별시 중구 을지로 1"
        entityManager.flush()

        writer.write(
            SourceType.HOSPITAL,
            complete(
                // 서퍼가 같은 공고라고 알려 줬고 마감일이 하루 다르다
                hospital(
                    "HOSP-000000000000000000000001",
                    "2027년도 신규 간호사 공개채용",
                    "서울아산병원",
                    "서울특별시 송파구 올림픽로43길 88",
                    expiresAt = deadline.plusDays(1),
                    hints = setOf(amc.id!!),
                ),
                // 알려 준 공고는 없지만 마감일·기관·제목이 잡알리오 공고와 같다
                hospital("HOSP-000000000000000000000002", "국립중앙의료원 간호사 채용 공고", "국립중앙의료원", "서울특별시 중구 을지로 245"),
                hospital("HOSP-000000000000000000000003", "경력 간호사 수시 채용", "중앙병원", "제주특별자치도 제주시 연북로 1"),
            ),
            later(),
        )
        val hospitalPostings = jobPostingRepository
            .findAllByWantedAuthNoIn((1..3).map { "HOSP-00000000000000000000000$it" })
            .associateBy { it.wantedAuthNo.last() }
        assertThat(hospitalPostings.getValue('1').duplicateHintIds).containsExactly(amc.id)

        assertThat(writer.refreshDuplicates()).isEqualTo(
            mapOf(hospitalPostings.getValue('1').id to amc.id, hospitalPostings.getValue('2').id to nmc.id)
        )
        assertThat(listedAuthNos("간호")).containsExactlyInAnyOrder(
            "K-AMC",
            "K-JUNGANG",
            "ALIO-401",
            "HOSP-000000000000000000000003",
        )

        // 이름만 같은 제주 병원은 서울 회사에 잇지 않는다. 같은 지역의 이름이 같은 회사(잡알리오가 만든 국립중앙의료원)는 잇는다
        entityManager.clear()
        val jejuJungang = jobPostingRepository.findById(hospitalPostings.getValue('3').id!!).orElseThrow().company!!
        assertThat(jejuJungang.id).isNotEqualTo(seoulJungang.id)
        assertThat(jejuJungang.corpAddr).isEqualTo("제주특별자치도 제주시 연북로 1")
        assertThat(jobPostingRepository.findById(hospitalPostings.getValue('2').id!!).orElseThrow().company!!.id)
            .isEqualTo(jobPostingRepository.findById(nmc.id!!).orElseThrow().company!!.id)
    }

    @Test
    fun `이름으로 이은 병원 프로필은 사업자번호가 있는 회사 정보를 덮지 않고 빈 칸만 채운다`() {
        writer.write(SourceType.WORK24, complete(work24("K-SNUH", "서울대학교병원 간호사 채용", "서울대학교병원")), later())
        val company = jobPostingRepository.findAllByWantedAuthNoIn(listOf("K-SNUH")).single().company!!
        company.homePg = "http://www.snuh.org"
        entityManager.flush()

        writer.write(
            SourceType.HOSPITAL,
            complete(hospital("HOSP-000000000000000000000004", "신규간호사 채용", "서울대학교병원", "서울특별시 종로구 대학로 101")),
            later(),
        )
        entityManager.clear()

        val linked = jobPostingRepository.findAllByWantedAuthNoIn(listOf("HOSP-000000000000000000000004")).single().company!!
        assertThat(linked.id).isEqualTo(company.id)
        assertThat(linked.homePg).isEqualTo("http://www.snuh.org")
        assertThat(linked.corpAddr).isEqualTo("서울특별시 종로구 대학로 101")
        assertThat(linked.businessNumber).isEqualTo("biz-K-SNUH")
    }

    private fun listedAuthNos(searchKeyword: String): List<String> {
        val body = mockMvc.perform(get("/api/v1/job-postings").param("searchKeyword", searchKeyword).param("size", "50"))
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString
        return objectMapper.readTree(body).get("content").map { it.get("wantedAuthNo").asText() }
    }
}
