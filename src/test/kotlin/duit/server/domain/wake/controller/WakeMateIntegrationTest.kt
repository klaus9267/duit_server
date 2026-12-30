package duit.server.domain.wake.controller

import com.ninjasquad.springmockk.MockkBean
import duit.server.application.security.DeviceSession
import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.entity.LoginDevice
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.domain.wake.service.WakeWatcher
import duit.server.infrastructure.external.firebase.FCMService
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.WakeClient
import duit.server.support.WakeClient.Alarm
import duit.server.support.WardClient
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.PATCH
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("/api/v1/wake/mates - 같이 일어나기")
class WakeMateIntegrationTest : CommittedIntegrationTestSupport() {

    @MockkBean(relaxed = true)
    private lateinit var fcmService: FCMService

    @Autowired
    private lateinit var wakeWatcher: WakeWatcher

    private val wake by lazy { WakeClient(objectMapper, entityManager, transactionTemplate, ::call, ::callFrom) }
    private val now = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS)
    private val day = now.toLocalDate().plusDays(1)
    private val phones = mutableMapOf<Long, DeviceSession>()
    private var harin: Long = 0
    private var sua: Long = 0

    /** 하린의 친구 목록에서 수아를 가리키는 번호 */
    private var suaId: Long = 0

    /** 수아의 친구 목록에서 하린을 가리키는 번호 */
    private var harinId: Long = 0

    @BeforeEach
    fun setUp() {
        harin = createWaker("강하린")
        sua = createWaker("윤수아")
        createFriendship(harin, sua).let { (mine, theirs) -> suaId = mine; harinId = theirs }
    }

    @Nested
    @DisplayName("보기")
    inner class Look {

        @Test
        fun `같은 날 같은 근무로 알람을 맡긴 친구가 서로 보이고, 일어났는지와 그 시각만 알 수 있다`() {
            assertThat(wake.mates(harin, day).toString()).isEqualTo(
                """[{"name":"윤수아","friendId":$suaId,"wardMemberId":null,"state":"BEFORE_ALARM","awakeAt":null,"canNudge":false}]"""
            )
            assertThat(names(sua)).containsExactly("강하린")

            wake.moveAlarm(sua, day, now.minusMinutes(1))
            assertThat(wake.mates(harin, day).single().run { this["state"].textValue() to this["canNudge"].booleanValue() }).isEqualTo("NO_ANSWER" to true)

            wake.answer(sua, phones.getValue(sua), day, awakeAt = now).andExpect(status().isNoContent)
            val awake = wake.mates(harin, day).single()
            assertThat(awake["state"].textValue()).isEqualTo("AWAKE")
            assertThat(awake["awakeAt"].longValue()).isEqualTo(now.toEpochMillis())
            assertThat(awake["canNudge"].booleanValue()).isFalse()
        }

        @ParameterizedTest
        @EnumSource(Reason::class)
        fun `같이 일어나는 사이가 아니면 어느 쪽에도 보이지 않는다`(reason: Reason) {
            when (reason) {
                Reason.OTHER_DUTY -> changeDuty(sua, "E")
                Reason.DAY_OFF -> listOf(harin, sua).forEach { changeDuty(it, "O") }
                Reason.NO_ALARM -> wake.handOver(sua, phones.getValue(sua))
                Reason.SWITCHED_OFF -> switchOff(sua)
                Reason.NOT_SHARING -> hideDuty(sua, from = harinId)
                Reason.BLOCKED -> call(POST, "/api/v1/user-blocks", sua, mapOf("friendId" to harinId))
                Reason.PHONE_SIGNED_OUT -> transactionTemplate.executeWithoutResult {
                    entityManager.find(LoginDevice::class.java, phones.getValue(sua).deviceId).signOut(LocalDateTime.now())
                }
            }

            assertThat(names(harin)).isEmpty()
            assertThat(names(sua)).isEmpty()
        }

        @Test
        fun `10분 넘게 답이 없는 사람도 그대로 보이고, 소식이 없으면 다음 날부터 보이지 않는다`() {
            val nextDay = day.plusDays(1)
            listOf(harin, sua).forEach {
                createDuties(it, nextDay to "D")
                wake.handOver(it, phones.getValue(it), Alarm(day, now.plusHours(1)), Alarm(nextDay, now.plusDays(1))).andExpect(status().isNoContent)
            }
            assertThat(names(harin, nextDay)).containsExactly("윤수아")

            wake.moveAlarm(sua, day, now.minusMinutes(11))
            wakeWatcher.check(wakeWatcher.findUnanswered(now), now)

            assertThat(wake.mates(harin, day).single().run { this["state"].textValue() to this["canNudge"].booleanValue() }).isEqualTo("NO_ANSWER" to true)
            assertThat(names(harin, nextDay)).isEmpty()
            assertThat(names(sua, nextDay)).containsExactly("강하린")

            wake.answer(sua, phones.getValue(sua), day).andExpect(status().isNoContent)
            assertThat(names(harin, nextDay)).containsExactly("윤수아")
        }

        @Test
        fun `병동 사람이 들어온 순서로 먼저 보이고, 그다음은 즐겨찾는 친구부터 3명까지 보인다`() {
            val ward = WardClient(objectMapper, ::call)
            val yerin = createWaker("구름이")
            val token = ward.open(yerin, myName = "강예린")
            ward.join(token, harin, "김하린").andExpect(status().isOk)
            assertThat(names(harin)).containsExactly("강예린", "윤수아")

            val minji = createWaker("박민지")
            val minjiId = createFriendship(harin, minji).first
            call(PATCH, "/api/v1/friends", harin, mapOf("friendIds" to listOf(minjiId), "favorite" to true)).andExpect(status().isNoContent)
            assertThat(names(harin)).containsExactly("강예린", "박민지", "윤수아")

            ward.join(token, createWaker("바람이"), "최유진").andExpect(status().isOk)
            assertThat(names(harin)).containsExactly("강예린", "최유진", "박민지")
            assertThat(wake.mates(harin, day).map { it["wardMemberId"].isNull to it["friendId"].isNull })
                .containsExactly(false to true, false to true, true to false)
            assertThat(names(yerin)).containsExactly("김하린", "최유진")
        }

        @Test
        fun `내가 알람을 맡기지 않은 날과 지난 날은 비어 있다`() {
            assertThat(wake.mates(harin, day.plusDays(1))).isEmpty()
            assertThat(wake.mates(harin, now.toLocalDate().minusDays(1))).isEmpty()
            assertThat(wake.mates(createUser(), day)).isEmpty()
            call(GET, "/api/v1/wake/mates", harin).andExpect(status().isBadRequest)
            call(GET, "/api/v1/wake/mates?dutyDate=$day", null).andExpect(status().isUnauthorized)
        }
    }

    @Nested
    @DisplayName("깨우기")
    inner class Nudge {

        @BeforeEach
        fun oversleep() = wake.moveAlarm(sua, day, now.minusMinutes(3))

        @Test
        fun `아직 답이 없는 사람의 폰만 울리고, 잇따라 눌러도 1분에 한 번만 울린다`() {
            createDevice(sua, pushToken = "tablet-$sua", platform = DevicePlatform.IPAD)

            repeat(2) { wake.nudge(harin, day, friendId = suaId).andExpect(status().isNoContent) }
            verifyNudged(times = 1)

            transactionTemplate.executeWithoutResult {
                entityManager.createQuery("UPDATE WakeAlarm a SET a.nudgedAt = :at WHERE a.phone.userId = :userId")
                    .setParameter("at", now.minusMinutes(1)).setParameter("userId", sua).executeUpdate()
            }
            wake.nudge(harin, day, friendId = suaId).andExpect(status().isNoContent)
            verifyNudged(times = 2)
            assertThat(messagesTo(sua)).isEmpty()
        }

        @Test
        fun `일어난 사람, 아직 울리지 않은 사람, 한참 지난 사람은 깨울 수 없다`() {
            wake.moveAlarm(sua, day, now.plusMinutes(3))
            refuse()
            wake.moveAlarm(sua, day, now.minusHours(3))
            refuse()
            wake.moveAlarm(sua, day, now.minusMinutes(3))
            wake.answer(sua, phones.getValue(sua), day)
            refuse()
        }

        @Test
        fun `알림을 끈 사람과 폰에 알릴 길이 없는 사람은 깨울 수 없다`() {
            allowPush(sua, false)
            refuse()
            allowPush(sua, true)
            assertThat(wake.mates(harin, day).single()["canNudge"].booleanValue()).isTrue()

            transactionTemplate.executeWithoutResult { entityManager.find(User::class.java, sua).deviceTokens.clear() }
            createDevice(sua, pushToken = "tablet-$sua", platform = DevicePlatform.IPAD)
            refuse()
        }

        @Test
        fun `같이 일어나는 사람이 아니면 404, 번호를 하나만 적지 않으면 400`() {
            val yujinId = createFriendship(harin, createWaker("최유진", duty = "E")).first

            wake.nudge(harin, day, friendId = yujinId).andExpect(status().isNotFound)
            wake.nudge(harin, day.plusDays(1), friendId = suaId).andExpect(status().isNotFound)
            wake.nudge(harin, day, friendId = 9_999_999).andExpect(status().isNotFound)
            wake.nudge(harin, day).andExpect(status().isBadRequest)
            wake.nudge(harin, day, friendId = suaId, wardMemberId = 1).andExpect(status().isBadRequest)
            call(POST, "/api/v1/wake/mates/nudge", null, mapOf("dutyDate" to day, "friendId" to suaId)).andExpect(status().isUnauthorized)
            verify(exactly = 0) { fcmService.sendAlarmsToComplete(any(), any(), any(), any(), any()) }
        }

        private fun refuse() {
            assertThat(wake.mates(harin, day).single()["canNudge"].booleanValue()).isFalse()
            wake.nudge(harin, day, friendId = suaId).andExpect(status().isConflict)
            verify(exactly = 0) { fcmService.sendAlarmsToComplete(any(), any(), any(), any(), any()) }
        }

        private fun verifyNudged(times: Int) = verify(timeout = 3_000, exactly = times) {
            fcmService.sendAlarmsToComplete(
                listOf("phone-$sua"), "강하린님이 깨우고 있어요", "일어났으면 알려 주세요",
                mapOf("type" to "wake_nudge", "dutyDate" to "$day", "kind" to "WAKE", "ringsAt" to "${now.minusMinutes(3).toEpochMillis()}"),
                Duration.ofMinutes(15),
            )
        }
    }

    enum class Reason { OTHER_DUTY, DAY_OFF, NO_ALARM, SWITCHED_OFF, NOT_SHARING, BLOCKED, PHONE_SIGNED_OUT }

    /** [day] 에 일하고, 그날의 알람을 맡긴 사람 */
    private fun createWaker(name: String, duty: String = "D"): Long = createUser(name).also {
        call(PUT, "/api/v1/my-profile", it, mapOf("name" to name)).andExpect(status().isOk)
        createDuties(it, day to duty)
        phones[it] = createDevice(it, pushToken = "phone-$it")
        wake.handOver(it, phones.getValue(it), Alarm(day, now.plusHours(1))).andExpect(status().isNoContent)
    }

    private fun names(userId: Long, dutyDate: LocalDate = day): List<String> = wake.mates(userId, dutyDate).map { it["name"].textValue() }

    private fun changeDuty(userId: Long, typeId: String) = sync(userId, "dutyDays", "$day", """{"typeId":"$typeId"}""")

    private fun switchOff(userId: Long) = sync(userId, "wakeAlarmSettings", "main", """{"wakesTogether":false}""")

    private fun sync(userId: Long, collection: String, key: String, value: String) {
        val change = mapOf("key" to key, "changedAt" to System.currentTimeMillis(), "value" to objectMapper.readTree(value))
        val body = mapOf("sentAt" to System.currentTimeMillis(), "changes" to mapOf(collection to listOf(change)))
        val answer = callFrom(phones.getValue(userId), POST, "/api/v1/sync", userId, body).andExpect(status().isOk).json()
        assertThat(answer["rejected"]).isEmpty()
    }

    private fun hideDuty(userId: Long, from: Long) {
        call(PATCH, "/api/v1/friends", userId, mapOf("friendIds" to listOf(from), "shares" to mapOf("duty" to false))).andExpect(status().isNoContent)
    }

    private fun allowPush(userId: Long, push: Boolean) = transactionTemplate.executeWithoutResult {
        entityManager.find(User::class.java, userId).updateSettings(AlarmSettings(push = push), autoAddBookmarkToCalendar = true)
    }
}
