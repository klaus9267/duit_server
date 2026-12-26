package duit.server.domain.diary.controller

import com.fasterxml.jackson.databind.JsonNode
import com.ninjasquad.springmockk.MockkBean
import duit.server.application.config.RequestBodyLimitConfig
import duit.server.application.security.DeviceSession
import duit.server.domain.diary.DiaryApi
import duit.server.domain.diary.DiaryApi.Companion.change
import duit.server.domain.diary.DiaryApi.Companion.hashOf
import duit.server.domain.diary.DiaryCipher
import duit.server.domain.diary.entity.DiaryContent
import duit.server.domain.diary.service.DiaryLedger
import duit.server.domain.sync.service.SyncPushNotifier
import duit.server.support.CommittedIntegrationTestSupport
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate

@DisplayName("POST /api/v1/diary/sync - 일지를 기기끼리 맞추기")
class DiarySyncIntegrationTest : CommittedIntegrationTestSupport() {

    @MockkBean(relaxed = true)
    private lateinit var syncPushNotifier: SyncPushNotifier

    private val cipher = DiaryCipher(VAULT_ID)
    private val pageId = pageOf(0)

    private var userId: Long = 0
    private lateinit var phoneDevice: DeviceSession
    private lateinit var tabletDevice: DeviceSession
    private lateinit var phone: DiaryApi
    private lateinit var tablet: DiaryApi

    @BeforeEach
    fun setUp() {
        userId = createUser()
        phoneDevice = createDevice(userId, name = "내 폰")
        tabletDevice = createDevice(userId, name = "태블릿")
        phone = diaryOf(phoneDevice).apply { turnOn().andExpect(status().isCreated) }
        tablet = diaryOf(tabletDevice).apply { open().andExpect(status().isNoContent) }
    }

    @Nested
    @DisplayName("저장하고 받기")
    inner class Exchange {

        @Test
        fun `한 기기에서 쓴 장을 다른 기기가 그대로 받는다`() {
            val body = locked("첫 야간")
            val before = System.currentTimeMillis()

            val sent = phone.sync(change(pageId, 0, body))

            val saved = sent["saved"].single()
            assertThat(saved["id"].textValue()).isEqualTo(pageId)
            assertThat(saved["version"].intValue()).isEqualTo(1)
            assertThat(saved["savedAt"].longValue()).isBetween(before, System.currentTimeMillis())
            assertThat(listOf("entries", "conflicts", "rejected")).allSatisfy { assertThat(sent[it]).isEmpty() }

            val received = tablet.sync()["entries"].single()
            assertThat(received["id"].textValue()).isEqualTo(pageId)
            assertThat(received["version"].intValue()).isEqualTo(1)
            assertThat(received["body"].binaryValue()).isEqualTo(body)
            assertThat(received["photoHash"].isNull).isTrue()
            assertThat(received["savedAt"].longValue()).isEqualTo(saved["savedAt"].longValue())

            val vault = tablet.getVault().json()
            assertThat(vault["entryCount"].longValue()).isEqualTo(1)
            assertThat(vault["lastSavedAt"].longValue()).isEqualTo(saved["savedAt"].longValue())
        }

        @Test
        fun `처음에는 모두 받고, 그 뒤로는 바뀐 장만 받는다`() {
            val first = phone.sync(change(pageOf(1), 0, locked("하나")), change(pageOf(2), 0, locked("둘")))
            val received = tablet.sync()
            assertThat(received["reset"].booleanValue()).isTrue()
            assertThat(received["entries"].ids()).containsExactly(pageOf(1), pageOf(2))

            phone.sync(change(pageOf(2), 1, locked("둘, 고침")), cursor = first.cursor())

            val next = tablet.sync(cursor = received.cursor())
            assertThat(next["reset"].booleanValue()).isFalse()
            assertThat(next["entries"].ids()).containsExactly(pageOf(2))
            assertThat(next["entries"].single()["version"].intValue()).isEqualTo(2)
            assertThat(tablet.sync(cursor = next.cursor())["entries"]).isEmpty()
        }

        @Test
        fun `방금 저장한 장은 다시 주지 않고, 다른 기기가 쓴 장은 함께 준다`() {
            phone.sync(change(pageOf(1), 0, locked("폰에서")))

            val response = tablet.sync(change(pageOf(2), 0, locked("태블릿에서")))

            assertThat(response["saved"].ids()).containsExactly(pageOf(2))
            assertThat(response["entries"].ids()).containsExactly(pageOf(1))
            assertThat(tablet.sync(cursor = response.cursor())["entries"]).isEmpty()
        }

        @Test
        fun `지운 장은 글과 사진 없이 가고, 장 수에 세지 않는다`() {
            val photo = cipher.lockPhoto("사진".toByteArray())
            phone.putPhoto(photo)
            val first = phone.sync(change(pageId, 0, locked("지울 글"), hashOf(photo)))
            val tabletCursor = tablet.sync().cursor()

            phone.sync(change(pageId, 1, null, hashOf(photo)), cursor = first.cursor())

            val deleted = tablet.sync(cursor = tabletCursor)["entries"].single()
            assertThat(deleted["version"].intValue()).isEqualTo(2)
            assertThat(deleted["body"].isNull).isTrue()
            assertThat(deleted["photoHash"].isNull).isTrue()
            assertThat(phone.getVault().json()["entryCount"].longValue()).isZero()
        }

        @Test
        fun `한 번에 100장까지 주고, 이어 받으면 모두 온다`() {
            val ids = List(205) { pageOf(it) }
            ids.chunked(100).forEach { chunk -> phone.sync(chunk.map { change(it, 0, locked("글")) }) }

            val pages = receiveAll(tablet)

            assertThat(pages.map { it["entries"].size() }).containsExactly(100, 100, 5)
            assertThat(pages.map { it["more"].booleanValue() }).containsExactly(true, true, false)
            assertThat(pages.map { it["reset"].booleanValue() }).containsExactly(true, false, false)
            assertThat(pages.flatMap { it["entries"].ids() }).containsExactlyElementsOf(ids)
        }

        @Test
        fun `긴 장이 많으면 100장이 되기 전에 나눠 준다`() {
            val longest = locked("가".repeat((DiaryContent.MAX_BODY_BYTES - 29) / 3))
            val ids = List(40) { pageOf(it) }
            ids.forEach { phone.sync(change(it, 0, longest)) }

            val pages = receiveAll(tablet)

            assertThat(pages).allSatisfy { page ->
                assertThat(page["entries"].sumOf { it["body"].binaryValue().size }).isLessThanOrEqualTo(DiaryLedger.PAGE_BYTES)
            }
            assertThat(pages.size).isGreaterThan(1)
            assertThat(pages.flatMap { it["entries"].ids() }).containsExactlyElementsOf(ids)
        }

        @Test
        fun `나눠 보내는 동안에는 받을 장을 주지 않고 마지막 요청에 준다`() {
            tablet.sync(change(pageOf(1), 0, locked("태블릿에서")))

            val part = phone.sync(change(pageOf(2), 0, locked("하나")), more = true)
            assertThat(part["saved"].ids()).containsExactly(pageOf(2))
            assertThat(part["entries"]).isEmpty()
            assertThat(part["more"].booleanValue()).isTrue()

            val last = phone.sync(change(pageOf(3), 0, locked("둘")), cursor = part.cursor())
            assertThat(last["entries"].ids()).contains(pageOf(1))
            assertThat(last["more"].booleanValue()).isFalse()
        }

        @Test
        fun `저장한 장이 있을 때만 다른 기기를 깨운다`() {
            val body = locked("첫 야간")
            val first = phone.sync(change(pageId, 0, body))
            verify(exactly = 1) { syncPushNotifier.changed(userId, phoneDevice.deviceId) }

            phone.sync(cursor = first.cursor())
            phone.sync(change(pageId, 0, body), cursor = first.cursor())
            phone.sync(change(pageId, 0, locked("보지 못한 변경 위에")), cursor = first.cursor())

            verify(exactly = 1) { syncPushNotifier.changed(any(), any()) }
        }
    }

    @Nested
    @DisplayName("두 기기에서 같은 장을 썼을 때")
    inner class Conflicts {

        @Test
        fun `둘 다 새로 썼으면 나중에 온 글을 저장하지 않고 앞의 글을 돌려준다, 합쳐서 다시 보내면 저장한다`() {
            val fromPhone = locked("폰에서 쓴 글")
            phone.sync(change(pageId, 0, fromPhone))

            val refused = tablet.sync(change(pageId, 0, locked("태블릿에서 쓴 글")))

            assertThat(refused["saved"]).isEmpty()
            assertThat(refused["entries"]).isEmpty()
            val conflict = refused["conflicts"].single()
            assertThat(conflict["id"].textValue()).isEqualTo(pageId)
            assertThat(conflict["version"].intValue()).isEqualTo(1)
            assertThat(conflict["body"].binaryValue()).isEqualTo(fromPhone)
            assertThat(storedBody()).isEqualTo(fromPhone)

            val merged = locked("폰에서 쓴 글\n태블릿에서 쓴 글")
            val accepted = tablet.sync(change(pageId, 1, merged), cursor = refused.cursor())
            assertThat(accepted["saved"].single()["version"].intValue()).isEqualTo(2)
            assertThat(storedBody()).isEqualTo(merged)
        }

        @Test
        fun `받아 본 뒤에 다른 기기가 고쳤으면 덮어쓰지 않는다`() {
            phone.sync(change(pageId, 0, locked("처음")))
            val tabletCursor = tablet.sync().cursor()
            val newest = locked("처음\n폰에서 이어 쓴 글")
            phone.syncAfterReceiving(change(pageId, 1, newest))

            val response = tablet.sync(change(pageId, 1, locked("처음\n태블릿에서 이어 쓴 글")), cursor = tabletCursor)

            assertThat(response["conflicts"].single()["body"].binaryValue()).isEqualTo(newest)
            assertThat(storedBody()).isEqualTo(newest)
        }

        @Test
        fun `서버에 없는 version 을 보았다고 해도 덮어쓰지 않는다`() {
            val body = locked("처음")
            phone.sync(change(pageId, 0, body))

            listOf(-1, 0, 2, Int.MAX_VALUE).forEach { version ->
                assertThat(tablet.syncAfterReceiving(change(pageId, version, locked("다른 글")))["conflicts"]).hasSize(1)
            }
            assertThat(storedBody()).isEqualTo(body)
        }

        @Test
        fun `한 요청에 같은 장이 두 번 있어도 뒤의 것이 앞의 것을 덮지 않는다`() {
            val first = locked("앞의 글")

            val response = phone.syncAfterReceiving(change(pageId, 0, first), change(pageId, 0, locked("뒤의 글")))

            assertThat(response["saved"]).hasSize(1)
            assertThat(response["conflicts"].single()["body"].binaryValue()).isEqualTo(first)
            assertThat(storedBody()).isEqualTo(first)
        }

        @Test
        fun `다른 기기가 지운 장을 고쳤으면 지웠다고 알려 주고, 그 version 으로 다시 보내면 되살아난다`() {
            phone.sync(change(pageId, 0, locked("처음")))
            val tabletCursor = tablet.sync().cursor()
            phone.syncAfterReceiving(change(pageId, 1, null))

            val mine = locked("처음\n태블릿에서 이어 쓴 글")
            val refused = tablet.sync(change(pageId, 1, mine), cursor = tabletCursor)
            assertThat(refused["conflicts"].single()["body"].isNull).isTrue()
            assertThat(refused["conflicts"].single()["version"].intValue()).isEqualTo(2)

            val revived = tablet.sync(change(pageId, 2, mine), cursor = refused.cursor())
            assertThat(revived["saved"].single()["version"].intValue()).isEqualTo(3)
            assertThat(storedBody()).isEqualTo(mine)
            assertThat(phone.getVault().json()["entryCount"].longValue()).isEqualTo(1)
        }

        @Test
        fun `보지 못한 글이 있는 장은 지우지도 않는다`() {
            phone.sync(change(pageId, 0, locked("처음")))
            val tabletCursor = tablet.sync().cursor()
            val newest = locked("처음\n폰에서 이어 쓴 글")
            phone.syncAfterReceiving(change(pageId, 1, newest))

            val response = tablet.sync(change(pageId, 1, null), cursor = tabletCursor)

            assertThat(response["conflicts"].single()["body"].binaryValue()).isEqualTo(newest)
            assertThat(storedBody()).isEqualTo(newest)
        }
    }

    @Nested
    @DisplayName("응답을 받지 못했을 때")
    inner class Resend {

        @Test
        fun `같은 내용을 다시 보내면 이미 저장한 것으로 치고 같은 version 을 준다`() {
            val first = phone.sync(change(pageId, 0, locked("처음")))
            val edited = change(pageId, 1, locked("처음\n이어 쓴 글"))
            val answered = phone.sync(edited, cursor = first.cursor())

            val again = phone.sync(edited, cursor = first.cursor())

            assertThat(again["conflicts"]).isEmpty()
            assertThat(again["saved"]).isEqualTo(answered["saved"])
            assertThat(again.cursor()).isEqualTo(answered.cursor())
        }

        @Test
        fun `지우기를 다시 보내도 한 번 지운 것과 같다`() {
            val cursor = phone.sync(change(pageId, 0, locked("처음"))).cursor()
            phone.sync(change(pageId, 1, null), cursor = cursor)

            val again = phone.sync(change(pageId, 1, null), cursor = cursor)

            assertThat(again["conflicts"]).isEmpty()
            assertThat(again["saved"].single()["version"].intValue()).isEqualTo(2)
        }

        @Test
        fun `다시 보내기 전에 다른 기기가 고쳤으면 그 글을 돌려받는다`() {
            val fromPhone = change(pageId, 0, locked("폰에서"))
            val cursor = phone.sync().cursor()
            phone.sync(fromPhone, cursor = cursor)
            val newest = locked("폰에서\n태블릿에서")
            tablet.syncAfterReceiving(change(pageId, 1, newest))

            val again = phone.sync(fromPhone, cursor = cursor)

            assertThat(again["saved"]).isEmpty()
            assertThat(again["conflicts"].single()["version"].intValue()).isEqualTo(2)
            assertThat(again["conflicts"].single()["body"].binaryValue()).isEqualTo(newest)
            assertThat(storedBody()).isEqualTo(newest)
        }
    }

    @Nested
    @DisplayName("서버가 모르는 cursor")
    inner class UnknownCursor {

        @Test
        fun `처음부터 다시 준다`() {
            val current = phone.sync(change(pageId, 0, locked("첫 야간"))).cursor()
            val ahead = current.substringBefore('.') + ".999"

            listOf("엉뚱한 값", "zzz.1", ahead).forEach { cursor ->
                val response = tablet.sync(cursor = cursor)
                assertThat(response["reset"].booleanValue()).isTrue()
                assertThat(response["entries"].ids()).containsExactly(pageId)
                assertThat(response.cursor()).isEqualTo(current)
            }
        }

        @Test
        fun `백업에서 되살린 뒤에는 version 이 같아도 다른 글일 수 있으므로 덮어쓰지 않는다`() {
            val restored = locked("백업에 있던 글")
            val cursor = phone.sync(change(pageId, 0, restored)).cursor()
            transactionTemplate.executeWithoutResult {
                entityManager.createNativeQuery("UPDATE diary_vaults SET epoch = :now WHERE user_id = :userId")
                    .setParameter("now", System.currentTimeMillis()).setParameter("userId", userId).executeUpdate()
            }

            val response = phone.sync(change(pageId, 1, locked("백업 뒤에 쓴 글")), cursor = cursor)

            assertThat(response["reset"].booleanValue()).isTrue()
            assertThat(response["saved"]).isEmpty()
            assertThat(response["conflicts"].single()["body"].binaryValue()).isEqualTo(restored)
            assertThat(storedBody()).isEqualTo(restored)
        }
    }

    @Nested
    @DisplayName("받을 수 없는 요청")
    inner class Rejections {

        @Test
        fun `받을 수 없는 장만 이유와 함께 돌려주고 나머지는 저장한다`() {
            val body = locked("글")
            val tooLong = ByteArray(DiaryContent.MAX_BODY_BYTES + 1) { 1 }
            val longest = ByteArray(DiaryContent.MAX_BODY_BYTES) { 1 }

            val response = phone.sync(
                change("짧은id", 0, body),
                change("a".repeat(44), 0, body),
                change(pageOf(1), 0, body) + ("body" to "base64 가 아닌 글"),
                change(pageOf(2), 0, body) + ("body" to 1),
                change(pageOf(3), 0, "잠그지 않은 아주 긴 하루의 이야기".toByteArray()),
                change(pageOf(4), 0, tooLong),
                change(pageOf(5), 0, body, photoHash = "그림"),
                change(pageOf(6), 0, body, photoHash = "a".repeat(64)),
                change(pageOf(7), 0, longest),
            )

            assertThat(response["rejected"].associate { it["id"].textValue() to it["message"].textValue() }).isEqualTo(
                mapOf(
                    "짧은id" to "장의 ID 가 아닙니다",
                    "a".repeat(44) to "장의 ID 가 아닙니다",
                    pageOf(1) to "body 는 base64 여야 합니다",
                    pageOf(2) to "body 는 글자여야 합니다",
                    pageOf(3) to "앱에서 잠근 내용이 아닙니다",
                    pageOf(4) to "한 장은 64KB까지 쓸 수 있습니다",
                    pageOf(5) to "사진의 해시가 아닙니다",
                    pageOf(6) to "사진이 없습니다. 사진을 먼저 올려 주세요",
                )
            )
            assertThat(response["saved"].ids()).containsExactly(pageOf(7))
            assertThat(tablet.sync()["entries"].ids()).containsExactly(pageOf(7))
        }

        @Test
        fun `body 나 photoHash 가 빠졌으면 비운 것으로 읽지 않고 돌려준다`() {
            phone.sync(change(pageId, 0, locked("처음")))

            val withoutBody = phone.sync(change(pageId, 1, null) - "body")
            val withoutPhotoHash = phone.sync(change(pageId, 1, locked("고친 글")) - "photoHash")

            assertThat(withoutBody["rejected"].single()["message"].textValue()).isEqualTo("body 가 없습니다. 비우려면 null 을 보내 주세요")
            assertThat(withoutPhotoHash["rejected"].single()["message"].textValue())
                .isEqualTo("photoHash 가 없습니다. 비우려면 null 을 보내 주세요")
            assertThat(tablet.sync()["entries"].single()["version"].intValue()).isEqualTo(1)
        }

        @Test
        fun `거절한 장이 다른 기기에서 바뀌었으면 바뀐 장은 그대로 온다`() {
            val body = locked("태블릿에서")
            tablet.sync(change(pageId, 0, body))

            val response = phone.sync(change(pageId, 0, "잠그지 않은 아주 긴 하루의 이야기".toByteArray()))

            assertThat(response["rejected"]).hasSize(1)
            assertThat(response["entries"].single()["body"].binaryValue()).isEqualTo(body)
        }

        @Test
        fun `100장을 넘으면 400, 본문이 너무 크면 끝까지 읽지 않고 413`() {
            phone.requestSync(List(101) { change(pageOf(it), 0, locked("글")) }).andExpect(status().isBadRequest)

            phone.requestSync(listOf(change(pageId, 0, ByteArray(RequestBodyLimitConfig.DIARY_MAX_BYTES))))
                .andExpect(status().isPayloadTooLarge).andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"))
            assertThat(tablet.sync()["entries"]).isEmpty()
        }

        @Test
        fun `장은 지운 것까지 10,000개까지고, 있던 장은 계속 고칠 수 있다`() {
            fillPages(DiaryLedger.MAX_ENTRIES - 1)

            val response = phone.sync(change(pageOf(1), 0, null), change(pageOf(2), 0, locked("한 장 더")))

            assertThat(response["saved"].ids()).containsExactly(pageOf(1))
            assertThat(response["rejected"].single()["id"].textValue()).isEqualTo(pageOf(2))
            assertThat(response["rejected"].single()["message"].textValue()).isEqualTo("일지는 10000장까지 저장할 수 있습니다")
            assertThat(phone.syncAfterReceiving(change(pageOf(1), 1, locked("되살림")))["saved"]).hasSize(1)
        }
    }

    /** 저장된 장을 모두 받아 본 기기가 보낸다 */
    private fun DiaryApi.syncAfterReceiving(vararg changes: Map<String, Any?>): JsonNode = sync(*changes, cursor = sync().cursor())

    /** 끝까지 이어 받는다 */
    private fun receiveAll(api: DiaryApi): List<JsonNode> =
        generateSequence(api.sync()) { page -> if (page["more"].booleanValue()) api.sync(cursor = page.cursor()) else null }.toList()

    private fun fillPages(count: Int) = transactionTemplate.executeWithoutResult {
        entityManager.createNativeQuery(
            "INSERT INTO diary_entries (user_id, entry_id, version, revision, saved_at, deleted) " +
                "SELECT CAST(:userId AS BIGINT), CONCAT('filled-page-', LPAD(x, 10, '0')), 1, 0, NOW(), TRUE FROM SYSTEM_RANGE(1, :count)"
        ).setParameter("userId", userId).setParameter("count", count).executeUpdate()
    }

    private fun storedBody(): ByteArray? = entityManager
        .createQuery("SELECT e.body FROM DiaryEntry e WHERE e.id.userId = :userId AND e.id.entryId = :id", ByteArray::class.java)
        .setParameter("userId", userId).setParameter("id", pageId).singleResult

    private fun pageOf(day: Int): String = cipher.entryId("NURSE", LocalDate.of(2026, 1, 1).plusDays(day.toLong()).toString())

    private fun locked(text: String): ByteArray = cipher.lockEntry(pageId, text)

    private fun diaryOf(device: DeviceSession) = DiaryApi(mockMvc, objectMapper, authHeader(userId, device), VAULT_ID)

    private fun JsonNode.cursor(): String = this["cursor"].textValue()

    private fun JsonNode.ids(): List<String> = map { it["id"].textValue() }

    companion object {
        private const val VAULT_ID = "0f8fad5b-d9cb-469f-a165-70867728950e"
    }
}
