package duit.server.domain.jobapplication.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.application.security.DeviceSession
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobSyncState
import duit.server.domain.job.entity.SourceType
import duit.server.domain.jobapplication.entity.JobApplication
import duit.server.domain.jobapplication.entity.JobApplicationDetail
import duit.server.domain.jobapplication.entity.JobApplicationId
import duit.server.domain.jobapplication.service.JobApplicationStore
import duit.server.domain.jobapplication.support.SelectionNotices
import duit.server.domain.user.entity.User
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod.GET
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("지원 일정")
class JobApplicationIntegrationTest : CommittedIntegrationTestSupport() {

    private val today = LocalDate.now()
    private val documentResultOn = today.plusDays(5)
    private val interviewOn = today.plusDays(9)

    private var userId = 0L
    private lateinit var phone: DeviceSession
    private lateinit var tablet: DeviceSession

    @BeforeEach
    fun setUp() {
        userId = createUser()
        phone = createDevice(userId)
        tablet = createDevice(userId)
    }

    @Nested
    @DisplayName("기기끼리 맞추기 (jobApplications)")
    inner class Sync {

        private var jobPostingId = 0L

        @BeforeEach
        fun setUp() {
            jobPostingId = createJobPosting(SelectionNotices.posting())
        }

        private fun received(): JsonNode = sync(tablet)["changes"]["jobApplications"].single()["value"]

        private fun saved(): JobApplicationDetail? = objectMapper.treeToValue(received(), JobApplicationDetail::class.java)

        @Test
        fun `적지 않은 칸은 준비 중, 공고를 따라가는 날짜, 알림 켬이다`() {
            save("""{"documentResultOn":"$documentResultOn"}""")

            assertThat(received()).isEqualTo(
                json(
                    """{"appliedOn":null,"documentResultOn":"$documentResultOn","documentResultManual":false,
                        "interviewOn":null,"interviewUntil":null,"interviewManual":false,"finalResultOn":null,"finalResultManual":false,"alarm":true}"""
                )
            )
        }

        @Test
        fun `단계와 날짜를 하나씩 고치고 비운다`() {
            save("""{"documentResultOn":"$documentResultOn"}""")
            save("""{"appliedOn":"$today"}""")
            save("""{"interviewOn":"$interviewOn","interviewUntil":"${interviewOn.plusDays(1)}","interviewManual":true}""")
            save("""{"documentResultOn":null,"documentResultManual":true,"alarm":false}""")

            assertThat(saved()).isEqualTo(
                JobApplicationDetail(
                    appliedOn = today, documentResultManual = true,
                    interviewOn = interviewOn, interviewUntil = interviewOn.plusDays(1), interviewManual = true, alarm = false,
                )
            )
        }

        @Test
        fun `수험번호와 합격 여부는 보내도 저장하지 않는다`() {
            save("""{"appliedOn":"$today","examNumber":"2027-0412","passed":true}""")

            assertThat(received().fieldNames().asSequence().toList()).containsExactlyInAnyOrder(
                "appliedOn", "documentResultOn", "documentResultManual", "interviewOn", "interviewUntil", "interviewManual",
                "finalResultOn", "finalResultManual", "alarm",
            )
        }

        @Test
        fun `목록에서 빼면 적은 것을 비우고, 되돌리면 다시 적는다`() {
            save("""{"appliedOn":"$today","interviewOn":"$interviewOn","interviewManual":true}""")
            save("null")
            assertThat(saved()).isNull()

            save("""{"alarm":false}""")
            assertThat(saved()).isEqualTo(JobApplicationDetail(alarm = false))
        }

        @Test
        fun `없는 공고와 공고가 아닌 키, 받을 수 없는 날짜는 이유와 함께 돌려주고 나머지는 저장한다`() {
            val response = sync(
                phone,
                change("9".repeat(18), """{"appliedOn":"$today"}"""),
                change("0", "{}"),
                change("abc", "{}"),
                change(jobPostingId.toString(), """{"interviewOn":"$interviewOn","interviewUntil":"$interviewOn"}"""),
                change(createJobPosting(SelectionNotices.posting()).toString(), """{"appliedOn":"어제"}"""),
                change(createJobPosting(SelectionNotices.posting()).toString(), """{"appliedOn":"$today"}"""),
            )

            assertThat(response["rejected"].map { it["message"].textValue() }).containsExactly(
                "key 는 채용공고 ID 여야 합니다",
                "key 는 채용공고 ID 여야 합니다",
                "없는 채용공고입니다",
                "interviewUntil 은 interviewOn 보다 뒤이고 14일 안이어야 합니다",
                "appliedOn: 값을 읽을 수 없습니다",
            )
            assertThat(saved()).isEqualTo(JobApplicationDetail(appliedOn = today))
        }

        @Test
        fun `정해진 수를 넘으면 받지 않는다`() {
            transactionTemplate.executeWithoutResult {
                val user = entityManager.getReference(User::class.java, userId)
                // 공고를 내려도 남는 줄이라 공고가 없어도 저장된다
                repeat(JobApplicationStore.MAX_APPLICATIONS) {
                    entityManager.persist(JobApplication(JobApplicationId(userId, 1_000_000_000L + it), user, null))
                }
            }

            assertThat(sync(phone, change(jobPostingId.toString(), "{}"))["rejected"].single()["message"].textValue())
                .isEqualTo("지원 일정에는 500곳까지 넣을 수 있습니다")
        }

        private fun save(value: String) {
            assertThat(sync(phone, change(jobPostingId.toString(), value))["rejected"]).isEmpty()
        }
    }

    @Nested
    @DisplayName("GET /api/v1/job-applications/postings")
    inner class Postings {

        @Test
        fun `지원 일정에 있는 공고의 이름과 지금 적힌 날짜를 준다`() {
            val open = apply(SelectionNotices.posting(SelectionNotices.of(documentResultOn, interviewOn), companyName = "가람대학교병원"))
            val closed = apply(SelectionNotices.posting(closesOn = today.minusDays(1), companyName = "나래병원", isActive = false))
            withSourceChecked(LocalDateTime.of(2026, 12, 27, 6, 30)) {
                call(GET, PATH, userId)
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].id").value(open.id))
                    .andExpect(jsonPath("$[0].companyName").value("가람대학교병원"))
                    .andExpect(jsonPath("$[0].title").value("2027년 신규간호사 채용"))
                    .andExpect(jsonPath("$[0].isActive").value(true))
                    .andExpect(jsonPath("$[0].expiresAt").value("${today}T00:00:00"))
                    .andExpect(jsonPath("$[0].sourceType").value("WORK24"))
                    .andExpect(jsonPath("$[0].wantedAuthNo").value(open.wantedAuthNo))
                    .andExpect(jsonPath("$[0].dtlRecrContUrl").value("https://example.com/job"))
                    .andExpect(jsonPath("$[0].checkedAt").value("2026-12-27T06:30:00"))
                    .andExpect(jsonPath("$[0].selectionSchedule.documentResultOn").value(documentResultOn.toString()))
                    .andExpect(jsonPath("$[0].selectionSchedule.interviewOn").value(interviewOn.toString()))
                    .andExpect(jsonPath("$[0].selectionSchedule.interviewUntil").value(null))
                    .andExpect(jsonPath("$[0].selectionSchedule.finalResultOn").value(null))
                    .andExpect(jsonPath("$[1].id").value(closed.id))
                    .andExpect(jsonPath("$[1].isActive").value(false))
                    // 내려간 공고는 더 확인하지 않는다
                    .andExpect(jsonPath("$[1].checkedAt").value(null))
                    .andExpect(jsonPath("$[1].selectionSchedule").value(null))
            }
        }

        @Test
        fun `목록에서 뺀 공고와 남의 공고, 지워진 공고는 주지 않는다`() {
            val removed = apply(SelectionNotices.posting())
            sync(phone, change(removed.id.toString(), "null"))
            val takenDown = apply(SelectionNotices.posting())
            transactionTemplate.executeWithoutResult { entityManager.remove(entityManager.find(JobPosting::class.java, takenDown.id)) }
            createJobPosting(SelectionNotices.posting())

            call(GET, PATH, userId).andExpect(status().isOk).andExpect(jsonPath("$.length()").value(0))
            call(GET, PATH, createUser()).andExpect(status().isOk).andExpect(jsonPath("$.length()").value(0))
        }

        @Test
        fun `로그인하지 않으면 401 이다`() {
            call(GET, PATH, userId = null).andExpect(status().isUnauthorized)
        }

        private fun apply(posting: JobPosting): JobPosting = posting.also {
            assertThat(sync(phone, change(createJobPosting(it).toString(), """{"appliedOn":"$today"}"""))["rejected"]).isEmpty()
        }

        /** 출처를 읽은 때는 출처마다 한 줄이라 다른 테스트에 남기지 않는다 */
        private fun withSourceChecked(at: LocalDateTime, block: () -> Unit) {
            transactionTemplate.executeWithoutResult { entityManager.persist(JobSyncState(SourceType.WORK24, lastSyncedAt = at, lastFullSyncAt = at)) }
            try {
                block()
            } finally {
                transactionTemplate.executeWithoutResult { entityManager.createQuery("DELETE FROM JobSyncState").executeUpdate() }
            }
        }
    }

    private fun change(key: String, value: String) = """{"key":"$key","changedAt":${System.currentTimeMillis()},"value":$value}"""

    private fun sync(device: DeviceSession, vararg changes: String): JsonNode {
        val body = """{"cursor":null,"sentAt":${System.currentTimeMillis()},"changes":{"jobApplications":[${changes.joinToString(",")}]}}"""
        return mockMvc.perform(
            post("/api/v1/sync").header("Authorization", authHeader(userId, device)).contentType(MediaType.APPLICATION_JSON).content(body)
        ).andExpect(status().isOk).json()
    }

    private fun json(text: String): JsonNode = objectMapper.readTree(text)

    private companion object {
        const val PATH = "/api/v1/job-applications/postings"
    }
}
