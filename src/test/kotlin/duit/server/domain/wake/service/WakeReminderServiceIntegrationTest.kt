package duit.server.domain.wake.service

import com.ninjasquad.springmockk.MockkBean
import duit.server.application.security.DeviceSession
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.entity.LoginDevice
import duit.server.infrastructure.external.firebase.FCMService
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.WakeClient
import duit.server.support.WakeClient.Alarm
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.POST
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("WakeReminderService - 바뀐 근무를 모르는 폰")
class WakeReminderServiceIntegrationTest : CommittedIntegrationTestSupport() {

    @MockkBean(relaxed = true)
    private lateinit var fcmService: FCMService

    @Autowired
    private lateinit var wakeReminderService: WakeReminderService

    private val wake by lazy { WakeClient(objectMapper, entityManager, transactionTemplate, ::call, ::callFrom) }
    private val today = LocalDate.now()
    private val tomorrow = today.plusDays(1)
    private var harin: Long = 0
    private lateinit var phone: DeviceSession
    private lateinit var tablet: DeviceSession

    @BeforeEach
    fun setUp() {
        harin = createUser("하린")
        phone = createDevice(harin)
        tablet = createDevice(harin, platform = DevicePlatform.IPAD)
        val cursor = sync(phone, "dutyDays" to change(tomorrow, """{"typeId":"O"}"""))
        wake.handOver(harin, phone, cursor = cursor).andExpect(status().isNoContent)
    }

    @Test
    fun `태블릿에서 바꾼 근무를 폰이 밤까지 모르면 10분을 더 기다렸다가 한 번 알린다`() {
        sync(tablet, "dutyDays" to change(tomorrow, """{"typeId":"D"}"""))

        remind(20, 0)
        assertThat(reminders()).isEmpty()
        listOf(20 to 10, 20 to 20, 23 to 50).forEach { (hour, minute) -> remind(hour, minute) }

        val notice = reminders().single()
        assertThat(notice.title).isEqualTo("내일 알람을 확인하지 못했어요")
        assertThat(notice.body).isEqualTo("폰에서 듀잇을 한 번 열어 주세요")
        assertThat(notice.link).isEqualTo("/wake/alarms")
    }

    @Test
    fun `기다리는 동안 폰이 알람을 다시 맡기면 알리지 않는다`() {
        sync(tablet, "dutyDays" to change(tomorrow, """{"typeId":"D"}"""))
        remind(20, 0)

        wake.handOver(harin, phone, Alarm(tomorrow, tomorrow.atTime(5, 0)), cursor = sync(phone)).andExpect(status().isNoContent)
        remind(20, 10)
        remind(20, 20)

        assertThat(reminders()).isEmpty()
    }

    @Test
    fun `폰이 답하지 않으면 사흘 저녁까지만 알리고, 다시 맡긴 뒤로는 처음부터 센다`() {
        fun remindOn(days: LongRange) = days.forEach { remind(20, 0, it); remind(20, 10, it) }
        val dates = (1L..9L).map(today::plusDays)
        sync(tablet, *dates.map { "dutyDays" to change(it, """{"typeId":"D"}""") }.toTypedArray())

        remindOn(0L..4L)
        assertThat(reminders()).hasSize(3)

        wake.handOver(harin, phone, cursor = sync(phone))
        remindOn(5L..5L)
        assertThat(reminders()).hasSize(3)
        sync(tablet, *dates.map { "dutyDays" to change(it, """{"typeId":"N"}""") }.toTypedArray())
        remindOn(6L..6L)
        assertThat(reminders()).hasSize(4)
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = [
        "오늘 나이트에 들어가면 내일 자다 일어난다  | 0 | N | true",
        "내일 근무가 바뀌었지만 알람을 켜지 않았다 | 1 | E | false",
        "내일은 여전히 쉰다                    | 1 | V | false",
        "모레의 근무가 바뀌었다                 | 2 | D | false",
    ])
    fun `내일 울려야 하는 알람이 없으면 알리지 않는다`(why: String, days: Long, typeId: String, reminds: Boolean) {
        sync(tablet, "dutyDays" to change(today.plusDays(days), """{"typeId":"$typeId"}"""))

        remind(20, 0)
        remind(20, 10)

        assertThat(reminders()).describedAs(why).hasSize(if (reminds) 1 else 0)
    }

    @Test
    fun `근무가 없어졌는데 폰이 내일 울리려고 하면 알린다`() {
        val cursor = sync(phone, "dutyDays" to change(tomorrow, """{"typeId":"D"}"""))
        wake.handOver(harin, phone, Alarm(tomorrow, tomorrow.atTime(5, 0)), cursor = cursor)
        sync(tablet, "dutyDays" to change(tomorrow, """{"typeId":"O"}"""))

        remind(20, 0)
        remind(20, 10)

        assertThat(reminders()).hasSize(1)
    }

    @Test
    fun `알람 설정이나 근무 시각이 바뀐 것도 알린다`() {
        sync(phone, "dutyDays" to change(tomorrow, """{"typeId":"D"}""")).let { wake.handOver(harin, phone, cursor = it) }
        sync(tablet, "wakeAlarmSettings" to change("main", """{"commuteMinutes":70}"""))

        remind(20, 0)
        remind(20, 10)

        assertThat(reminders()).hasSize(1)
    }

    @Test
    fun `로그아웃한 폰은 알리지 않는다`() {
        sync(tablet, "dutyDays" to change(tomorrow, """{"typeId":"D"}"""))
        transactionTemplate.executeWithoutResult { entityManager.find(LoginDevice::class.java, phone.deviceId).signOut(LocalDateTime.now()) }

        remind(20, 0)
        remind(20, 10)

        assertThat(reminders()).isEmpty()
    }

    private fun remind(hour: Int, minute: Int, daysLater: Long = 0) = wakeReminderService.remindUnconfirmed(today.plusDays(daysLater).atTime(hour, minute))

    private fun reminders() = messagesTo(harin).filter { it.type == AlarmType.WAKE_ALARM_UNCONFIRMED }

    /** @return 이 기기가 받은 곳까지의 cursor */
    private fun sync(device: DeviceSession, vararg changes: Pair<String, Map<String, Any>>): String {
        val body = mapOf("sentAt" to System.currentTimeMillis(), "changes" to changes.groupBy({ it.first }, { it.second }))
        val answer = callFrom(device, POST, "/api/v1/sync", harin, body).andExpect(status().isOk).json()
        assertThat(answer["rejected"]).isEmpty()
        return answer["cursor"].textValue()
    }

    private fun change(key: Any, value: String): Map<String, Any> =
        mapOf("key" to key.toString(), "changedAt" to System.currentTimeMillis(), "value" to objectMapper.readTree(value))
}
