package duit.server.domain.alarm.controller

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.deadline.support.DeadlineFixtures
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.host.entity.Host
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultHandlers.print
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("Alarm API 통합 테스트")
class AlarmControllerIntegrationTest : IntegrationTestSupport() {

    private lateinit var user: User
    private lateinit var otherUser: User
    private lateinit var host: Host
    private lateinit var event: Event
    private lateinit var unreadAlarm: Alarm
    private lateinit var readAlarm: Alarm

    @BeforeEach
    fun setUp() {
        user = TestFixtures.user(nickname = "알람유저", providerId = "alarm-provider")
        entityManager.persist(user)

        otherUser = TestFixtures.user(nickname = "다른유저", providerId = "other-provider")
        entityManager.persist(otherUser)

        host = TestFixtures.host(name = "알람테스트주최")
        entityManager.persist(host)

        event = TestFixtures.event(
            title = "알람 테스트 행사",
            host = host,
            status = EventStatus.ACTIVE,
            statusGroup = EventStatusGroup.ACTIVE
        )
        entityManager.persist(event)

        unreadAlarm = TestFixtures.alarm(user = user, event = event, type = AlarmType.EVENT_START, isRead = false)
        readAlarm = TestFixtures.alarm(user = user, event = event, type = AlarmType.RECRUITMENT_END, isRead = true)
        entityManager.persist(unreadAlarm)
        entityManager.persist(readAlarm)

        entityManager.flush()
        entityManager.clear()
    }

    @Nested
    @DisplayName("GET /api/v1/alarms - 알림 목록 조회")
    inner class GetAlarmsTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("전체 알림 목록을 조회한다")
            fun getAllAlarms() {
                mockMvc.perform(
                    get("/api/v1/alarms")
                        .header("Authorization", authHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(2))
                    .andExpect(jsonPath("$.content[0].type").exists())
                    .andExpect(jsonPath("$.content[0].isRead").exists())
                    .andExpect(jsonPath("$.content[0].event").exists())
                    .andExpect(jsonPath("$.content[0].event.title").value("알람 테스트 행사"))
            }

            @Test
            @DisplayName("읽지 않은 알림만 필터링하여 조회한다")
            fun getUnreadAlarms() {
                mockMvc.perform(
                    get("/api/v1/alarms")
                        .header("Authorization", authHeader(user.id!!))
                        .param("isRead", "false")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(1))
            }

            @Test
            @DisplayName("읽은 알림만 필터링하여 조회한다")
            fun getReadAlarms() {
                mockMvc.perform(
                    get("/api/v1/alarms")
                        .header("Authorization", authHeader(user.id!!))
                        .param("isRead", "true")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(1))
            }

            @Test
            @DisplayName("페이지네이션으로 조회한다")
            fun getAlarmsWithPagination() {
                mockMvc.perform(
                    get("/api/v1/alarms")
                        .header("Authorization", authHeader(user.id!!))
                        .param("page", "0")
                        .param("size", "1")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.pageInfo.totalElements").value(2))
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("인증 없이 접근하면 401을 반환한다")
            fun unauthorized() {
                mockMvc.perform(get("/api/v1/alarms"))
                    .andDo(print())
                    .andExpect(status().isUnauthorized)
            }
        }
    }

    @Nested
    @DisplayName("GET /api/v2/alarms - 알림 목록 조회 V2")
    inner class GetAlarmsV2Tests {

        @Test
        @DisplayName("구독 알람은 알림을 울린 구독 대상 이름을 함께 준다. 북마크 알람은 null")
        fun subscriptionLabel() {
            val subscriptionAlarm = TestFixtures.alarm(
                user = user,
                event = event,
                type = AlarmType.EVENT_SUBSCRIPTION_KEYWORD,
                subscriptionLabel = "AI 컨퍼런스",
            )
            entityManager.persist(subscriptionAlarm)
            entityManager.flush()
            entityManager.clear()

            mockMvc.perform(
                get("/api/v2/alarms")
                    .header("Authorization", authHeader(user.id!!))
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.content[?(@.id == ${subscriptionAlarm.id})].subscriptionLabel").value("AI 컨퍼런스"))
                .andExpect(jsonPath("$.content[?(@.id == ${unreadAlarm.id})].subscriptionLabel").value(org.hamcrest.Matchers.contains(org.hamcrest.Matchers.nullValue())))
        }
    }

    @Nested
    @DisplayName("알림함에 주는 종류 - 앱이 아는 것만")
    inner class InboxTypesTests {

        private val eventTypes = listOf("EVENT_START", "RECRUITMENT_END")
        private val v2Types = eventTypes + "JOB_SUBSCRIPTION_KEYWORD"
        private val volunteerTypes = listOf("VOLUNTEER_RECRUITMENT_END", "VOLUNTEER_RECRUITMENT_START")
        private val addedTypes = listOf("EVENT_CHANGED", "JOB_CHANGED", "JOB_RECRUITMENT_END", "JOB_RECRUITMENT_START")

        private lateinit var message: Alarm

        @BeforeEach
        fun setUpAlarms() {
            val owner = entityManager.getReference(User::class.java, user.id)
            val job = TestFixtures.jobPosting(companyName = "가람대학교병원").also(entityManager::persist)
            val organization = DeadlineFixtures.organization().also(entityManager::persist)
            val program = DeadlineFixtures.program(organization).also(entityManager::persist)
            val target = entityManager.getReference(Event::class.java, event.id)
            listOf(
                Alarm(user = owner, event = target, type = AlarmType.EVENT_CHANGED, title = "모집 마감일이 바뀌었어요", body = "12월 30일 → 1월 6일"),
                Alarm(user = owner, jobPosting = job, type = AlarmType.JOB_SUBSCRIPTION_KEYWORD, subscriptionLabel = "간호사"),
                Alarm(user = owner, jobPosting = job, type = AlarmType.JOB_CHANGED, title = "지원 자격이 바뀌었어요", body = "간호사 채용"),
                Alarm(user = owner, jobPosting = job, type = AlarmType.JOB_RECRUITMENT_START, title = "가람대학교병원 접수가 시작됐어요"),
                Alarm(user = owner, volunteerProgram = program, type = AlarmType.VOLUNTEER_RECRUITMENT_START),
                Alarm(user = owner, volunteerProgram = program, type = AlarmType.VOLUNTEER_RECRUITMENT_END, title = "병동 식사 보조 봉사 마감 하루 전"),
            ).forEach(entityManager::persist)
            // 글 알람만의 종류가 아직 없어 있는 종류를 빌려 쓴다
            message = Alarm(user = owner, type = AlarmType.JOB_RECRUITMENT_END, title = "새 공지가 올라왔어요", body = "눌러서 확인해 보세요", link = "/notices/7")
                .also(entityManager::persist)
            entityManager.flush()
            entityManager.clear()
        }

        private fun request(path: String, vararg params: Pair<String, String>) = mockMvc.perform(
            get(path).header("Authorization", authHeader(user.id!!)).apply { params.forEach { (name, value) -> param(name, value) } }
        ).andExpect(status().isOk)

        private fun ResultActions.andExpectTypes(types: List<String>) = this
            .andExpect(jsonPath("$.content[*].type", containsInAnyOrder(*types.toTypedArray())))
            .andExpect(jsonPath("$.pageInfo.totalElements").value(types.size))

        @Test
        fun `V1 은 행사 알람 가운데 예전부터 있던 종류만 준다`() {
            request("/api/v1/alarms").andExpectTypes(eventTypes)
            request("/api/v1/alarms", "isRead" to "false").andExpectTypes(listOf("EVENT_START"))
        }

        @Test
        fun `V2 는 기본으로 예전부터 있던 행사와 채용 구독 알람만 준다`() {
            request("/api/v2/alarms").andExpectTypes(v2Types)
            request("/api/v2/alarms", "isRead" to "true").andExpectTypes(listOf("RECRUITMENT_END"))
        }

        @Test
        fun `includeVolunteer 는 봉사 알람만 더 준다`() {
            request("/api/v2/alarms", "includeVolunteer" to "true").andExpectTypes(v2Types + volunteerTypes)
        }

        @Test
        fun `includeAll 은 종류를 거르지 않고, 글만 있는 알람은 대상 없이 준다`() {
            request("/api/v2/alarms", "includeAll" to "true")
                .andExpectTypes(v2Types + volunteerTypes + addedTypes)
                .andExpect(jsonPath("$.content[?(@.id == ${message.id})].target", contains(nullValue())))
                .andExpect(jsonPath("$.content[?(@.id == ${message.id})].title", contains("새 공지가 올라왔어요")))
                .andExpect(jsonPath("$.content[?(@.id == ${message.id})].body", contains("눌러서 확인해 보세요")))
                .andExpect(jsonPath("$.content[?(@.id == ${message.id})].link", contains("/notices/7")))
                .andExpect(jsonPath("$.content[?(@.type == 'EVENT_CHANGED')].body", contains("12월 30일 → 1월 6일")))
                .andExpect(jsonPath("$.content[?(@.type == 'EVENT_CHANGED')].target.event.title", contains("알람 테스트 행사")))
                .andExpect(jsonPath("$.content[?(@.type == 'JOB_CHANGED')].target.jobPosting.company.corpNm", contains("가람대학교병원")))
                .andExpect(jsonPath("$.content[?(@.type == 'EVENT_START')].title", contains(nullValue())))
            request("/api/v2/alarms", "includeAll" to "true", "isRead" to "true").andExpectTypes(listOf("RECRUITMENT_END"))
        }

        @Test
        fun `모집 시작과 마감을 늘 내일이라고 적는 앱에는 그 말이 맞는 것만 준다`() {
            val today = LocalDate.now()
            fun alarm(type: AlarmType, startsOn: LocalDate? = null, endsOn: LocalDate, title: String?): Long {
                val target = DeadlineFixtures.openEvent(
                    host = entityManager.getReference(Host::class.java, host.id),
                    recruitmentStartAt = startsOn?.atTime(10, 0),
                    recruitmentEndAt = endsOn.atTime(18, 0),
                ).also(entityManager::persist)
                val owner = entityManager.getReference(User::class.java, user.id)
                return Alarm(user = owner, event = target, type = type, title = title).also(entityManager::persist).id!!
            }

            val dayBefore = alarm(AlarmType.RECRUITMENT_END, endsOn = today.plusDays(1), title = "세미나 마감 하루 전")
            // 글이 없는 알람은 모두 하루 전에 올리던 때의 것이다
            val formerly = alarm(AlarmType.RECRUITMENT_END, endsOn = today.minusDays(20), title = null)
            val wronglyTomorrow = listOf(
                alarm(AlarmType.RECRUITMENT_END, endsOn = today.plusDays(3), title = "세미나 마감 3일 전"),
                alarm(AlarmType.RECRUITMENT_END, endsOn = today, title = "세미나 오늘 마감"),
                alarm(AlarmType.RECRUITMENT_START, startsOn = today, endsOn = today.plusDays(1), title = "세미나 접수가 시작됐어요"),
            )
            entityManager.flush()
            entityManager.clear()

            fun ResultActions.andExpectEventAlarms(ids: List<Long>) = this
                .andExpect(jsonPath("$.content[?(@.type =~ /RECRUITMENT_.*/)].id", containsInAnyOrder(*(ids + readAlarm.id!!).map(Long::toInt).toTypedArray())))

            request("/api/v1/alarms").andExpectEventAlarms(listOf(dayBefore, formerly))
            request("/api/v2/alarms").andExpectEventAlarms(listOf(dayBefore, formerly))
            request("/api/v2/alarms", "includeVolunteer" to "true").andExpectEventAlarms(listOf(dayBefore, formerly) + wronglyTomorrow)
        }

        @Test
        fun `다시 올린 알람이 맨 위에 온다`() {
            entityManager.find(Alarm::class.java, readAlarm.id).raiseAgain(LocalDateTime.now().plusMinutes(1), "중환자간호 세미나 마감 하루 전")
            entityManager.flush()
            entityManager.clear()

            request("/api/v2/alarms", "includeVolunteer" to "true")
                .andExpect(jsonPath("$.content[0].id").value(readAlarm.id))
                .andExpect(jsonPath("$.content[0].isRead").value(false))
                .andExpect(jsonPath("$.content[0].title").value("중환자간호 세미나 마감 하루 전"))
            request("/api/v2/alarms", "includeVolunteer" to "true", "sortDirection" to "ASC").andExpect(jsonPath("$.content[4].id").value(readAlarm.id))
        }

        @Test
        fun `모두 읽음은 내 알람을 종류와 상관없이 한 번에 읽는다`() {
            val others = TestFixtures.alarm(
                user = entityManager.getReference(User::class.java, otherUser.id),
                event = entityManager.getReference(Event::class.java, event.id),
            ).also(entityManager::persist)
            entityManager.flush()

            mockMvc.perform(patch("/api/v1/alarms/read-all").header("Authorization", authHeader(user.id!!))).andExpect(status().isNoContent)

            request("/api/v2/alarms", "includeAll" to "true", "isRead" to "false").andExpect(jsonPath("$.pageInfo.totalElements").value(0))
            entityManager.clear()
            assertThat(entityManager.find(Alarm::class.java, others.id).isRead).isFalse()
        }
    }

    @Nested
    @DisplayName("POST /api/v1/alarms/test/* - 푸시 시험은 관리자만 (행사를 북마크한 모든 사용자에게 푸시가 간다)")
    inner class PushTestTests {

        private fun sendTest(path: String, token: String?) = mockMvc.perform(
            post("/api/v1/alarms/test/$path")
                .param("title", "제목").param("body", "본문")
                .param("alarmType", AlarmType.EVENT_START.name).param("eventId", event.id.toString())
                .apply { token?.let { header("Authorization", it) } }
        )

        @Test
        fun `로그인하지 않았으면 401, 일반 사용자와 소셜 로그인한 관리자는 403`() {
            entityManager.persist(TestFixtures.admin(user = otherUser))
            entityManager.persist(TestFixtures.bookmark(user = otherUser, event = event))
            entityManager.flush()

            listOf("custom", "custom2").forEach { path ->
                sendTest(path, null).andExpect(status().isUnauthorized)
                sendTest(path, authHeader(user.id!!)).andExpect(status().isForbidden)
                sendTest(path, authHeader(otherUser.id!!)).andExpect(status().isForbidden)
            }

            val alarms = entityManager.createQuery("SELECT a FROM Alarm a WHERE a.user.id = :id", Alarm::class.java)
                .setParameter("id", otherUser.id).resultList
            assertThat(alarms).isEmpty()
        }

        @Test
        fun `관리자는 부를 수 있다`() {
            entityManager.persist(TestFixtures.admin(user = otherUser))
            entityManager.flush()

            // 권한은 지나갔고, 받을 기기가 없어서 거절된다
            listOf("custom", "custom2").forEach { path ->
                sendTest(path, adminAuthHeader(otherUser.id!!)).andExpect(status().isConflict)
            }
        }
    }

    @Nested
    @DisplayName("PATCH /api/v1/alarms/{alarmId}/read - 알림 읽음 처리")
    inner class MarkAsReadTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("알림을 읽음 처리한다")
            fun markAsRead() {
                mockMvc.perform(
                    patch("/api/v1/alarms/{alarmId}/read", unreadAlarm.id!!)
                        .header("Authorization", authHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isNoContent)
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("존재하지 않는 alarmId로 요청하면 에러를 반환한다")
            fun notFoundAlarm() {
                mockMvc.perform(
                    patch("/api/v1/alarms/{alarmId}/read", 999999)
                        .header("Authorization", authHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isBadRequest)
            }

            @Test
            @DisplayName("다른 유저의 알림을 읽음 처리하면 에러를 반환한다")
            fun otherUsersAlarm() {
                mockMvc.perform(
                    patch("/api/v1/alarms/{alarmId}/read", unreadAlarm.id!!)
                        .header("Authorization", authHeader(otherUser.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isBadRequest)
            }

            @Test
            @DisplayName("인증 없이 접근하면 401을 반환한다")
            fun unauthorized() {
                mockMvc.perform(patch("/api/v1/alarms/{alarmId}/read", unreadAlarm.id!!))
                    .andDo(print())
                    .andExpect(status().isUnauthorized)
            }
        }
    }

    @Nested
    @DisplayName("PATCH /api/v1/alarms/read-all - 전체 알림 읽음 처리")
    inner class MarkAllAsReadTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("전체 알림을 읽음 처리한다")
            fun markAllAsRead() {
                mockMvc.perform(
                    patch("/api/v1/alarms/read-all")
                        .header("Authorization", authHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isNoContent)
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("인증 없이 접근하면 401을 반환한다")
            fun unauthorized() {
                mockMvc.perform(patch("/api/v1/alarms/read-all"))
                    .andDo(print())
                    .andExpect(status().isUnauthorized)
            }
        }
    }

    @Nested
    @DisplayName("DELETE /api/v1/alarms/{alarmId} - 알림 삭제")
    inner class DeleteAlarmTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("알림을 삭제한다")
            fun deleteAlarm() {
                mockMvc.perform(
                    delete("/api/v1/alarms/{alarmId}", readAlarm.id!!)
                        .header("Authorization", authHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isNoContent)
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("존재하지 않는 alarmId로 요청하면 에러를 반환한다")
            fun notFoundAlarm() {
                mockMvc.perform(
                    delete("/api/v1/alarms/{alarmId}", 999999)
                        .header("Authorization", authHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isBadRequest)
            }

            @Test
            @DisplayName("다른 유저의 알림을 삭제하면 에러를 반환한다")
            fun otherUsersAlarm() {
                mockMvc.perform(
                    delete("/api/v1/alarms/{alarmId}", readAlarm.id!!)
                        .header("Authorization", authHeader(otherUser.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isBadRequest)
            }

            @Test
            @DisplayName("인증 없이 접근하면 401을 반환한다")
            fun unauthorized() {
                mockMvc.perform(delete("/api/v1/alarms/{alarmId}", unreadAlarm.id!!))
                    .andDo(print())
                    .andExpect(status().isUnauthorized)
            }
        }
    }

    @Nested
    @DisplayName("DELETE /api/v1/alarms - 알림 전체 삭제")
    inner class DeleteAllAlarmsTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("전체 알림을 삭제한다")
            fun deleteAllAlarms() {
                mockMvc.perform(
                    delete("/api/v1/alarms")
                        .header("Authorization", authHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isNoContent)
            }

            @Test
            @DisplayName("읽은 알림만 삭제한다")
            fun deleteReadOnlyAlarms() {
                mockMvc.perform(
                    delete("/api/v1/alarms")
                        .header("Authorization", authHeader(user.id!!))
                        .param("readOnly", "true")
                )
                    .andDo(print())
                    .andExpect(status().isNoContent)
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("인증 없이 접근하면 401을 반환한다")
            fun unauthorized() {
                mockMvc.perform(delete("/api/v1/alarms"))
                    .andDo(print())
                    .andExpect(status().isUnauthorized)
            }
        }
    }
}
