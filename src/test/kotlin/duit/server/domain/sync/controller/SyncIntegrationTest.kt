package duit.server.domain.sync.controller

import com.fasterxml.jackson.databind.JsonNode
import com.ninjasquad.springmockk.MockkBean
import duit.server.application.config.RequestBodyLimitConfig
import duit.server.application.security.DeviceSession
import duit.server.domain.duty.entity.DutyDay
import duit.server.domain.duty.entity.DutyDayId
import duit.server.domain.duty.repository.DutyDayRepository
import duit.server.domain.sync.service.SyncLedger
import duit.server.domain.sync.service.SyncPushNotifier
import duit.server.domain.user.entity.User
import duit.server.support.CommittedIntegrationTestSupport
import io.mockk.verify
import jakarta.persistence.EntityNotFoundException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate

@DisplayName("POST /api/v1/sync - 기기끼리 맞추기")
class SyncIntegrationTest : CommittedIntegrationTestSupport() {

    @MockkBean(relaxed = true)
    private lateinit var syncPushNotifier: SyncPushNotifier

    @Autowired
    private lateinit var syncLedger: SyncLedger

    @Autowired
    private lateinit var dutyDayRepository: DutyDayRepository

    private var userId: Long = 0
    private lateinit var phone: DeviceSession
    private lateinit var tablet: DeviceSession

    private val now = System.currentTimeMillis()

    @BeforeEach
    fun setUp() {
        userId = createUser()
        phone = createDevice(userId, name = "내 폰")
        tablet = createDevice(userId, name = "태블릿")
    }

    @Nested
    @DisplayName("보내고 받기")
    inner class Exchange {

        @Test
        fun `한 기기에서 보낸 근무를 다른 기기가 받는다`() {
            val sent = sync(phone, dutyDays = listOf(change("2026-12-26", now, """{"typeId":"N","overtimeMinutes":30}""")))
            assertThat(sent["changes"]).isEmpty()

            val received = sync(tablet)
            assertThat(received["reset"].booleanValue()).isTrue()
            val day = received["changes"]["dutyDays"].single()
            assertThat(day["key"].textValue()).isEqualTo("2026-12-26")
            assertThat(day["changedAt"].longValue()).isEqualTo(now)
            assertThat(day["value"]).isEqualTo(
                json("""{"typeId":"N","overtimeMinutes":30,"mealSkipped":false,"wishedOff":false,"callOuts":[]}""")
            )
        }

        @Test
        fun `저장된 것이 없는 회원은 cursor 가 null 이고, 받은 뒤로는 바뀐 것만 온다`() {
            val empty = sync(phone)
            assertThat(empty["cursor"].isNull).isTrue()
            assertThat(empty["reset"].booleanValue()).isTrue()

            val first = sync(phone, dutyDays = listOf(day("2026-12-26", "D"), day("2026-12-27", "E")))
            val tabletCursor = sync(tablet).cursor()
            sync(phone, first.cursor(), dutyDays = listOf(day("2026-12-27", "N")))

            val received = sync(tablet, tabletCursor)
            assertThat(received["reset"].booleanValue()).isFalse()
            assertThat(received["changes"]["dutyDays"].map { it["key"].textValue() }).containsExactly("2026-12-27")
            assertThat(sync(tablet, received.cursor())["changes"]).isEmpty()
        }

        @Test
        fun `지운 것은 다른 기기에 null 로 간다`() {
            val first = sync(phone, dutyDays = listOf(day("2026-12-26", "D"), day("2026-12-27", "E")))
            val tabletCursor = sync(tablet).cursor()

            sync(phone, first.cursor(), dutyDays = listOf(change("2026-12-26", now, "null")))

            val deleted = sync(tablet, tabletCursor)["changes"]["dutyDays"].single()
            assertThat(deleted["key"].textValue()).isEqualTo("2026-12-26")
            assertThat(deleted["value"].isNull).isTrue()
        }

        @Test
        fun `보내지 않은 칸은 저장된 값을 그대로 두고 null 로 보낸 칸은 비운다`() {
            val first = sync(phone, dutyDays = listOf(change("2026-12-26", now, """{"typeId":"D","overtimeMinutes":40,"wishedOff":true}""")))

            sync(phone, first.cursor(), dutyDays = listOf(change("2026-12-26", now, """{"typeId":"E","overtimeMinutes":null}""")))

            val value = sync(tablet)["changes"]["dutyDays"].single()["value"]
            assertThat(value["typeId"].textValue()).isEqualTo("E")
            assertThat(value["overtimeMinutes"].isNull).isTrue()
            assertThat(value["wishedOff"].booleanValue()).isTrue()
        }

        @Test
        fun `근무 종류와 설정과 달마다 적는 것도 함께 오간다`() {
            sync(
                phone,
                changes = """{
                    "dutyTypes": [${change("k3xq", now, """{"letter":"D1","name":"데이 (응급실)","kind":"DAY","startMinute":390,"endMinute":870,"color":"pink"}""")}],
                    "dutyMonths": [${change("2026-12", now, """{"wishDeadline":"2026-12-10"}""")}],
                    "dutySpaceSettings": [${change("main", now, """{"role":"NURSE","opensFirst":true}""")}]
                }""",
            )

            val changes = sync(tablet)["changes"]
            assertThat(changes["dutyTypes"].single()["value"]["letter"].textValue()).isEqualTo("D1")
            assertThat(changes["dutyTypes"].single()["value"]["startMinute"].intValue()).isEqualTo(390)
            assertThat(changes["dutyTypes"].single()["value"]["color"].textValue()).isEqualTo("pink")
            assertThat(changes["dutyMonths"].single()["value"]).isEqualTo(json("""{"wishDeadline":"2026-12-10"}"""))
            assertThat(changes["dutySpaceSettings"].single()["value"]).isEqualTo(json("""{"role":"NURSE","opensFirst":true}"""))
        }

        @Test
        fun `받지 않기로 한 값은 앱이 보내도 저장하지 않는다`() {
            sync(phone, dutyDays = listOf(change("2026-12-26", now, """{"typeId":"D","hourlyWage":15000}""")))

            assertThat(sync(tablet)["changes"]["dutyDays"].single()["value"].has("hourlyWage")).isFalse()
        }

        @Test
        fun `한 번에 주는 양을 넘으면 나눠 주고, 이어 받으면 모두 온다`() {
            val dates = (0 until SyncLedger.PAGE_SIZE + 5).map { LocalDate.of(2024, 1, 1).plusDays(it.toLong()).toString() }
            val (first, rest) = dates.chunked(1_000)
            val cursor = sync(phone, dutyDays = first.map { day(it, "D") }, more = true).cursor()
            sync(phone, cursor, dutyDays = rest.map { day(it, "D") })

            val page1 = sync(tablet)
            assertThat(page1["more"].booleanValue()).isTrue()
            val page2 = sync(tablet, page1.cursor())
            assertThat(page2["more"].booleanValue()).isFalse()
            assertThat(page2["reset"].booleanValue()).isFalse()

            val received = listOf(page1, page2).flatMap { it["changes"]["dutyDays"] }.map { it["key"].textValue() }
            assertThat(received).containsExactlyInAnyOrderElementsOf(dates)
        }

        @Test
        fun `나눠 보내는 동안에는 받을 것을 주지 않고 마지막 요청에 준다`() {
            sync(tablet, dutyDays = listOf(day("2026-12-01", "D")))

            val part = sync(phone, dutyDays = listOf(day("2026-12-26", "D")), more = true)
            assertThat(part["changes"]).isEmpty()
            assertThat(part["more"].booleanValue()).isTrue()
            assertThat(part["cursor"].isNull).isTrue()

            val last = sync(phone, dutyDays = listOf(day("2026-12-27", "D")))
            assertThat(last["changes"]["dutyDays"].map { it["key"].textValue() }).contains("2026-12-01")
            assertThat(last["more"].booleanValue()).isFalse()
        }

        @Test
        fun `바뀐 것이 있을 때만 다른 기기를 깨운다`() {
            val first = sync(phone, dutyDays = listOf(day("2026-12-26", "D")))
            verify(exactly = 1) { syncPushNotifier.changed(userId, phone.deviceId) }

            sync(phone, first.cursor())
            sync(phone, first.cursor(), dutyDays = listOf(day("2026-12-26", "D")))

            verify(exactly = 1) { syncPushNotifier.changed(any(), any()) }
        }
    }

    @Nested
    @DisplayName("두 기기에서 같은 날을 바꿨을 때")
    inner class Conflicts {

        @Test
        fun `받아 본 값을 고친 것이면 시계가 늦은 기기라도 보낸 값이 남는다`() {
            sync(phone, dutyDays = listOf(day("2026-12-26", "D", at = now)))
            val cursor = sync(tablet).cursor()

            val response = sync(tablet, cursor, dutyDays = listOf(day("2026-12-26", "E", at = now - 5_000)))

            assertThat(response["conflicts"]).isEmpty()
            assertThat(typeOf("2026-12-26")).isEqualTo("E")
        }

        @Test
        fun `모르는 사이에 바뀌었고 보낸 쪽이 나중이면 보낸 값이 남고, 남지 않은 값을 알려 준다`() {
            sync(tablet, dutyDays = listOf(day("2026-12-26", "E", at = now - 5_000)))

            val response = sync(phone, dutyDays = listOf(day("2026-12-26", "N", at = now - 1_000)))

            val conflict = response["conflicts"].single()
            assertThat(conflict["collection"].textValue()).isEqualTo("dutyDays")
            assertThat(conflict["key"].textValue()).isEqualTo("2026-12-26")
            assertThat(conflict["kept"].textValue()).isEqualTo("SENT")
            assertThat(conflict["other"]["typeId"].textValue()).isEqualTo("E")
            assertThat(conflict["deviceName"].textValue()).isEqualTo("태블릿")
            assertThat(typeOf("2026-12-26")).isEqualTo("N")
        }

        @Test
        fun `저장된 쪽이 나중이면 저장된 값이 남고, 그 값을 받는다`() {
            sync(tablet, dutyDays = listOf(day("2026-12-26", "E", at = now - 1_000)))

            val response = sync(phone, dutyDays = listOf(day("2026-12-26", "N", at = now - 5_000)))

            val conflict = response["conflicts"].single()
            assertThat(conflict["kept"].textValue()).isEqualTo("STORED")
            assertThat(conflict["other"]["typeId"].textValue()).isEqualTo("N")
            assertThat(response["changes"]["dutyDays"].single()["value"]["typeId"].textValue()).isEqualTo("E")
        }

        @Test
        fun `나중에 지웠으면 지운 것이 남는다`() {
            sync(tablet, dutyDays = listOf(day("2026-12-26", "E", at = now - 5_000)))

            val response = sync(phone, dutyDays = listOf(change("2026-12-26", now - 1_000, "null")))

            assertThat(response["conflicts"].single()["other"]["typeId"].textValue()).isEqualTo("E")
            assertThat(sync(createDevice(userId))["changes"]["dutyDays"].single()["value"].isNull).isTrue()
        }

        @Test
        fun `두 기기가 똑같이 바꿨으면 겹친 것이 아니다`() {
            sync(tablet, dutyDays = listOf(day("2026-12-26", "E", at = now - 5_000)))

            assertThat(sync(phone, dutyDays = listOf(day("2026-12-26", "E", at = now)))["conflicts"]).isEmpty()
        }

        @Test
        fun `시계가 세 시간 앞선 기기가 늘 이기지 않는다`() {
            val ahead = 3 * 60 * 60 * 1_000L
            sync(tablet, dutyDays = listOf(day("2026-12-26", "E", at = now + ahead - 60_000)), sentAt = now + ahead)

            sync(phone, dutyDays = listOf(day("2026-12-26", "N", at = now - 1_000)))

            assertThat(typeOf("2026-12-26")).isEqualTo("N")
        }

        @Test
        fun `앞선 시각으로 보낸 변경은 지금 바꾼 것으로 친다`() {
            sync(phone, dutyDays = listOf(day("2026-12-26", "E", at = now + 86_400_000L)))

            assertThat(sync(tablet)["changes"]["dutyDays"].single()["changedAt"].longValue()).isLessThanOrEqualTo(System.currentTimeMillis())
        }
    }

    @Nested
    @DisplayName("고친 칸을 함께 보내면")
    inner class ChangedFields {

        @Test
        fun `그 칸만 적고, 모르는 사이에 바뀐 나머지 칸을 합친 값을 돌려준다`() {
            sync(phone, dutyDays = listOf(day("2026-12-26", "D", at = now - 9_000)))
            val seen = sync(phone).cursor()
            sync(tablet, sync(tablet).cursor(), dutyDays = listOf(day("2026-12-26", "E", at = now - 5_000)))

            val overtime = change("2026-12-26", now - 1_000, """{"typeId":"D","overtimeMinutes":40}""", """["overtimeMinutes","없는 칸"]""")
            val response = sync(phone, seen, dutyDays = listOf(overtime))

            assertThat(response["changes"]["dutyDays"].single()["value"]).isEqualTo(
                json("""{"typeId":"E","overtimeMinutes":40,"mealSkipped":false,"wishedOff":false,"callOuts":[]}""")
            )
            assertThat(response["conflicts"].single()["other"]["typeId"].textValue()).isEqualTo("E")
            assertThat(typeOf("2026-12-26")).isEqualTo("E")
            // 받은 뒤에는 더 올 것이 없다
            assertThat(sync(phone, response.cursor())["changes"]).isEmpty()
        }

        @Test
        fun `고친 칸이 값에 없으면 비운다`() {
            val first = sync(phone, dutyDays = listOf(change("2026-12-26", now, """{"typeId":"D","overtimeMinutes":40,"wishedOff":true}""")))

            sync(phone, first.cursor(), dutyDays = listOf(change("2026-12-26", now, """{"typeId":"D"}""", """["overtimeMinutes"]""")))

            assertThat(sync(tablet)["changes"]["dutyDays"].single()["value"]).isEqualTo(
                json("""{"typeId":"D","overtimeMinutes":null,"mealSkipped":false,"wishedOff":true,"callOuts":[]}""")
            )
        }

        @Test
        fun `저장된 것이 없거나 그사이 지워졌으면 폰에 보이던 값을 모두 적는다`() {
            val seen = sync(phone, dutyDays = listOf(day("2026-12-26", "D", at = now - 9_000))).cursor()
            sync(tablet, sync(tablet).cursor(), dutyDays = listOf(change("2026-12-26", now - 5_000, "null")))

            val fields = """["overtimeMinutes"]"""
            sync(
                phone, seen,
                dutyDays = listOf("2026-12-26", "2026-12-27").map { change(it, now - 1_000, """{"typeId":"D","overtimeMinutes":40}""", fields) },
            )

            val days = sync(tablet)["changes"]["dutyDays"]
            assertThat(days.map { it["value"]["typeId"].textValue() to it["value"]["overtimeMinutes"].intValue() })
                .containsExactly("D" to 40, "D" to 40)
        }
    }

    @Nested
    @DisplayName("서버가 고친 것과 겹쳤을 때")
    inner class ServerEdits {

        @Test
        fun `먼저 고치고 늦게 보낸 칸도 남고, 고치지 않은 칸은 서버가 고친 그대로다`() {
            fillRoster("D")
            val seen = sync(phone).cursor()
            fillRoster("E")

            val overtime = change("2026-12-26", now - 3_600_000, """{"typeId":"D","overtimeMinutes":40}""", """["overtimeMinutes"]""")
            val response = sync(phone, seen, dutyDays = listOf(overtime))

            assertThat(response["conflicts"]).isEmpty()
            val merged = response["changes"]["dutyDays"].single()["value"]
            assertThat(merged["typeId"].textValue()).isEqualTo("E")
            assertThat(merged["overtimeMinutes"].intValue()).isEqualTo(40)
            assertThat(sync(tablet)["changes"]["dutyDays"].single()["value"]).isEqualTo(merged)
        }

        @Test
        fun `서버가 고친 것은 사람이 바꾼 때를 바꾸지 않는다`() {
            fillRoster("D")
            assertThat(sync(tablet)["changes"]["dutyDays"].single()["changedAt"].longValue()).isZero()

            val overtime = change("2026-12-26", now - 1_000, """{"overtimeMinutes":40}""", """["overtimeMinutes"]""")
            sync(phone, sync(phone).cursor(), dutyDays = listOf(overtime))
            fillRoster("E")

            assertThat(sync(tablet)["changes"]["dutyDays"].single()["changedAt"].longValue()).isEqualTo(now - 1_000)
        }

        @Test
        fun `받아 본 다른 기기의 변경 뒤에 서버가 고쳤으면 겹친 것이 아니고, 시계가 늦어도 보낸 칸이 남는다`() {
            fillRoster("D")
            sync(tablet, sync(tablet).cursor(), dutyDays = listOf(change("2026-12-26", now, """{"wishedOff":true}""", """["wishedOff"]""")))
            val seen = sync(phone).cursor()
            fillRoster("E")

            val overtime = change("2026-12-26", now - 5_000, """{"typeId":"D","overtimeMinutes":40,"wishedOff":true}""", """["overtimeMinutes"]""")
            val response = sync(phone, seen, dutyDays = listOf(overtime))

            assertThat(response["conflicts"]).isEmpty()
            assertThat(response["changes"]["dutyDays"].single()["value"]).isEqualTo(
                json("""{"typeId":"E","overtimeMinutes":40,"mealSkipped":false,"wishedOff":true,"callOuts":[]}""")
            )
        }

        @Test
        fun `받았던 것을 처음부터 다시 보내면 서버가 고친 값이 남고, 겹쳤다고 하지 않는다`() {
            fillRoster("D")
            sync(tablet, sync(tablet).cursor(), dutyDays = listOf(change("2026-12-26", now - 5_000, """{"wishedOff":true}""", """["wishedOff"]""")))
            val received = sync(phone)["changes"]["dutyDays"].single()
            fillRoster("E")

            val response = sync(phone, dutyDays = listOf(change("2026-12-26", received["changedAt"].longValue(), received["value"].toString())))

            assertThat(response["conflicts"]).isEmpty()
            assertThat(response["changes"]["dutyDays"].single()["value"]["typeId"].textValue()).isEqualTo("E")
        }

        @Test
        fun `그사이 탈퇴한 사람이면 고치지 않고 알린다`() {
            transactionTemplate.executeWithoutResult { entityManager.remove(entityManager.find(User::class.java, userId)) }

            assertThrows<EntityNotFoundException> { fillRoster("D") }
        }

        /** 병동 근무표가 바뀐 것처럼 서버가 그날을 채운다 */
        private fun fillRoster(typeId: String) = syncLedger.edit(userId) { edit ->
            val id = DutyDayId(userId, LocalDate.of(2026, 12, 26))
            val day = dutyDayRepository.findByIdOrNull(id) ?: dutyDayRepository.save(DutyDay(id, edit.user))
            if (day.followRoster(typeId, wardId = null)) edit.mark(day)
        }
    }

    @Nested
    @DisplayName("응답을 받지 못했을 때")
    inner class Resend {

        @Test
        fun `같은 요청을 다시 보내도 한 번 보낸 것과 같다`() {
            val changes = listOf(day("2026-12-26", "D"), change("2026-12-27", now, "null"))
            val first = sync(phone, dutyDays = changes)

            val again = sync(phone, dutyDays = changes)

            assertThat(again["conflicts"]).isEmpty()
            assertThat(again.cursor()).isEqualTo(first.cursor())
            assertThat(sync(tablet)["changes"]["dutyDays"]).hasSize(2)
        }

        @Test
        fun `그사이 한 번 더 고쳤으면 내 앞의 변경과 겹쳤다고 하지 않는다`() {
            sync(phone, dutyDays = listOf(day("2026-12-26", "D", at = now - 2_000)))

            val response = sync(phone, dutyDays = listOf(day("2026-12-26", "N", at = now - 1_000)))

            assertThat(response["conflicts"]).isEmpty()
            assertThat(typeOf("2026-12-26")).isEqualTo("N")
        }

        @Test
        fun `늦게 도착한 앞의 요청은 뒤의 요청을 덮지 않는다`() {
            sync(phone, dutyDays = listOf(day("2026-12-26", "N", at = now - 1_000)))

            sync(phone, dutyDays = listOf(day("2026-12-26", "D", at = now - 2_000)))

            assertThat(typeOf("2026-12-26")).isEqualTo("N")
        }
    }

    @Nested
    @DisplayName("받을 수 없는 요청")
    inner class Rejections {

        @Test
        fun `잘못된 것만 돌려주고 나머지는 저장한다`() {
            val response = sync(
                phone,
                changes = """{
                    "dutyDays": [
                        ${day("2026-12-26", "D")},
                        ${day("2026-13-40", "D")},
                        ${change("2026-12-27", now, """{"typeId":"D","overtimeMinutes":2000}""")},
                        ${change("2026-12-28", now, """{"typeId":"D","callOuts":[{"startMinute":"비밀 메모","endMinute":3}]}""")},
                        {"key":"2026-12-29","changedAt":$now}
                    ],
                    "somethingNew": [${change("a", now, "{}")}]
                }""",
            )

            assertThat(response["rejected"].map { it["key"].textValue() })
                .containsExactlyInAnyOrder("2026-13-40", "2026-12-27", "2026-12-28", "2026-12-29", "a")
            assertThat(response["rejected"].single { it["key"].textValue() == "2026-12-28" }["message"].textValue())
                .isEqualTo("callOuts.startMinute: 값을 읽을 수 없습니다")
            assertThat(sync(tablet)["changes"]["dutyDays"].map { it["key"].textValue() }).containsExactly("2026-12-26")
        }

        @Test
        fun `1,000건을 넘으면 400`() {
            val dates = (0..1_000).map { LocalDate.of(2024, 1, 1).plusDays(it.toLong()).toString() }

            post(phone, """{"sentAt":$now,"changes":{"dutyDays":[${dates.joinToString(",") { day(it, "D") }}]}}""")
                .andExpect(status().isBadRequest)
        }

        @ParameterizedTest
        @ValueSource(strings = [
            """{"dutyDays":null}""",
            """{"dutyDays":[null]}""",
            """{"dutyDays":[{"key":"2026-12-26","changedAt":1,"value":null,"changedFields":[null]}]}""",
        ])
        fun `목록에 null 이 섞여 있으면 400`(changes: String) {
            post(phone, """{"sentAt":$now,"changes":$changes}""").andExpect(status().isBadRequest)
        }

        @Test
        fun `본문이 너무 크면 끝까지 읽지 않고 413`() {
            val day = day("2026-12-26", typeId = "D".repeat(RequestBodyLimitConfig.SYNC_MAX_BYTES))

            post(phone, """{"sentAt":$now,"changes":{"dutyDays":[$day]}}""")
                .andExpect(status().isPayloadTooLarge).andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"))
        }

        @Test
        fun `기기 정보 없이 로그인했으면 409, 로그인하지 않았으면 401`() {
            mockMvc.perform(
                post("/api/v1/sync").header("Authorization", authHeader(userId))
                    .contentType(MediaType.APPLICATION_JSON).content("""{"sentAt":$now}""")
            ).andExpect(status().isConflict)
            mockMvc.perform(post("/api/v1/sync").contentType(MediaType.APPLICATION_JSON).content("""{"sentAt":$now}"""))
                .andExpect(status().isUnauthorized)
        }

        @Test
        fun `근무 종류는 정해진 수까지만 만든다`() {
            val types = (1..201).map { change("t$it", now, """{"letter":"$it","name":"종류 $it","kind":"DAY"}""") }

            val response = sync(phone, changes = """{"dutyTypes":[${types.joinToString(",")}]}""")

            val rejection = response["rejected"].single()
            assertThat(rejection["key"].textValue()).isEqualTo("t201")
            assertThat(rejection["code"].textValue()).isEqualTo("FULL")
        }
    }

    @Test
    fun `알 수 없거나 다른 계정의 cursor 면 처음부터 다시 준다`() {
        sync(phone, dutyDays = listOf(day("2026-12-26", "D")))
        val otherUserId = createUser()
        val otherCursor = sync(createDevice(otherUserId), dutyDays = listOf(day("2026-12-01", "D")), user = otherUserId).cursor()

        listOf("엉뚱한 값", otherCursor, "zzz.99").forEach { cursor ->
            val response = sync(phone, cursor)
            assertThat(response["reset"].booleanValue()).isTrue()
            assertThat(response["changes"]["dutyDays"].map { it["key"].textValue() }).containsExactly("2026-12-26")
        }
    }

    @Test
    fun `앱을 열었다고 알리면 기기 목록의 마지막으로 연 시각이 바뀐다`() {
        val before = openedAt(tablet)

        sync(tablet)
        assertThat(openedAt(tablet)).isEqualTo(before)

        sync(tablet, opened = true)
        assertThat(openedAt(tablet)).isGreaterThan(before)
    }

    private fun typeOf(date: String): String? =
        sync(createDevice(userId))["changes"]["dutyDays"].single { it["key"].textValue() == date }["value"]["typeId"].textValue()

    private fun openedAt(device: DeviceSession): String {
        val body = mockMvc.perform(get("/api/v1/devices").header("Authorization", authHeader(userId, device)))
            .andExpect(status().isOk).andReturn().response.contentAsString
        return json(body).single { it["current"].booleanValue() }["openedAt"].textValue()
    }

    private fun sync(
        device: DeviceSession,
        cursor: String? = null,
        dutyDays: List<String> = emptyList(),
        changes: String = if (dutyDays.isEmpty()) "{}" else """{"dutyDays":[${dutyDays.joinToString(",")}]}""",
        sentAt: Long = now,
        opened: Boolean = false,
        more: Boolean = false,
        user: Long = userId,
    ): JsonNode {
        val cursorJson = objectMapper.writeValueAsString(cursor)
        val body = """{"cursor":$cursorJson,"sentAt":$sentAt,"opened":$opened,"more":$more,"changes":$changes}"""
        return json(
            post(device, body, user).andExpect(status().isOk).andExpect(jsonPath("$.changes").isMap)
                .andReturn().response.getContentAsString(Charsets.UTF_8)
        )
    }

    private fun post(device: DeviceSession, body: String, user: Long = userId): ResultActions = mockMvc.perform(
        post("/api/v1/sync").header("Authorization", authHeader(user, device)).contentType(MediaType.APPLICATION_JSON).content(body)
    )

    private fun day(date: String, typeId: String, at: Long = now) = change(date, at, """{"typeId":"$typeId"}""")

    private fun change(key: String, changedAt: Long, value: String, changedFields: String = "null") =
        """{"key":"$key","changedAt":$changedAt,"value":$value,"changedFields":$changedFields}"""

    private fun json(text: String): JsonNode = objectMapper.readTree(text)

    private fun JsonNode.cursor(): String = this["cursor"].textValue()
}
