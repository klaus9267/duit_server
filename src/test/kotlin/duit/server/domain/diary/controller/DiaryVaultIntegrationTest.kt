package duit.server.domain.diary.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.application.security.DeviceSession
import duit.server.domain.diary.DiaryApi
import duit.server.domain.diary.DiaryApi.Companion.change
import duit.server.domain.diary.DiaryApi.Companion.hashOf
import duit.server.domain.diary.DiaryApi.Companion.wrappedKey
import duit.server.domain.diary.DiaryCipher
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@DisplayName("/api/v1/diary/vault - 일지를 다른 기기에서도 보기")
class DiaryVaultIntegrationTest : CommittedIntegrationTestSupport() {

    private val cipher = DiaryCipher(VAULT_ID)
    private val pageId = cipher.entryId("NURSE", "2026-12-26")
    private val page = cipher.lockEntry(pageId, "첫 야간")
    private val photo = cipher.lockPhoto("사진".toByteArray())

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
        phone = diaryOf(userId, phoneDevice)
        tablet = diaryOf(userId, tabletDevice)
    }

    @Nested
    @DisplayName("켜기")
    inner class TurnOn {

        @Test
        fun `켜면 이 기기에서 열리고, 다른 기기는 열쇠를 받지만 아직 잠겨 있다`() {
            val turnedOn = phone.turnOn(passwordKey = wrappedKey(1), recoveryKey = wrappedKey(2)).andExpect(status().isCreated).json()

            assertThat(turnedOn["vaultId"].textValue()).isEqualTo(VAULT_ID)
            assertThat(turnedOn["keyVersion"].intValue()).isEqualTo(1)
            assertThat(turnedOn["passwordKey"]).isEqualTo(jsonOf(wrappedKey(1)))
            assertThat(turnedOn["recoveryKey"]).isEqualTo(jsonOf(wrappedKey(2)))
            assertThat(turnedOn["entryCount"].longValue()).isZero()
            assertThat(turnedOn["lastSavedAt"].isNull).isTrue()
            assertThat(turnedOn["open"].booleanValue()).isTrue()

            val seenByTablet = tablet.getVault().andExpect(status().isOk).json()
            assertThat(seenByTablet["passwordKey"]).isEqualTo(turnedOn["passwordKey"])
            assertThat(seenByTablet["recoveryKey"]).isEqualTo(turnedOn["recoveryKey"])
            assertThat(seenByTablet["open"].booleanValue()).isFalse()
        }

        @Test
        fun `응답을 받지 못해 다시 보내면 있던 것을 그대로 준다`() {
            phone.turnOn()
            phone.sync(change(pageId, 0, page))

            val again = phone.turnOn().andExpect(status().isCreated).json()

            assertThat(again["vaultId"].textValue()).isEqualTo(VAULT_ID)
            assertThat(again["keyVersion"].intValue()).isEqualTo(1)
            assertThat(again["entryCount"].longValue()).isEqualTo(1)
            assertThat(again["open"].booleanValue()).isTrue()
        }

        @Test
        fun `다른 기기가 먼저 켰으면 409 이고, 앞의 것이 그대로 남는다`() {
            phone.turnOn(passwordKey = wrappedKey(1))

            tablet.turnOn(vaultId = OTHER_VAULT_ID, passwordKey = wrappedKey(9)).andExpectConflict("DIARY_ALREADY_ON")

            val vault = tablet.getVault().json()
            assertThat(vault["vaultId"].textValue()).isEqualTo(VAULT_ID)
            assertThat(vault["passwordKey"]).isEqualTo(jsonOf(wrappedKey(1)))
            assertThat(vault["open"].booleanValue()).isFalse()
        }

        @Test
        fun `켜지 않았으면 404`() {
            phone.getVault().andExpect(status().isNotFound)
        }

        @Test
        fun `감싼 열쇠의 값이 정해진 범위를 벗어나면 400, 끝의 값까지는 받는다`() {
            val outOfRange = listOf(
                "salt" to ByteArray(15), "salt" to ByteArray(65),
                "memoryKib" to 19_455, "memoryKib" to 1_048_577,
                "iterations" to 1, "iterations" to 21,
                "parallelism" to 0, "parallelism" to 9,
                "wrappedKey" to ByteArray(47), "wrappedKey" to ByteArray(129),
                "salt" to null, "iterations" to null, "wrappedKey" to "base64 가 아닌 글",
            )
            outOfRange.forEach { change ->
                phone.turnOn(passwordKey = wrappedKey(1) + change).andExpect(status().isBadRequest)
                phone.turnOn(recoveryKey = wrappedKey(1) + change).andExpect(status().isBadRequest)
            }
            listOf("a".repeat(15), "a".repeat(37), "0f8fad5b d9cb 469f a165").forEach {
                phone.turnOn(vaultId = it).andExpect(status().isBadRequest)
            }
            phone.getVault().andExpect(status().isNotFound)

            val smallest = mapOf("salt" to ByteArray(16), "memoryKib" to 19_456, "iterations" to 2, "parallelism" to 1, "wrappedKey" to ByteArray(48))
            val largest = mapOf("salt" to ByteArray(64), "memoryKib" to 1_048_576, "iterations" to 20, "parallelism" to 8, "wrappedKey" to ByteArray(128))
            phone.turnOn(passwordKey = smallest, recoveryKey = largest).andExpect(status().isCreated)
        }
    }

    @Nested
    @DisplayName("비밀번호와 복구 코드 바꾸기")
    inner class ChangeKeys {

        @BeforeEach
        fun turnOn() {
            phone.turnOn(passwordKey = wrappedKey(1), recoveryKey = wrappedKey(2))
            tablet.open()
        }

        @Test
        fun `비밀번호를 바꾸면 그것으로 감싼 열쇠만 바뀌고, 장과 열어 둔 다른 기기는 그대로다`() {
            phone.sync(change(pageId, 0, page))

            val changed = phone.changeKeys(keyVersion = 1, passwordKey = wrappedKey(3)).andExpect(status().isOk).json()

            assertThat(changed["keyVersion"].intValue()).isEqualTo(2)
            assertThat(changed["passwordKey"]).isEqualTo(jsonOf(wrappedKey(3)))
            assertThat(changed["recoveryKey"]).isEqualTo(jsonOf(wrappedKey(2)))
            assertThat(tablet.sync()["entries"].single()["body"].binaryValue()).isEqualTo(page)
        }

        @Test
        fun `복구 코드만 새로 만들 수 있다`() {
            phone.changeKeys(keyVersion = 1, recoveryKey = wrappedKey(4)).andExpect(status().isOk)

            val vault = tablet.getVault().json()
            assertThat(vault["passwordKey"]).isEqualTo(jsonOf(wrappedKey(1)))
            assertThat(vault["recoveryKey"]).isEqualTo(jsonOf(wrappedKey(4)))
        }

        @Test
        fun `응답을 받지 못해 다시 보내도 한 번 바꾼 것과 같다`() {
            phone.changeKeys(keyVersion = 1, passwordKey = wrappedKey(3))

            val again = phone.changeKeys(keyVersion = 1, passwordKey = wrappedKey(3)).andExpect(status().isOk).json()

            assertThat(again["keyVersion"].intValue()).isEqualTo(2)
        }

        @Test
        fun `그사이 다른 기기가 바꿨으면 409 이고 덮어쓰지 않는다`() {
            phone.changeKeys(keyVersion = 1, passwordKey = wrappedKey(3))

            tablet.changeKeys(keyVersion = 1, passwordKey = wrappedKey(5)).andExpectConflict("DIARY_KEYS_CHANGED")
            tablet.changeKeys(keyVersion = 1, recoveryKey = wrappedKey(6)).andExpectConflict("DIARY_KEYS_CHANGED")

            val vault = tablet.getVault().json()
            assertThat(vault["keyVersion"].intValue()).isEqualTo(2)
            assertThat(vault["passwordKey"]).isEqualTo(jsonOf(wrappedKey(3)))
            assertThat(vault["recoveryKey"]).isEqualTo(jsonOf(wrappedKey(2)))
        }

        @Test
        fun `바꿀 것이 없거나 받을 수 없는 열쇠면 400`() {
            phone.changeKeys(keyVersion = 1).andExpect(status().isBadRequest)
            phone.changeKeys(keyVersion = 1, passwordKey = wrappedKey(3) + ("iterations" to 1)).andExpect(status().isBadRequest)
        }

        @Test
        fun `잠긴 기기나 지금 켜진 일지가 아니면 409`() {
            phone.lock(tabletDevice.deviceId)

            tablet.changeKeys(keyVersion = 1, passwordKey = wrappedKey(3)).andExpectConflict("DIARY_LOCKED")
            phone.changeKeys(keyVersion = 1, passwordKey = wrappedKey(3), vaultId = OTHER_VAULT_ID).andExpectConflict("DIARY_VAULT_CHANGED")
        }
    }

    @Nested
    @DisplayName("끄기")
    inner class TurnOff {

        @BeforeEach
        fun turnOnAndWrite() {
            phone.turnOn()
            phone.putPhoto(photo).andExpect(status().isNoContent)
            phone.sync(change(pageId, 0, page, hashOf(photo)))
        }

        @Test
        fun `끄면 장과 사진과 열쇠가 모두 지워진다, 이미 꺼져 있어도 204`() {
            assertThat(countRows()).isEqualTo(mapOf("DiaryVault" to 1L, "DiaryEntry" to 1L, "DiaryPhoto" to 1L))

            repeat(2) { phone.turnOff().andExpect(status().isNoContent) }

            assertThat(countRows()).isEqualTo(mapOf("DiaryVault" to 0L, "DiaryEntry" to 0L, "DiaryPhoto" to 0L))
            phone.getVault().andExpect(status().isNotFound)
            phone.requestSync(listOf(change(pageId, 1, page))).andExpectConflict("DIARY_VAULT_CHANGED")
            phone.requestSync().andExpectConflict("DIARY_VAULT_CHANGED")
            phone.getPhoto(hashOf(photo)).andExpectConflict("DIARY_VAULT_CHANGED")
            phone.open().andExpectConflict("DIARY_VAULT_CHANGED")
        }

        @Test
        fun `다른 일지를 끄라는 요청이면 409 이고 아무것도 지우지 않는다`() {
            phone.turnOff(vaultId = OTHER_VAULT_ID).andExpectConflict("DIARY_VAULT_CHANGED")

            assertThat(countRows().values).containsOnly(1L)
        }

        @Test
        fun `비밀번호를 잊어 잠긴 기기에서도 끌 수 있다`() {
            tablet.turnOff().andExpect(status().isNoContent)

            assertThat(countRows().values).containsOnly(0L)
        }

        @Test
        fun `새로 켜면 열어 두었던 다른 기기도 잠기고, 앞의 일지로 늦게 온 요청은 받지 않는다`() {
            tablet.open()
            phone.turnOff()
            phone.turnOn(vaultId = OTHER_VAULT_ID).andExpect(status().isCreated)

            assertThat(tablet.getVault().json()["open"].booleanValue()).isFalse()
            tablet.requestSync(listOf(change(pageId, 1, page))).andExpectConflict("DIARY_VAULT_CHANGED")
            tablet.requestSync(vaultId = OTHER_VAULT_ID).andExpectConflict("DIARY_LOCKED")
            tablet.open().andExpectConflict("DIARY_VAULT_CHANGED")
            tablet.turnOff().andExpectConflict("DIARY_VAULT_CHANGED")
            tablet.putPhoto(photo).andExpectConflict("DIARY_VAULT_CHANGED")

            assertThat(countRows()).isEqualTo(mapOf("DiaryVault" to 1L, "DiaryEntry" to 0L, "DiaryPhoto" to 0L))
        }

        @Test
        fun `다른 회원의 일지는 그대로다`() {
            val otherUserId = createUser()
            val other = diaryOf(otherUserId, createDevice(otherUserId))
            other.turnOn().andExpect(status().isCreated)
            other.sync(change(pageId, 0, page))

            phone.turnOff()

            assertThat(other.getVault().json()["entryCount"].longValue()).isEqualTo(1)
            assertThat(other.sync()["entries"]).hasSize(1)
        }
    }

    @Nested
    @DisplayName("기기에서 열고 잠그기")
    inner class OpenAndLock {

        @Test
        fun `연 기기만 받을 수 있고, 다른 기기에서 잠그면 다시 열 때까지 받지 못한다`() {
            phone.turnOn()
            phone.sync(change(pageId, 0, page))
            tablet.requestSync().andExpectConflict("DIARY_LOCKED")

            tablet.open().andExpect(status().isNoContent)
            assertThat(tablet.sync()["entries"]).hasSize(1)

            repeat(2) { phone.lock(tabletDevice.deviceId).andExpect(status().isNoContent) }
            tablet.requestSync().andExpectConflict("DIARY_LOCKED")
            tablet.requestSync(listOf(change(pageId, 1, page))).andExpectConflict("DIARY_LOCKED")
            assertThat(tablet.getVault().json()["open"].booleanValue()).isFalse()
            assertThat(phone.getVault().json()["open"].booleanValue()).isTrue()

            tablet.open().andExpect(status().isNoContent)
            assertThat(tablet.sync()["entries"]).hasSize(1)
        }

        @Test
        fun `지금 기기도 잠글 수 있다`() {
            phone.turnOn()

            phone.lock(phoneDevice.deviceId).andExpect(status().isNoContent)

            phone.requestSync().andExpectConflict("DIARY_LOCKED")
        }

        @Test
        fun `지금 켜진 일지가 아니면 열 수 없다`() {
            phone.open().andExpectConflict("DIARY_VAULT_CHANGED")
            phone.turnOn()

            tablet.open(vaultId = OTHER_VAULT_ID).andExpectConflict("DIARY_VAULT_CHANGED")

            tablet.requestSync().andExpectConflict("DIARY_LOCKED")
        }

        @Test
        fun `남의 기기나 없는 기기면 404 이고, 남의 기기는 그대로 열려 있다`() {
            phone.turnOn()
            val stranger = createUser().let { diaryOf(it, createDevice(it)) }

            stranger.lock(phoneDevice.deviceId).andExpect(status().isNotFound)
            stranger.lock(999_999_999).andExpect(status().isNotFound)

            phone.requestSync().andExpect(status().isOk)
        }
    }

    @Test
    fun `기기 정보 없이 로그인했으면 409, 로그인하지 않았으면 401`() {
        phone.turnOn()

        everyRequest(DiaryApi(mockMvc, objectMapper, authHeader(userId), VAULT_ID)).forEach {
            it.andExpect(status().isConflict)
                .andExpect(jsonPath("$.message").value("기기 정보 없이 로그인한 상태입니다. 다시 로그인해 주세요."))
        }
        everyRequest(DiaryApi(mockMvc, objectMapper, authorization = null, VAULT_ID)).forEach { it.andExpect(status().isUnauthorized) }

        assertThat(phone.getVault().json()["open"].booleanValue()).isTrue()
    }

    private fun everyRequest(api: DiaryApi): List<ResultActions> = listOf(
        api.getVault(),
        api.turnOn(),
        api.changeKeys(keyVersion = 1, passwordKey = wrappedKey(3)),
        api.turnOff(),
        api.open(),
        api.lock(phoneDevice.deviceId),
        api.requestSync(),
        api.requestSync(listOf(change(pageId, 0, page))),
        api.putPhoto(photo),
        api.getPhoto(hashOf(photo)),
    )

    private fun countRows(): Map<String, Long> = listOf("DiaryVault", "DiaryEntry", "DiaryPhoto").associateWith { entity ->
        entityManager.createQuery("SELECT COUNT(e) FROM $entity e WHERE e.user.id = :userId", Long::class.javaObjectType)
            .setParameter("userId", userId).singleResult
    }

    private fun diaryOf(user: Long, device: DeviceSession) = DiaryApi(mockMvc, objectMapper, authHeader(user, device), VAULT_ID)

    private fun jsonOf(value: Any): JsonNode = objectMapper.readTree(objectMapper.writeValueAsString(value))

    private fun ResultActions.andExpectConflict(code: String): ResultActions =
        andExpect(status().isConflict).andExpect(jsonPath("$.code").value(code))

    companion object {
        private const val VAULT_ID = "0f8fad5b-d9cb-469f-a165-70867728950e"
        private const val OTHER_VAULT_ID = "7c9e6679-7425-40de-944b-e07fc1f90ae7"
    }
}
