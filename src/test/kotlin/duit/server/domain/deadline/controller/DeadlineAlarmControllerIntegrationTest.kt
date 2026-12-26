package duit.server.domain.deadline.controller

import duit.server.domain.deadline.support.DeadlineFixtures
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate

@DisplayName("마감 알림 API")
class DeadlineAlarmControllerIntegrationTest : IntegrationTestSupport() {

    private val today = LocalDate.now()
    private lateinit var user: User

    @BeforeEach
    fun setUp() {
        user = TestFixtures.user(nickname = "마감알림", providerId = "deadline-api", deviceToken = "deadline-api-token").also(entityManager::persist)
        entityManager.flush()
    }

    @Nested
    @DisplayName("GET·PUT /api/v1/deadline-alarms/settings")
    inner class Settings {

        private fun read(userId: Long = user.id!!): ResultActions =
            mockMvc.perform(get("/api/v1/deadline-alarms/settings").header("Authorization", authHeader(userId)))

        private fun save(body: String): ResultActions = mockMvc.perform(
            put("/api/v1/deadline-alarms/settings")
                .header("Authorization", authHeader(user.id!!))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        )

        private fun body(daysBefore: String = "[3, 1]", hour: String = "9", applicationStart: String = "true", postingChanged: String = "true") =
            """{"daysBefore": $daysBefore, "hour": $hour, "applicationStart": $applicationStart, "postingChanged": $postingChanged}"""

        @Test
        fun `저장한 적이 없으면 기본값을 준다`() {
            read()
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.daysBefore", contains(3, 1)))
                .andExpect(jsonPath("$.hour").value(9))
                .andExpect(jsonPath("$.applicationStart").value(true))
                .andExpect(jsonPath("$.postingChanged").value(true))
        }

        @Test
        fun `저장한 값을 돌려주고 다음 조회에도 그대로다`() {
            save(body(daysBefore = "[0, 7, 0, 1]", hour = "20", applicationStart = "false", postingChanged = "false"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.daysBefore", contains(7, 1, 0)))
                .andExpect(jsonPath("$.hour").value(20))

            read()
                .andExpect(jsonPath("$.daysBefore", contains(7, 1, 0)))
                .andExpect(jsonPath("$.hour").value(20))
                .andExpect(jsonPath("$.applicationStart").value(false))
                .andExpect(jsonPath("$.postingChanged").value(false))

            // 두 번째 저장은 있던 행을 고친다
            save(body(daysBefore = "[]", hour = "12")).andExpect(status().isOk).andExpect(jsonPath("$.daysBefore", empty<Int>()))
            read()
                .andExpect(jsonPath("$.daysBefore", empty<Int>()))
                .andExpect(jsonPath("$.hour").value(12))
                .andExpect(jsonPath("$.applicationStart").value(true))
        }

        @Test
        fun `다른 사용자의 설정은 바뀌지 않는다`() {
            val other = TestFixtures.user(nickname = "다른 사용자", providerId = "deadline-api-other").also(entityManager::persist)
            entityManager.flush()

            save(body(hour = "12")).andExpect(status().isOk)

            read(other.id!!).andExpect(jsonPath("$.hour").value(9))
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(
            delimiter = '|',
            value = [
                "[2] | 9",
                "[3, 14] | 9",
                "[-1] | 9",
                "[3, null] | 9",
                "[3] | 10",
                "[3] | 0",
                "[3] | 21",
            ],
        )
        fun `고를 수 없는 날이나 시각은 400 이고 저장하지 않는다`(daysBefore: String, hour: String) {
            save(body(daysBefore = daysBefore, hour = hour))
                .andExpect(status().isBadRequest)
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))

            read().andExpect(jsonPath("$.daysBefore", contains(3, 1))).andExpect(jsonPath("$.hour").value(9))
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(
            strings = [
                """{"hour": 9, "applicationStart": true, "postingChanged": true}""",
                """{"daysBefore": [3], "applicationStart": true, "postingChanged": true}""",
                """{"daysBefore": [3], "hour": 9, "postingChanged": true}""",
                """{"daysBefore": [3], "hour": 9, "applicationStart": true}""",
                """{"daysBefore": [3,3,3,3,3,3,3,3,3,3,3], "hour": 9, "applicationStart": true, "postingChanged": true}""",
            ],
        )
        fun `빠진 값이 있거나 목록이 너무 길면 400 이다`(body: String) {
            save(body).andExpect(status().isBadRequest).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        }

        @Test
        fun `형식이 다르면 400 이다`() {
            save(body(hour = "\"아홉\"")).andExpect(status().isBadRequest)
            save(body(daysBefore = "3.5")).andExpect(status().isBadRequest)
        }

        @Test
        fun `로그인하지 않으면 401 이다`() {
            mockMvc.perform(get("/api/v1/deadline-alarms/settings")).andExpect(status().isUnauthorized)
            mockMvc.perform(put("/api/v1/deadline-alarms/settings").contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isUnauthorized)
        }
    }

    @Nested
    @DisplayName("GET /api/v1/deadline-alarms/upcoming")
    inner class Upcoming {

        private fun upcoming(size: Int? = null): ResultActions = mockMvc.perform(
            get("/api/v1/deadline-alarms/upcoming")
                .header("Authorization", authHeader(user.id!!))
                .apply { size?.let { param("size", it.toString()) } }
        )

        private fun bookmarkJobClosing(daysLater: Long, companyName: String = "가람대학교병원") =
            TestFixtures.jobPosting(companyName = companyName, expiresAt = today.plusDays(daysLater).atStartOfDay())
                .also(entityManager::persist)
                .also { entityManager.persist(TestFixtures.jobBookmark(user, it)) }

        @Test
        fun `가까운 것부터 이름과 무엇을 알리는지 준다`() {
            val host = TestFixtures.host(name = "가람간호학회").also(entityManager::persist)
            val event = DeadlineFixtures.openEvent(host, recruitmentStartAt = today.plusDays(2).atTime(14, 0)).also(entityManager::persist)
            entityManager.persist(TestFixtures.bookmark(user, event))
            val job = bookmarkJobClosing(daysLater = 6)
            entityManager.flush()

            upcoming()
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].at").value("${today.plusDays(2)}T09:00:00"))
                .andExpect(jsonPath("$[0].kind").value("APPLICATION_START"))
                .andExpect(jsonPath("$[0].title").value("중환자간호 실무 세미나"))
                .andExpect(jsonPath("$[0].body").value("접수 시작"))
                .andExpect(jsonPath("$[0].target.targetType").value("EVENT"))
                .andExpect(jsonPath("$[0].target.id").value(event.id))
                .andExpect(jsonPath("$[1].at").value("${today.plusDays(3)}T09:00:00"))
                .andExpect(jsonPath("$[1].kind").value("DEADLINE"))
                .andExpect(jsonPath("$[1].title").value("가람대학교병원"))
                .andExpect(jsonPath("$[1].body").value("채용 마감 3일 전"))
                .andExpect(jsonPath("$[1].target.targetType").value("JOB_POSTING"))
                .andExpect(jsonPath("$[1].target.id").value(job.id))
                .andExpect(jsonPath("$[2].body").value("채용 마감 하루 전"))
        }

        @Test
        fun `크기를 주지 않으면 다섯 개다`() {
            (5L..9L).forEach { bookmarkJobClosing(it) }
            entityManager.flush()

            upcoming().andExpect(jsonPath("$.length()").value(5))
            upcoming(size = 20).andExpect(jsonPath("$.length()").value(10))
            upcoming(size = 1).andExpect(jsonPath("$.length()").value(1))
        }

        @Test
        fun `북마크가 없으면 빈 목록이다`() {
            upcoming().andExpect(status().isOk).andExpect(jsonPath("$.length()").value(0))
        }

        @ParameterizedTest
        @ValueSource(ints = [0, -1, 21])
        fun `크기가 1~20 밖이면 400 이다`(size: Int) {
            upcoming(size).andExpect(status().isBadRequest).andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        }

        @Test
        fun `로그인하지 않으면 401 이다`() {
            mockMvc.perform(get("/api/v1/deadline-alarms/upcoming")).andExpect(status().isUnauthorized)
        }
    }
}
