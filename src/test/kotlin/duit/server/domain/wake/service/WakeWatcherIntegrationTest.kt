package duit.server.domain.wake.service

import com.ninjasquad.springmockk.MockkBean
import duit.server.application.security.DeviceSession
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.entity.LoginDevice
import duit.server.domain.duty.entity.DutyDay
import duit.server.domain.duty.entity.DutyDayDetail
import duit.server.domain.duty.entity.DutyDayId
import duit.server.domain.wake.entity.WakeAlarmKind
import duit.server.infrastructure.external.firebase.FCMService
import duit.server.infrastructure.external.firebase.SilentPushType
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.WakeClient
import duit.server.support.WakeClient.Alarm
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("WakeWatcher - 알람에 답이 없는 사람 챙기기")
class WakeWatcherIntegrationTest : CommittedIntegrationTestSupport() {

    @MockkBean(relaxed = true)
    private lateinit var fcmService: FCMService

    @Autowired
    private lateinit var wakeWatcher: WakeWatcher

    private val wake by lazy { WakeClient(objectMapper, entityManager, transactionTemplate, ::call, ::callFrom) }
    private val now = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS)
    private val today = now.toLocalDate()
    private var harin: Long = 0
    private var sua: Long = 0

    /** 하린의 친구 목록에서 수아를 가리키는 번호 */
    private var suaId: Long = 0
    private lateinit var phone: DeviceSession

    @BeforeEach
    fun setUp() {
        harin = createUser("하린")
        sua = createUser("수아")
        call(PUT, "/api/v1/my-profile", harin, mapOf("name" to "강하린"))
        call(PUT, "/api/v1/my-profile", sua, mapOf("name" to "윤수아"))
        phone = createDevice(harin, pushToken = "phone-$harin")
        createDevice(sua, pushToken = "phone-$sua")
        suaId = createFriendship(harin, sua).first
        createDuties(harin, today to "D", today.plusDays(1) to "D")
        wake.handOver(harin, phone, Alarm(today, now.plusHours(1)), Alarm(today.plusDays(1), now.plusDays(1))).andExpect(status().isNoContent)
    }

    @Nested
    @DisplayName("깨워 주기로 한 사람")
    inner class Helper {

        @BeforeEach
        fun choose() {
            wake.ask(harin, friendId = suaId).andExpect(status().isOk)
            wake.accept(sua).andExpect(status().isNoContent)
        }

        @Test
        fun `10분 동안 답이 없으면 한 번 알린다`() {
            wake.moveAlarm(harin, today, now)

            watch(now.plusMinutes(9))
            assertThat(noticesTo(sua)).isEmpty()
            watch(now.plusMinutes(10))
            watch(now.plusMinutes(11))

            val notice = messagesTo(sua).single { it.type == AlarmType.WAKE_NO_ANSWER }
            assertThat(notice.title).isEqualTo("강하린님이 아직 답이 없어요")
            assertThat(notice.body).isEqualTo("알람 시각에서 10분이 지났어요. 전화로 한 번 깨워 주세요")
            assertThat(notice.link).isEqualTo("/wake/requests")
            val request = wake.requests(sua).single()
            assertThat(request["lastAlert"]["alertedAt"].longValue()).isEqualTo(now.plusMinutes(10).toEpochMillis())
            assertThat(request["lastAlert"]["awakeAt"].isNull).isTrue()
            verify(timeout = 3_000, exactly = 1) {
                fcmService.sendAlarmsToComplete(
                    listOf("phone-$sua"), notice.title!!, notice.body!!,
                    match { it["type"] == "wake_no_answer" && it["requestId"] == request["id"].asText() && it["ringsAt"] == "${now.toEpochMillis()}" },
                    Duration.ofHours(1),
                )
            }
            assertThat(noticesTo(harin)).isEmpty()
        }

        @Test
        fun `알린 뒤에 일어나면 일어났다고도 한 번 알린다`() {
            wake.moveAlarm(harin, today, now.minusMinutes(10))
            watch(now)

            repeat(2) { wake.answer(harin, phone, today, awakeAt = now).andExpect(status().isNoContent) }

            assertThat(noticesTo(sua)).containsExactly(AlarmType.WAKE_NO_ANSWER, AlarmType.WAKE_ANSWERED)
            assertThat(messagesTo(sua).last().title).isEqualTo("강하린님이 일어났어요")
            assertThat(wake.requests(sua).single()["lastAlert"]["awakeAt"].longValue()).isEqualTo(now.toEpochMillis())
        }

        @Test
        fun `한참 뒤에 답한 것까지 알리지는 않는다`() {
            wake.moveAlarm(harin, today, now.minusMinutes(10))
            watch(now)
            update("UPDATE WakeAlarm a SET a.checkedAt = :at WHERE a.phone.userId = :userId AND a.checkedAt IS NOT NULL", harin, now.minusHours(3))

            wake.answer(harin, phone, today).andExpect(status().isNoContent)

            assertThat(noticesTo(sua)).containsExactly(AlarmType.WAKE_NO_ANSWER)
        }

        @Test
        fun `이미 답했으면 아무에게도 알리지 않는다`() {
            wake.moveAlarm(harin, today, now.minusMinutes(10))
            wake.answer(harin, phone, today).andExpect(status().isNoContent)

            watch(now)

            assertThat(noticesTo(sua)).isEmpty()
        }

        @ParameterizedTest
        @EnumSource(Change::class)
        fun `이제 부탁할 사이가 아니거나 깨울 까닭이 없으면 알리지 않는다`(change: Change) {
            wake.moveAlarm(harin, today, now.minusMinutes(10))

            when (change) {
                Change.RELEASED -> wake.release(harin)
                Change.STOPPED -> wake.decline(sua)
                Change.UNFRIENDED -> call(DELETE, "/api/v1/friends/$suaId", harin)
                Change.BLOCKED_BY_HELPER -> call(POST, "/api/v1/user-blocks", sua, mapOf("friendId" to friendIdOf(sua)))
                Change.DUTY_REMOVED -> removeDuty()
                Change.DUTY_TURNED_NIGHT -> turnToNight(today)
                Change.PHONE_SIGNED_OUT -> signOut(phone)
            }
            watch(now)

            assertThat(noticesTo(sua)).isEmpty()
        }

        @Test
        fun `받아 주지 않은 사람에게는 알리지 않는다`() {
            val yujin = createUser("유진")
            wake.ask(harin, friendId = createFriendship(harin, yujin).first).andExpect(status().isOk)
            wake.moveAlarm(harin, today, now.minusMinutes(10))

            watch(now)

            assertThat(noticesTo(yujin)).containsExactly(AlarmType.WAKE_HELP_REQUEST)
            assertThat(noticesTo(sua)).isEmpty()
        }

        @Test
        fun `나이트를 마치고 자다 일어나는 알람은 알리지 않지만, 그 뒤의 출근 알람은 알린다`() {
            turnToNight(today)
            wake.handOver(harin, phone, Alarm(today, now.plusHours(1), WakeAlarmKind.AFTER_NIGHT), Alarm(today.plusDays(1), now.plusDays(1)))
            wake.moveAlarm(harin, today, now.minusMinutes(10), WakeAlarmKind.AFTER_NIGHT)

            watch(now)
            assertThat(noticesTo(sua)).isEmpty()

            watch(now.plusDays(1).plusMinutes(10))
            assertThat(noticesTo(sua)).containsExactly(AlarmType.WAKE_NO_ANSWER)
        }

        @Test
        fun `근무가 없어진 날의 알람에 답이 없었어도 다음 출근 알람은 알린다`() {
            wake.moveAlarm(harin, today, now.minusMinutes(10))
            removeDuty()
            watch(now)
            assertThat(noticesTo(sua)).isEmpty()

            watch(now.plusDays(1).plusMinutes(10))
            assertThat(noticesTo(sua)).containsExactly(AlarmType.WAKE_NO_ANSWER)
        }

        @Test
        fun `폰에서 소식이 없어도 깨워 줄 사람을 새로 정하면 그 사람에게 한 번 알린다`() {
            wake.handOver(harin, phone, *(0L..2L).map { Alarm(today.plusDays(it), now.plusDays(it).plusHours(1)) }.toTypedArray())
            createDuties(harin, today.plusDays(2) to "D")
            wake.moveAlarm(harin, today, now.minusMinutes(10))
            watch(now)

            val yujin = createUser("유진")
            wake.ask(harin, friendId = createFriendship(harin, yujin).first).andExpect(status().isOk)
            wake.accept(yujin).andExpect(status().isNoContent)
            (1L..2L).forEach { watch(now.plusDays(it).plusHours(1).plusMinutes(10)) }

            assertThat(noticesTo(sua)).containsExactly(AlarmType.WAKE_NO_ANSWER)
            assertThat(noticesTo(yujin)).containsExactly(AlarmType.WAKE_HELP_REQUEST, AlarmType.WAKE_NO_ANSWER)
        }

        @Test
        fun `서버가 멈춰 한 시간이 지난 알람은 이제 알리지 않는다`() {
            wake.moveAlarm(harin, today, now.minusMinutes(61))
            watch(now)
            assertThat(noticesTo(sua)).isEmpty()

            wake.moveAlarm(harin, today, now.minusMinutes(60))
            watch(now)
            assertThat(noticesTo(sua)).containsExactly(AlarmType.WAKE_NO_ANSWER)
        }

        @ParameterizedTest
        @EnumSource(Contact::class)
        fun `답이 없던 폰에서 소식이 없으면 다음 알람부터는 알리지 않고, 소식이 오면 다시 알린다`(contact: Contact) {
            wake.moveAlarm(harin, today, now.minusMinutes(10))
            watch(now)

            when (contact) {
                Contact.NOTHING -> Unit
                Contact.OPENED_APP -> callFrom(phone, POST, "/api/v1/sync", harin, mapOf("sentAt" to System.currentTimeMillis(), "opened" to true))
                Contact.ANSWERED_LATE -> wake.answer(harin, phone, today)
                Contact.HANDED_OVER -> wake.handOver(harin, phone, Alarm(today.plusDays(1), now.plusDays(1)))
            }
            watch(now.plusDays(1).plusMinutes(10))

            assertThat(noticesTo(sua).filter { it == AlarmType.WAKE_NO_ANSWER }).hasSize(if (contact == Contact.NOTHING) 1 else 2)
        }

        private fun friendIdOf(userId: Long): Long =
            call(GET, "/api/v1/friends", userId).json().single()["id"].longValue()
    }

    @Nested
    @DisplayName("태블릿이 대신 울리기")
    inner class Tablet {

        private lateinit var iPad: DeviceSession

        @BeforeEach
        fun useTablets() {
            iPad = createDevice(harin, pushToken = "ipad-$harin", platform = DevicePlatform.IPAD)
            createDevice(harin, pushToken = "tab-$harin", platform = DevicePlatform.ANDROID_TABLET)
            wake.moveAlarm(harin, today, now.minusMinutes(10))
        }

        @Test
        fun `켜 두면 폰이 답이 없을 때 태블릿만 울리고, 답하면 멈춘다`() {
            changeSettings("""{"ringsOnTablet":true}""")

            watch(now)
            verify(timeout = 3_000, exactly = 1) {
                fcmService.sendAlarmsToComplete(
                    match { it.toSet() == tablets }, "일어날 시간이에요", "폰이 답이 없어서 태블릿이 대신 울려요",
                    mapOf("type" to "wake_ring", "dutyDate" to "$today", "kind" to "WAKE", "ringsAt" to "${now.minusMinutes(10).toEpochMillis()}"),
                    Duration.ofMinutes(15),
                )
            }

            wake.answer(harin, phone, today).andExpect(status().isNoContent)
            verify(timeout = 3_000, exactly = 1) { fcmService.sendSilently(match { it.toSet() == tablets }, SilentPushType.AWAKE) }
        }

        @Test
        fun `나이트 뒤의 알람도 울리고, 폰이 며칠째 조용해도 울린다`() {
            changeSettings("""{"ringsOnTablet":true}""")
            turnToNight(today.plusDays(1))
            wake.handOver(harin, phone, Alarm(today.plusDays(1), now.plusDays(1), WakeAlarmKind.AFTER_NIGHT))

            watch(now)
            watch(now.plusDays(1).plusMinutes(10))

            verify(timeout = 3_000, exactly = 2) { fcmService.sendAlarmsToComplete(match { it.toSet() == tablets }, any(), any(), any(), any()) }
        }

        @Test
        fun `꺼 두었거나 근무가 없어졌으면 울리지 않는다`() {
            watch(now)
            wake.answer(harin, phone, today)

            changeSettings("""{"ringsOnTablet":true}""")
            wake.handOver(harin, phone, Alarm(today, now.plusHours(2)))
            wake.moveAlarm(harin, today, now.minusMinutes(10))
            removeDuty()
            watch(now)

            verify(exactly = 0) { fcmService.sendAlarmsToComplete(any(), any(), any(), any(), any()) }
            verify(exactly = 0) { fcmService.sendSilently(any(), SilentPushType.AWAKE) }
        }

        private val tablets get() = setOf("ipad-$harin", "tab-$harin")

        private fun changeSettings(settings: String) {
            val change = mapOf("key" to "main", "changedAt" to System.currentTimeMillis(), "value" to objectMapper.readTree(settings))
            val body = mapOf("sentAt" to System.currentTimeMillis(), "changes" to mapOf("wakeAlarmSettings" to listOf(change)))
            assertThat(callFrom(iPad, POST, "/api/v1/sync", harin, body).andExpect(status().isOk).json()["rejected"]).isEmpty()
        }
    }

    enum class Change { RELEASED, STOPPED, UNFRIENDED, BLOCKED_BY_HELPER, DUTY_REMOVED, DUTY_TURNED_NIGHT, PHONE_SIGNED_OUT }

    enum class Contact { NOTHING, OPENED_APP, ANSWERED_LATE, HANDED_OVER }

    private fun watch(at: LocalDateTime) = wakeWatcher.check(wakeWatcher.findUnanswered(at), at)

    /** 부탁을 주고받은 것까지 [userId] 에게 온 알람. 부탁한 것은 빼고 준다 */
    private fun noticesTo(userId: Long): List<AlarmType> =
        messagesTo(userId).map { it.type }.filter { userId != sua || it != AlarmType.WAKE_HELP_REQUEST }
            .filter { userId != harin || it != AlarmType.WAKE_HELP_ACCEPTED }

    private fun turnToNight(date: LocalDate) = transactionTemplate.executeWithoutResult {
        entityManager.find(DutyDay::class.java, DutyDayId(harin, date)).detail = DutyDayDetail("N")
    }

    private fun removeDuty() = transactionTemplate.executeWithoutResult {
        entityManager.createQuery("DELETE FROM DutyDay d WHERE d.id.userId = :userId AND d.id.dutyDate = :date")
            .setParameter("userId", harin).setParameter("date", today).executeUpdate()
    }

    private fun signOut(device: DeviceSession) = transactionTemplate.executeWithoutResult {
        entityManager.find(LoginDevice::class.java, device.deviceId).signOut(LocalDateTime.now())
    }

    private fun update(query: String, userId: Long, at: LocalDateTime) = transactionTemplate.executeWithoutResult {
        entityManager.createQuery(query).setParameter("userId", userId).setParameter("at", at).executeUpdate()
    }
}
