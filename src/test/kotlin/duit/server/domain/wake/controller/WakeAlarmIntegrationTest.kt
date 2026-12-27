package duit.server.domain.wake.controller

import com.fasterxml.jackson.databind.JsonNode
import com.ninjasquad.springmockk.MockkBean
import duit.server.application.security.DeviceSession
import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.common.extensions.toLocalDateTime
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.entity.LoginDevice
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
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("/api/v1/wake/alarms, /api/v1/wake/awake - 알람 맡기기와 일어났다는 답")
class WakeAlarmIntegrationTest : CommittedIntegrationTestSupport() {

    @MockkBean(relaxed = true)
    private lateinit var fcmService: FCMService

    private val wake by lazy { WakeClient(objectMapper, entityManager, transactionTemplate, ::call, ::callFrom) }
    private val now = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS)
    private val tomorrow = now.toLocalDate().plusDays(1)
    private val dawn = tomorrow.atTime(5, 0)
    private var harin: Long = 0
    private lateinit var phone: DeviceSession
    private lateinit var tablet: DeviceSession

    @BeforeEach
    fun setUp() {
        harin = createUser("하린")
        phone = createDevice(harin, name = "하린의 iPhone", pushToken = "phone-$harin")
        tablet = createDevice(harin, name = "하린의 iPad", pushToken = "tablet-$harin", platform = DevicePlatform.IPAD)
    }

    @Nested
    @DisplayName("맡기기")
    inner class HandOver {

        @Test
        fun `폰이 맡긴 알람과 살핀 결과를 태블릿이 본다`() {
            assertThat(wake.alarms(harin, tablet)["phone"].isNull).isTrue()

            val items = listOf(
                mapOf("name" to "permission", "ok" to true, "value" to null, "max" to null),
                mapOf("name" to "soundVolume", "ok" to false, "value" to 2, "max" to 15),
            )
            wake.handOver(
                harin, phone,
                Alarm(tomorrow.plusDays(1), tomorrow.plusDays(2).atTime(14, 0), WakeAlarmKind.AFTER_NIGHT),
                Alarm(tomorrow, dawn),
                check = mapOf("checkedAt" to 1_798_376_400_000, "items" to items),
            ).andExpect(status().isNoContent)

            val answer = wake.alarms(harin, tablet)
            val handedPhone = answer["phone"]
            assertThat(handedPhone["name"].textValue()).isEqualTo("하린의 iPhone")
            assertThat(handedPhone["platform"].textValue()).isEqualTo("IPHONE")
            assertThat(handedPhone["confirmedAt"].longValue()).isBetween(now.toEpochMillis(), System.currentTimeMillis())
            assertThat(handedPhone["upToDate"].booleanValue()).isTrue()
            assertThat(handedPhone["check"]).isEqualTo(objectMapper.valueToTree<JsonNode>(mapOf("checkedAt" to 1_798_376_400_000, "items" to items)))
            assertThat(answer["alarms"].map { it.describe() }).containsExactly(
                "$tomorrow WAKE $dawn",
                "${tomorrow.plusDays(1)} AFTER_NIGHT ${tomorrow.plusDays(2).atTime(14, 0)}",
            )
            assertThat(answer["alarms"].map { it["awakeAt"].isNull }).containsOnly(true)
        }

        @Test
        fun `다시 맡기면 빠진 알람은 없어지고 시각이 바뀐 알람은 옮겨진다`() {
            wake.handOver(harin, phone, Alarm(tomorrow, dawn), Alarm(tomorrow.plusDays(1), dawn.plusDays(1)), Alarm(tomorrow.plusDays(2), dawn.plusDays(2)))

            wake.handOver(harin, phone, Alarm(tomorrow, dawn.plusMinutes(30)), Alarm(tomorrow.plusDays(2), dawn.plusDays(2))).andExpect(status().isNoContent)

            assertThat(alarms()).containsExactly("$tomorrow WAKE ${dawn.plusMinutes(30)}", "${tomorrow.plusDays(2)} WAKE ${dawn.plusDays(2)}")
        }

        @Test
        fun `이미 울린 알람은 새로 맡지 않고, 답을 기다리던 알람은 그대로 둔다`() {
            wake.handOver(harin, phone, Alarm(tomorrow, dawn))
            wake.moveAlarm(harin, tomorrow, now.minusMinutes(3))

            // 앱은 방금 울린 알람을 보내기도 하고 빼기도 한다
            wake.handOver(harin, phone, Alarm(tomorrow, now.minusMinutes(3)), Alarm(now.toLocalDate(), now.minusMinutes(1), WakeAlarmKind.NAP))
                .andExpect(status().isNoContent)
            wake.handOver(harin, phone).andExpect(status().isNoContent)

            assertThat(alarms()).containsExactly("$tomorrow WAKE ${now.minusMinutes(3)}")
        }

        @Test
        fun `폰의 시계로 이미 울린 알람은 서버에서 몇 초 남았어도 답을 기다린다`() {
            val ringsAt = now.plusMinutes(1)
            wake.handOver(harin, phone, Alarm(tomorrow, ringsAt))

            wake.handOver(harin, phone, sentAt = ringsAt.plusSeconds(1)).andExpect(status().isNoContent)
            assertThat(alarms()).containsExactly("$tomorrow WAKE $ringsAt")

            wake.handOver(harin, phone, sentAt = ringsAt.minusSeconds(1)).andExpect(status().isNoContent)
            assertThat(alarms()).isEmpty()
        }

        @Test
        fun `인터넷이 끊긴 사이에 폰에서 옮긴 시각에 이미 울렸으면 시각을 고치고, 답한 것은 그대로 둔다`() {
            wake.handOver(harin, phone, Alarm(tomorrow, now.plusHours(1)), Alarm(tomorrow, now.plusHours(1), WakeAlarmKind.NAP))
            wake.answer(harin, tablet, tomorrow, WakeAlarmKind.NAP).andExpect(status().isNoContent)

            wake.handOver(harin, phone, Alarm(tomorrow, now.minusMinutes(5)), Alarm(tomorrow, now.minusMinutes(4), WakeAlarmKind.NAP))
                .andExpect(status().isNoContent)

            assertThat(alarms()).containsExactly("$tomorrow WAKE ${now.minusMinutes(5)}", "$tomorrow NAP ${now.minusMinutes(4)}")
            assertThat(wake.alarms(harin, tablet)["alarms"].map { it["awakeAt"].isNull }).containsExactly(true, false)
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `다른 폰이 맡기면 그 폰이 알람을 울리는 폰이 되고, 답을 기다리던 알람은 앞의 폰도 로그인해 있을 때만 남는다`(signedOut: Boolean) {
            wake.handOver(harin, phone, Alarm(tomorrow, dawn), Alarm(tomorrow.plusDays(1), dawn.plusDays(1)))
            wake.moveAlarm(harin, tomorrow, now.minusMinutes(3))
            if (signedOut) signOut(phone)
            val newPhone = createDevice(harin, name = "하린의 갤럭시", platform = DevicePlatform.ANDROID_PHONE)

            wake.handOver(harin, newPhone, Alarm(tomorrow.plusDays(3), dawn.plusDays(3))).andExpect(status().isNoContent)

            assertThat(wake.alarms(harin, tablet)["phone"]["name"].textValue()).isEqualTo("하린의 갤럭시")
            val ringing = "$tomorrow WAKE ${now.minusMinutes(3)}"
            assertThat(alarms()).isEqualTo(listOfNotNull(ringing.takeUnless { signedOut }, "${tomorrow.plusDays(3)} WAKE ${dawn.plusDays(3)}"))
        }

        @Test
        fun `폰이 로그아웃하면 맡긴 알람이 없는 것이 되고, 다시 로그인해 맡기면 살아난다`() {
            wake.handOver(harin, phone, Alarm(tomorrow, dawn))
            signOut(phone)

            val answer = wake.alarms(harin, tablet)
            assertThat(answer["phone"].isNull).isTrue()
            assertThat(answer["alarms"]).isEmpty()

            wake.handOver(harin, phone.copy(sessionNo = phone.sessionNo + 1), Alarm(tomorrow, dawn)).andExpect(status().isNoContent)
            assertThat(alarms()).hasSize(1)
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = [
            "같은 근무의 알람이 둘이면         | 1  | 0   | true",
            "두 달보다 먼 알람이면            | 63 | 0   | false",
            "근무와 다른 날에 울리면          | 1  | -73 | false",
            "근무가 끝나고 한참 뒤에 울리면     | 1  | 72  | false",
        ])
        fun `이상한 알람은 받지 않는다`(why: String, days: Long, hours: Long, twice: Boolean) {
            val dutyDate = now.toLocalDate().plusDays(days)
            val alarm = Alarm(dutyDate, dutyDate.atTime(5, 0).plusHours(hours))

            wake.handOver(harin, phone, *(if (twice) arrayOf(alarm, alarm) else arrayOf(alarm))).andExpect(status().isBadRequest)
            assertThat(wake.alarms(harin, tablet)["phone"].isNull).describedAs(why).isTrue()
        }

        @Test
        fun `너무 많은 알람이나 알 수 없는 이름의 결과는 받지 않는다`() {
            val alarms = (0L..100L).map { Alarm(tomorrow.plusDays(it / 2), tomorrow.plusDays(it / 2).atTime(5, 0), WakeAlarmKind.entries[(it % 2).toInt()]) }
            wake.handOver(harin, phone, *alarms.toTypedArray()).andExpect(status().isBadRequest)
            callFrom(phone, PUT, "/api/v1/wake/alarms", harin, mapOf("sentAt" to 1, "alarms" to listOf(null))).andExpect(status().isBadRequest)
            wake.handOver(harin, phone, check = checkOf("소리 크기")).andExpect(status().isBadRequest)
            wake.handOver(harin, phone, check = mapOf("checkedAt" to 0, "items" to List(13) { mapOf("name" to "item$it", "ok" to true) }))
                .andExpect(status().isBadRequest)
        }

        @Test
        fun `폰의 시각이나 답하는 알람의 시각을 빠뜨리면 받지 않는다`() {
            wake.handOver(harin, phone, Alarm(tomorrow, dawn)).andExpect(status().isNoContent)

            callFrom(phone, PUT, "/api/v1/wake/alarms", harin, mapOf("alarms" to emptyList<Any>())).andExpect(status().isBadRequest)
            callFrom(phone, POST, "/api/v1/wake/awake", harin, mapOf("dutyDate" to tomorrow, "kind" to "WAKE")).andExpect(status().isBadRequest)

            assertThat(wake.alarms(harin, phone)["alarms"].single()["awakeAt"].isNull).isTrue()
        }

        @Test
        fun `폰만 맡길 수 있다`() {
            wake.handOver(harin, tablet, Alarm(tomorrow, dawn)).andExpect(status().isBadRequest)
            wake.handOver(harin, createDevice(harin, platform = DevicePlatform.ANDROID_TABLET)).andExpect(status().isBadRequest)
            call(PUT, "/api/v1/wake/alarms", harin, mapOf("sentAt" to 1, "alarms" to emptyList<Any>())).andExpect(status().isConflict)
            call(GET, "/api/v1/wake/alarms", null).andExpect(status().isUnauthorized)
        }
    }

    @Nested
    @DisplayName("폰이 모르는 변경")
    inner class UpToDate {

        @ParameterizedTest
        @CsvSource(delimiter = '|', quoteCharacter = '`', value = [
            """dutyDays          | 1    | {"typeId":"N"}                          | false""",
            """dutyDays          | -1   | {"typeId":"N"}                          | false""",
            """dutyDays          | 40   | {"typeId":"N"}                          | true""",
            """dutyTypes         | D    | {"letter":"D","name":"데이","kind":"DAY"} | false""",
            """wakeAlarmSettings | main | {"commuteMinutes":55}                   | false""",
            """wakeAlarmDays     | 1    | {"skipsWake":true}                      | false""",
            """wakeAlarmDays     | 40   | {"skipsWake":true}                      | true""",
            """dutyMonths        | main | {}                                      | true""",
        ])
        fun `맡긴 뒤에 바뀐 근무와 알람 설정이 있으면 최신이 아니다`(collection: String, key: String, value: String, upToDate: Boolean) {
            wake.handOver(harin, phone, Alarm(tomorrow, dawn), cursor = sync(phone))
            assertThat(isUpToDate()).isTrue()

            val date = key.toLongOrNull()?.let { now.toLocalDate().plusDays(it).toString() }
            sync(tablet, collection to change(date ?: if (collection == "dutyMonths") tomorrow.toString().take(7) else key, value))

            assertThat(isUpToDate()).isEqualTo(upToDate)
        }

        @Test
        fun `폰이 바뀐 근무를 받고 다시 맡기면 최신이 된다`() {
            wake.handOver(harin, phone, Alarm(tomorrow, dawn), cursor = sync(phone))
            sync(tablet, "dutyDays" to change(tomorrow.toString(), """{"typeId":"N"}"""))
            assertThat(isUpToDate()).isFalse()

            wake.handOver(harin, phone, cursor = sync(phone)).andExpect(status().isNoContent)

            assertThat(isUpToDate()).isTrue()
            assertThat(alarms()).isEmpty()
        }

        @Test
        fun `먼저 보낸 요청이 늦게 도착하면 버린다`() {
            val before = sync(phone, "dutyDays" to change(tomorrow.toString(), """{"typeId":"D"}"""))
            val after = sync(tablet, "dutyDays" to change(tomorrow.toString(), """{"typeId":"E"}"""))
            wake.handOver(harin, phone, Alarm(tomorrow, dawn.plusHours(5)), cursor = after)

            wake.handOver(harin, phone, Alarm(tomorrow, dawn), cursor = before).andExpect(status().isNoContent)

            assertThat(alarms()).containsExactly("$tomorrow WAKE ${dawn.plusHours(5)}")
            assertThat(isUpToDate()).isTrue()
        }

        @Test
        fun `서버가 셀 수 없는 cursor 여도 알람은 맡고, 폰이 다시 맞출 때까지 최신이 아니라고 한다`() {
            val cursor = sync(phone, "dutyDays" to change(tomorrow.toString(), """{"typeId":"D"}"""))

            wake.handOver(harin, phone, Alarm(tomorrow, dawn), cursor = "zzz.99").andExpect(status().isNoContent)
            assertThat(alarms()).hasSize(1)
            assertThat(isUpToDate()).isFalse()

            wake.handOver(harin, phone, Alarm(tomorrow, dawn), cursor = cursor)
            assertThat(isUpToDate()).isTrue()
        }

        private fun isUpToDate() = wake.alarms(harin, tablet)["phone"]["upToDate"].booleanValue()

        /** @return 이 기기가 받은 곳까지의 cursor. 계정에 저장된 것이 아직 없으면 null */
        private fun sync(device: DeviceSession, vararg changes: Pair<String, Map<String, Any>>): String? {
            val body = mapOf("sentAt" to System.currentTimeMillis(), "changes" to changes.groupBy({ it.first }, { it.second }))
            val answer = callFrom(device, POST, "/api/v1/sync", harin, body).andExpect(status().isOk).json()
            assertThat(answer["rejected"]).isEmpty()
            return answer["cursor"].textValue()
        }

        private fun change(key: String, value: String): Map<String, Any> =
            mapOf("key" to key, "changedAt" to System.currentTimeMillis(), "value" to objectMapper.readTree(value))
    }

    @Nested
    @DisplayName("일어났다는 답")
    inner class Answer {

        @BeforeEach
        fun handOver() {
            wake.handOver(harin, phone, Alarm(tomorrow, dawn)).andExpect(status().isNoContent)
        }

        @Test
        fun `처음 답한 것만 남고, 태블릿에서 답하면 폰의 예비 알람을 끈다`() {
            wake.moveAlarm(harin, tomorrow, now.minusMinutes(8))

            wake.answer(harin, tablet, tomorrow, awakeAt = now.minusMinutes(2)).andExpect(status().isNoContent)
            wake.answer(harin, phone, tomorrow).andExpect(status().isNoContent)

            assertThat(awakeAt()).isEqualTo(now.minusMinutes(2).toEpochMillis())
            verify(timeout = 3_000, exactly = 1) { fcmService.sendSilently(listOf("phone-$harin"), SilentPushType.AWAKE) }
        }

        @Test
        fun `폰 두 대에 로그인했으면 답하지 않은 폰의 예비 알람을 끈다`() {
            val otherPhone = createDevice(harin, pushToken = "other-$harin", platform = DevicePlatform.ANDROID_PHONE)
            wake.moveAlarm(harin, tomorrow, now.minusMinutes(1))

            wake.answer(harin, phone, tomorrow).andExpect(status().isNoContent)
            verify(timeout = 3_000, exactly = 1) { fcmService.sendSilently(listOf("other-$harin"), SilentPushType.AWAKE) }

            wake.handOver(harin, phone, Alarm(tomorrow, now.plusHours(1)))
            wake.answer(harin, otherPhone, tomorrow).andExpect(status().isNoContent)
            verify(timeout = 3_000, exactly = 1) { fcmService.sendSilently(listOf("phone-$harin"), SilentPushType.AWAKE) }
        }

        @Test
        fun `앞의 시각에 답한 것이 늦게 와도, 그사이 옮긴 알람은 그대로 울린다`() {
            wake.handOver(harin, phone, Alarm(tomorrow, now.plusHours(2)))

            wake.answer(harin, tablet, tomorrow, ringsAt = now.minusMinutes(5), awakeAt = now.minusMinutes(4)).andExpect(status().isNoContent)
            assertThat(awakeAt()).isNull()

            wake.moveAlarm(harin, tomorrow, now.minusMinutes(1))
            wake.answer(harin, phone, tomorrow, ringsAt = now.minusMinutes(5)).andExpect(status().isNoContent)
            assertThat(awakeAt()).isNotNull()
        }

        @Test
        fun `폰에서 답하면 다른 기기를 깨우지 않는다`() {
            wake.moveAlarm(harin, tomorrow, now.minusMinutes(1))

            wake.answer(harin, phone, tomorrow).andExpect(status().isNoContent)

            assertThat(awakeAt()).isBetween(now.toEpochMillis(), System.currentTimeMillis())
            verify(exactly = 0) { fcmService.sendSilently(any(), any()) }
        }

        @Test
        fun `기기 시계가 틀려도 울리기 12시간 전부터 지금 사이로 적는다`() {
            wake.moveAlarm(harin, tomorrow, now.minusMinutes(1))
            wake.answer(harin, phone, tomorrow, awakeAt = now.plusDays(3)).andExpect(status().isNoContent)
            assertThat(awakeAt()).isLessThanOrEqualTo(System.currentTimeMillis())

            wake.handOver(harin, phone, Alarm(tomorrow, now.plusHours(1)))
            wake.answer(harin, phone, tomorrow, awakeAt = now.minusDays(3)).andExpect(status().isNoContent)
            assertThat(awakeAt()).isEqualTo(now.minusHours(11).toEpochMillis())
        }

        @Test
        fun `알람보다 먼저 일어났다고 답할 수 있지만 12시간 넘게 남은 알람에는 못 한다`() {
            wake.handOver(harin, phone, Alarm(tomorrow, now.plusHours(13)))
            wake.answer(harin, phone, tomorrow).andExpect(status().isConflict)

            wake.handOver(harin, phone, Alarm(tomorrow, now.plusHours(11)))
            wake.answer(harin, phone, tomorrow).andExpect(status().isNoContent)
            assertThat(awakeAt()).isNotNull()
        }

        @Test
        fun `답한 알람은 다시 맡겨도 답이 남고, 시각이 바뀌면 새 알람이 된다`() {
            wake.handOver(harin, phone, Alarm(tomorrow, now.plusHours(3)))
            wake.answer(harin, phone, tomorrow)

            wake.handOver(harin, phone, Alarm(tomorrow, now.plusHours(3)))
            assertThat(awakeAt()).isNotNull()
            wake.handOver(harin, phone)
            assertThat(awakeAt()).isNotNull()

            wake.handOver(harin, phone, Alarm(tomorrow, now.plusHours(4)))
            assertThat(awakeAt()).isNull()
        }

        @Test
        fun `맡긴 적이 없는 알람에 답해도 204`() {
            wake.answer(harin, phone, tomorrow, WakeAlarmKind.NAP).andExpect(status().isNoContent)
            wake.answer(harin, phone, tomorrow.plusDays(9)).andExpect(status().isNoContent)
        }

        @Test
        fun `다른 사람의 답은 내 알람에 닿지 않는다`() {
            wake.moveAlarm(harin, tomorrow, now.minusMinutes(1))
            val yujin = createUser("유진")

            wake.answer(yujin, createDevice(yujin), tomorrow).andExpect(status().isNoContent)

            assertThat(awakeAt()).isNull()
            call(POST, "/api/v1/wake/awake", null, mapOf("dutyDate" to tomorrow, "kind" to "WAKE", "ringsAt" to 0)).andExpect(status().isUnauthorized)
        }

        private fun awakeAt(): Long? = wake.alarms(harin, tablet)["alarms"].single()["awakeAt"].takeUnless { it.isNull }?.longValue()
    }

    private fun alarms(): List<String> = wake.alarms(harin, tablet)["alarms"].map { it.describe() }

    private fun JsonNode.describe(): String {
        val ringsAt = Instant.ofEpochMilli(this["ringsAt"].longValue()).toLocalDateTime()
        return "${this["dutyDate"].textValue()} ${this["kind"].textValue()} $ringsAt"
    }

    private fun checkOf(name: String) = mapOf("checkedAt" to 0, "items" to listOf(mapOf("name" to name, "ok" to true)))

    private fun signOut(device: DeviceSession) = transactionTemplate.executeWithoutResult {
        entityManager.find(LoginDevice::class.java, device.deviceId).signOut(LocalDateTime.now())
    }
}
