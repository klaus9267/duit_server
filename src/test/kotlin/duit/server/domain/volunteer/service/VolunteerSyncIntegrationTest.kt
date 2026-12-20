package duit.server.domain.volunteer.service

import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.dto.source.VolunteerDetail
import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
import duit.server.domain.volunteer.dto.source.VolunteerListing
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import duit.server.domain.volunteer.service.classify.VolunteerClassifier
import duit.server.domain.volunteer.support.VolunteerFixtures.TODAY
import duit.server.domain.volunteer.support.VolunteerFixtures.detail
import duit.server.domain.volunteer.support.VolunteerFixtures.v1365
import duit.server.domain.volunteer.support.VolunteerFixtures.vms
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("봉사 수집 — 공고 반영, 카드 묶기, DU-IT 행사 합치기")
class VolunteerSyncIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var writer: VolunteerSyncWriter

    @Autowired
    private lateinit var projector: VolunteerEventProjector

    @Autowired
    private lateinit var postingRepository: VolunteerPostingRepository

    @Autowired
    private lateinit var programRepository: VolunteerProgramRepository

    private val now: LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)

    private fun posting(source: VolunteerSource, id: String): VolunteerPosting =
        postingRepository.findBySourceAndSourceId(source, id)!!

    private fun programOf(source: VolunteerSource, id: String): VolunteerProgram =
        programRepository.findWithOrganizationById(posting(source, id).program.id!!)!!

    private fun readFirstDetail(vmsId: String, detail: VolunteerDetail) {
        writer.applyDetail(posting(VolunteerSource.VMS, vmsId).id!!, VolunteerDetailResult.Found(detail), now)
        entityManager.flush()
        entityManager.clear()
    }

    private fun sync(vararg listings: VolunteerListing) {
        listings.groupBy { it.source }.values.forEach { writer.applyListings(it, now) }
        entityManager.flush()
        entityManager.clear()
    }

    @Nested
    @DisplayName("카드 묶기")
    inner class Grouping {
        @Test
        fun `같은 기관의 회차 공고는 카드 하나 — 마감일은 가장 가까운 모집 중 회차`() {
            sync(
                v1365("1", title = "[12월] 병동 환자 식사보조 봉사", recruitEnd = TODAY.plusDays(20)),
                v1365("2", title = "[1월] 병동 환자 식사보조 봉사", recruitEnd = TODAY.plusDays(5)),
            )

            val program = programOf(VolunteerSource.V1365, "1")
            assertThat(posting(VolunteerSource.V1365, "2").program.id).isEqualTo(program.id)
            assertThat(program.openPostingCount).isEqualTo(2)
            assertThat(program.knownRecruitEndDate).isEqualTo(TODAY.plusDays(5))
            assertThat(program.category).isEqualTo(VolunteerCategory.MEDICAL_SITE)
            assertThat(program.listed).isTrue()
            assertThat(program.organization.openProgramCount).isEqualTo(1)
        }

        @Test
        fun `다음 수집에 올라온 회차도 같은 카드`() {
            sync(v1365("1", title = "[12월] 병동 환자 식사보조 봉사"))
            sync(v1365("2", title = "[1월] 병동 환자 식사보조 봉사"))

            assertThat(posting(VolunteerSource.V1365, "2").program.id).isEqualTo(posting(VolunteerSource.V1365, "1").program.id)
        }

        @Test
        fun `1365 와 VMS 에 같이 올라온 봉사는 카드 하나`() {
            sync(v1365("1"))
            sync(vms("500"))

            val program = programOf(VolunteerSource.VMS, "500")
            assertThat(program.id).isEqualTo(posting(VolunteerSource.V1365, "1").program.id)
            assertThat(program.sources).containsExactlyInAnyOrder(VolunteerSource.V1365, VolunteerSource.VMS)
        }

        @Test
        fun `기관이 다르면 제목이 같아도 따로`() {
            sync(v1365("1"))
            sync(vms("500", organization = "다른의료원"))

            assertThat(posting(VolunteerSource.VMS, "500").program.id).isNotEqualTo(posting(VolunteerSource.V1365, "1").program.id)
        }

        @Test
        fun `기관 표기가 달라도 같은 기관이면 묶는다 (대학교병원 = 대병원)`() {
            sync(v1365("1", organization = "의료법인 테스트대학교병원"))
            sync(vms("500", organization = "테스트대병원 자원봉사센터"))

            assertThat(posting(VolunteerSource.VMS, "500").program.id).isEqualTo(posting(VolunteerSource.V1365, "1").program.id)
        }

        @Test
        fun `기관 이름이 같아도 지점 번호가 다르면 따로`() {
            sync(v1365("1", title = "놀이 지도", organization = "천안시다함께돌봄센터13호점", region = WorkRegion.CHUNGNAM, sigungu = "천안시"))
            sync(vms("500", title = "놀이 지도", organization = "천안시다함께돌봄센터(15호점)", region = WorkRegion.CHUNGNAM))

            assertThat(posting(VolunteerSource.VMS, "500").program.id).isNotEqualTo(posting(VolunteerSource.V1365, "1").program.id)
        }

        @Test
        fun `VMS 목록의 지역은 믿지 않고, 상세로 안 지역이 다르면 기관 이름이 같아도 따로`() {
            sync(v1365("1", title = "경로식당 배식", organization = "청주시노인종합복지관", region = WorkRegion.CHUNGBUK, sigungu = "청주시"))
            sync(vms("500", title = "경로식당 배식", organization = "청주시노인종합복지관", region = WorkRegion.SEOUL))
            assertThat(posting(VolunteerSource.VMS, "500").program.id).isEqualTo(posting(VolunteerSource.V1365, "1").program.id)

            sync(vms("600", title = "아동 돌봄 보조", organization = "강서구다함께돌봄센터 5호점", region = WorkRegion.BUSAN))
            writer.applyDetail(
                posting(VolunteerSource.VMS, "600").id!!,
                VolunteerDetailResult.Found(detail(region = WorkRegion.BUSAN, sigungu = "강서구", address = "부산 강서구 명지국제5로 60")),
                now,
            )
            entityManager.flush()
            entityManager.clear()
            sync(v1365("2", title = "아동 돌봄 보조", organization = "다함께돌봄센터(복사골문화센터)", region = WorkRegion.GYEONGGI, sigungu = "부천시"))

            assertThat(posting(VolunteerSource.V1365, "2").program.id).isNotEqualTo(posting(VolunteerSource.VMS, "600").program.id)
        }

        @Test
        fun `기관 이름이 다르면 시군구만 같아서는 묶지 않고 도로명 주소가 같아야 묶는다`() {
            sync(vms("500", title = "어린이집 자원봉사(12/24)", organization = "진주시티프라디움어린이집", region = WorkRegion.GYEONGNAM))
            writer.applyDetail(
                posting(VolunteerSource.VMS, "500").id!!,
                VolunteerDetailResult.Found(detail(region = WorkRegion.GYEONGNAM, sigungu = "진주시", address = "경남 진주시 충의로 20")),
                now,
            )
            entityManager.flush()
            entityManager.clear()
            sync(
                v1365("1", title = "어린이집 자원봉사(12/24)", organization = "키즈아일랜드어린이집", region = WorkRegion.GYEONGNAM, sigungu = "진주시", place = "경남 진주시 진주대로 1000"),
                v1365("2", title = "어린이집 자원봉사(12/24)", organization = "프라디움 어린이집 운영위원회", region = WorkRegion.GYEONGNAM, sigungu = "진주시", place = "경상남도 진주시 충의로 20, 1층"),
            )

            val vmsProgram = posting(VolunteerSource.VMS, "500").program.id
            assertThat(posting(VolunteerSource.V1365, "1").program.id).isNotEqualTo(vmsProgram)
            assertThat(posting(VolunteerSource.V1365, "2").program.id).isEqualTo(vmsProgram)
        }

        @Test
        fun `VMS 목록의 지역이 실제와 달라 못 찾은 짝은 상세를 처음 읽은 뒤 합친다`() {
            sync(v1365("1", title = "※ 구병원과 함께하는 사랑의 빵 나눔 ※", organization = "사랑의빵나눔터"))
            sync(vms("500", title = "※ 구병원과 함께하는 사랑의 빵 나눔 ※", organization = "사랑의연탄나눔운동", region = WorkRegion.DAEJEON))
            val vmsProgramId = posting(VolunteerSource.VMS, "500").program.id!!
            assertThat(vmsProgramId).isNotEqualTo(posting(VolunteerSource.V1365, "1").program.id)
            entityManager.createNativeQuery("UPDATE volunteer_programs SET alerted_at = :at WHERE id = :id")
                .setParameter("at", now.minusHours(1)).setParameter("id", vmsProgramId).executeUpdate()

            writer.applyDetail(posting(VolunteerSource.VMS, "500").id!!, VolunteerDetailResult.Found(detail()), now)
            entityManager.flush()
            entityManager.clear()

            val program = programOf(VolunteerSource.VMS, "500")
            assertThat(program.id).isEqualTo(posting(VolunteerSource.V1365, "1").program.id)
            assertThat(program.sources).containsExactlyInAnyOrder(VolunteerSource.V1365, VolunteerSource.VMS)
            assertThat(program.alertedAt).isEqualTo(now.minusHours(1))
            assertThat(programRepository.findById(vmsProgramId)).isEmpty
        }

        @Test
        fun `목록만 보고 묶인 VMS 공고가 상세에서 다른 지역이면 떼어 낸다`() {
            sync(v1365("1", title = "아동 돌봄 보조", organization = "행복지역아동센터", region = WorkRegion.GYEONGGI, sigungu = "부천시"))
            sync(vms("500", title = "아동 돌봄 보조", organization = "행복지역아동센터", region = WorkRegion.SEOUL))
            val programId = posting(VolunteerSource.V1365, "1").program.id!!
            assertThat(posting(VolunteerSource.VMS, "500").program.id).isEqualTo(programId)

            readFirstDetail("500", detail(region = WorkRegion.BUSAN, sigungu = "강서구", address = "부산 강서구 명지국제5로 60"))

            assertThat(posting(VolunteerSource.VMS, "500").program.id).isNotEqualTo(programId)
            assertThat(programOf(VolunteerSource.V1365, "1").sources).containsExactly(VolunteerSource.V1365)
            assertThat(programOf(VolunteerSource.VMS, "500").sources).containsExactly(VolunteerSource.VMS)
        }

        @Test
        fun `회차 공고는 상세를 다 읽어 모두 다른 곳으로 나와야 함께 떼어 낸다`() {
            sync(v1365("1", title = "아동 돌봄 보조", organization = "행복지역아동센터", region = WorkRegion.GYEONGGI, sigungu = "부천시"))
            sync(
                vms("500", title = "아동 돌봄 보조 (오전)", organization = "행복지역아동센터", region = WorkRegion.SEOUL),
                vms("501", title = "아동 돌봄 보조 (오후)", organization = "행복지역아동센터", region = WorkRegion.SEOUL),
            )
            val programId = posting(VolunteerSource.V1365, "1").program.id!!
            val busan = detail(region = WorkRegion.BUSAN, sigungu = "강서구", address = "부산 강서구 명지국제5로 60")

            readFirstDetail("500", busan)
            assertThat(posting(VolunteerSource.VMS, "500").program.id).isEqualTo(programId)

            readFirstDetail("501", busan)
            val moved = posting(VolunteerSource.VMS, "500").program.id
            assertThat(moved).isNotEqualTo(programId)
            assertThat(posting(VolunteerSource.VMS, "501").program.id).isEqualTo(moved)
            assertThat(programOf(VolunteerSource.V1365, "1").sources).containsExactly(VolunteerSource.V1365)
        }

        @Test
        fun `키 규칙이 바뀌면 목록 값이 같아도 키를 고쳐 다음 회차가 같은 카드를 찾는다`() {
            sync(v1365("1"))
            entityManager.createNativeQuery("UPDATE volunteer_postings SET series_key = 'V1365|옛키|옛제목'").executeUpdate()

            sync(v1365("1"), v1365("2"))

            assertThat(posting(VolunteerSource.V1365, "1").seriesKey).isNotEqualTo("V1365|옛키|옛제목")
            assertThat(posting(VolunteerSource.V1365, "2").program.id).isEqualTo(posting(VolunteerSource.V1365, "1").program.id)
        }

        @Test
        fun `상세를 다시 읽을 때는 짝을 다시 찾지 않는다 (관리자가 떼어 낸 공고를 도로 합치지 않는다)`() {
            sync(v1365("1", title = "사랑의 빵 나눔", organization = "사랑의빵나눔터"))
            sync(vms("500", title = "사랑의 빵 나눔", organization = "사랑의연탄나눔운동", region = WorkRegion.DAEJEON))
            val postingId = posting(VolunteerSource.VMS, "500").id!!
            writer.applyDetail(postingId, VolunteerDetailResult.Found(detail(region = WorkRegion.DAEJEON, sigungu = "유성구", address = "대전 유성구 대학로 99")), now)
            entityManager.flush()
            entityManager.clear()

            writer.applyDetail(postingId, VolunteerDetailResult.Found(detail()), now)
            entityManager.flush()
            entityManager.clear()

            assertThat(posting(VolunteerSource.VMS, "500").program.id).isNotEqualTo(posting(VolunteerSource.V1365, "1").program.id)
        }
    }

    @Nested
    @DisplayName("공고 반영")
    inner class Applying {
        @Test
        fun `출처가 마감한 새 공고는 기타 분류면 버리고 상세를 읽을 분류만 남긴다`() {
            val result = writer.applyListings(
                listOf(
                    v1365("1", title = "하천 환경 정화", organization = "행복동주민센터", open = false, serviceField = "환경보호"),
                    v1365("2", open = false),
                ),
                now,
            )

            assertThat(result.created).isEqualTo(1)
            assertThat(result.skipped).isEqualTo(1)
            assertThat(postingRepository.findBySourceAndSourceId(VolunteerSource.V1365, "1")).isNull()
            assertThat(posting(VolunteerSource.V1365, "2").status).isEqualTo(VolunteerStatus.CLOSED)
        }

        @Test
        fun `목록 값이 그대로면 건너뛴다`() {
            sync(v1365("1"))

            val again = writer.applyListings(listOf(v1365("1")), now)

            assertThat(again.updated).isZero()
            assertThat(again.created).isZero()
        }

        @Test
        fun `청소년만 받는 봉사는 피드에 올리지 않는다`() {
            sync(v1365("1", adultAllowed = false, youthAllowed = true))

            val program = programOf(VolunteerSource.V1365, "1")
            assertThat(program.traits.youthOnly).isTrue()
            assertThat(program.listed).isFalse()
        }

        @Test
        fun `모집 시작 전이면 예정, 모집 중이 되면 상태를 바꾼다`() {
            sync(v1365("1", recruitStart = TODAY.plusDays(3)))
            assertThat(programOf(VolunteerSource.V1365, "1").status).isEqualTo(VolunteerStatus.UPCOMING)

            writer.refreshStatuses(now.plusDays(3))
            entityManager.flush()
            entityManager.clear()

            val program = programOf(VolunteerSource.V1365, "1")
            assertThat(program.status).isEqualTo(VolunteerStatus.OPEN)
            assertThat(program.reopenedAt).isNull()
        }
    }

    @Nested
    @DisplayName("목록에 없는 공고 마감")
    inner class Reconcile {
        @Test
        fun `목록에서 빠진 공고는 마감하고 카드도 마감`() {
            sync(v1365("1"), v1365("2", title = "외래 접수 안내 봉사"), v1365("3", title = "검진센터 안내"))

            val result = writer.closeMissing(VolunteerSource.V1365, setOf("1", "2"), now)
            entityManager.flush()
            entityManager.clear()

            assertThat(result.closed).isEqualTo(1)
            assertThat(posting(VolunteerSource.V1365, "3").status).isEqualTo(VolunteerStatus.CLOSED)
            assertThat(programOf(VolunteerSource.V1365, "3").listed).isFalse()
            assertThat(posting(VolunteerSource.V1365, "1").status).isEqualTo(VolunteerStatus.OPEN)
        }

        @Test
        fun `목록이 지금 모집 중의 절반도 안 되면 출처 사고로 보고 마감하지 않는다`() {
            sync(v1365("1"), v1365("2", title = "외래 접수 안내 봉사"), v1365("3", title = "검진센터 안내"))

            val result = writer.closeMissing(VolunteerSource.V1365, setOf("1"), now)

            assertThat(result.guarded).isTrue()
            assertThat(result.closed).isZero()
            assertThat(result.missing).isEqualTo(2)
        }

        @Test
        fun `마감한 카드가 다시 올라오면 다시 열림을 남긴다`() {
            sync(v1365("1"), v1365("2", title = "외래 접수 안내 봉사"))
            writer.closeMissing(VolunteerSource.V1365, setOf("2"), now)
            entityManager.flush()
            entityManager.clear()
            assertThat(programOf(VolunteerSource.V1365, "1").status).isEqualTo(VolunteerStatus.CLOSED)

            sync(v1365("1", recruitEnd = TODAY.plusDays(30)))

            val program = programOf(VolunteerSource.V1365, "1")
            assertThat(program.status).isEqualTo(VolunteerStatus.OPEN)
            assertThat(program.reopenedAt).isNotNull()
        }
    }

    @Nested
    @DisplayName("상세")
    inner class Detail {
        @Test
        fun `간호·의료 현장 새 공고는 상세를 바로 읽을 차례에 둔다`() {
            sync(v1365("1"), v1365("2", title = "하천 환경 정화", organization = "행복동주민센터", serviceField = "환경보호"))

            val due = writer.dueDetails(VolunteerSource.V1365, now, 10)

            assertThat(due.map { it.sourceId }).containsExactly("1")
        }

        @Test
        fun `상세를 읽으면 본문·좌표·요일·자격을 반영한다`() {
            sync(v1365("1"))
            val postingId = posting(VolunteerSource.V1365, "1").id!!

            writer.applyDetail(postingId, VolunteerDetailResult.Found(detail(requirements = "간호사 면허 소지자")), now)
            entityManager.flush()
            entityManager.clear()

            val posting = posting(VolunteerSource.V1365, "1")
            assertThat(posting.hasDetail).isTrue()
            assertThat(posting.contentKey).hasSize(64)
            assertThat(posting.detailDueAt).isEqualTo(now.plusDays(7))
            val program = programOf(VolunteerSource.V1365, "1")
            assertThat(program.latitude).isEqualTo(37.5796)
            assertThat(program.weekdays).isEqualTo("1010100")
            assertThat(program.traits.licenseRequired).isTrue()
        }

        @Test
        fun `상세가 없으면(마감·삭제) 세 번까지 다시 읽는다`() {
            sync(v1365("1"))
            val postingId = posting(VolunteerSource.V1365, "1").id!!

            repeat(3) { writer.applyDetail(postingId, VolunteerDetailResult.Missing, now) }
            entityManager.flush()
            entityManager.clear()

            val posting = posting(VolunteerSource.V1365, "1")
            assertThat(posting.detailFailures).isEqualTo(3)
            assertThat(posting.detailDueAt).isNull()
        }
    }

    @Nested
    @DisplayName("다시 분류")
    inner class Reclassify {
        @Test
        fun `분류 규칙이 바뀌면 예전 규칙으로 분류한 공고를 마감 전 공고부터 다시 분류하고 카드에 반영한다`() {
            sync(
                v1365("1", title = "[1월] 사랑의 빵 나눔", organization = "사랑의빵나눔터"),
                v1365("2", title = "※ 구병원과 함께하는 사랑의 빵 나눔 ※", organization = "사랑의빵나눔터"),
            )
            entityManager.createNativeQuery("UPDATE volunteer_postings SET classifier_version = 1, category = 'MEDICAL_SITE'").executeUpdate()
            entityManager.createNativeQuery("UPDATE volunteer_postings SET status = 'CLOSED' WHERE source_id = '1'").executeUpdate()
            entityManager.createNativeQuery("UPDATE volunteer_programs SET category = 'MEDICAL_SITE'").executeUpdate()
            entityManager.flush()
            entityManager.clear()

            assertThat(writer.reclassifyOutdated(now, limit = 1)).isEqualTo(1)
            entityManager.flush()
            entityManager.clear()

            assertThat(posting(VolunteerSource.V1365, "2").classifierVersion).isEqualTo(VolunteerClassifier.VERSION)
            assertThat(posting(VolunteerSource.V1365, "2").category).isEqualTo(VolunteerCategory.OTHER)
            assertThat(programOf(VolunteerSource.V1365, "2").category).isEqualTo(VolunteerCategory.OTHER)
            assertThat(posting(VolunteerSource.V1365, "1").classifierVersion).isLessThan(VolunteerClassifier.VERSION)

            assertThat(writer.reclassifyOutdated(now)).isEqualTo(1)
            assertThat(writer.reclassifyOutdated(now)).isZero()
        }
    }

    @Nested
    @DisplayName("DU-IT 봉사 행사")
    inner class DuitEvents {
        private fun volunteerEvent(title: String, uri: String, hostName: String = "테스트대학교병원") =
            TestFixtures.event(
                title = title,
                uri = uri,
                eventType = "VOLUNTEER",
                status = EventStatus.RECRUITING,
                statusGroup = EventStatusGroup.ACTIVE,
                recruitmentStartAt = now.minusDays(1),
                recruitmentEndAt = now.plusDays(10),
                startAt = now.plusDays(14),
                endAt = now.plusDays(14),
                host = TestFixtures.host(name = hostName).also(entityManager::persist),
                thumbnail = "https://cdn.example.com/poster.png",
            ).also(entityManager::persist)

        @Test
        fun `행사 링크가 1365 공고면 그 공고의 카드에 붙는다`() {
            sync(v1365("3516760"))
            val event = volunteerEvent("간호학생 봉사단 모집", "https://www.1365.go.kr/vols/P9210/partcptn/timeCptn.do?type=show&progrmRegistNo=3516760")
            entityManager.flush()

            projector.project(now)
            entityManager.flush()
            entityManager.clear()

            val program = programOf(VolunteerSource.V1365, "3516760")
            assertThat(program.eventId).isEqualTo(event.id)
            assertThat(program.sources).containsExactlyInAnyOrder(VolunteerSource.DUIT, VolunteerSource.V1365)
            assertThat(program.thumbnail).isEqualTo("https://cdn.example.com/poster.png")
        }

        @Test
        fun `행사가 먼저 있으면 나중에 들어온 공고가 행사 카드에 붙는다`() {
            val event = volunteerEvent("병동 환자 식사보조 봉사", "https://hospital.example.com/volunteer")
            entityManager.flush()
            projector.project(now)
            entityManager.flush()
            entityManager.clear()

            sync(v1365("1"))

            assertThat(programOf(VolunteerSource.V1365, "1").eventId).isEqualTo(event.id)
        }

        @Test
        fun `공고와 맞지 않는 행사는 따로 카드가 된다`() {
            val event = volunteerEvent("지역 아동센터 학습 멘토링", "https://center.example.com")
            entityManager.flush()

            val result = projector.project(now)
            entityManager.flush()
            entityManager.clear()

            assertThat(result.events).isEqualTo(1)
            val program = programRepository.findAllWithEvent().single { it.eventId == event.id }
            assertThat(program.sources).containsExactly(VolunteerSource.DUIT)
            assertThat(program.status).isEqualTo(VolunteerStatus.OPEN)
        }
    }
}
