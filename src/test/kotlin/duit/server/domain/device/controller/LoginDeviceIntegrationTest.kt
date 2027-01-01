package duit.server.domain.device.controller

import com.ninjasquad.springmockk.MockkBean
import com.ninjasquad.springmockk.SpykBean
import duit.server.domain.auth.dto.FirebaseTokenClaims
import duit.server.domain.device.service.LoginDeviceService
import duit.server.domain.diary.DiaryApi
import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.domain.user.repository.UserRepository
import duit.server.infrastructure.external.firebase.FCMService
import duit.server.infrastructure.external.firebase.FirebaseTokenVerifier
import duit.server.infrastructure.external.firebase.InvalidIdTokenException
import duit.server.infrastructure.external.firebase.SilentPushType
import duit.server.support.IntegrationTestSupport
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

/** 로그아웃은 커밋된 뒤에 반영되므로 테스트 트랜잭션에 합류하지 않고 실제로 커밋한다. 만든 회원은 끝날 때 지운다 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("로그인한 기기 (/api/v2/auth/social, /api/v1/devices)")
class LoginDeviceIntegrationTest : IntegrationTestSupport() {

    @MockkBean
    private lateinit var firebaseTokenVerifier: FirebaseTokenVerifier

    @SpykBean
    private lateinit var fcmService: FCMService

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userDeviceTokenRepository: UserDeviceTokenRepository

    private val uids = mutableListOf<String>()
    private lateinit var uid: String

    /** 소셜 로그인을 한 시각. 앱이 저장해 둔 로그인으로 다시 들어오면 그대로고, 사람이 새로 로그인하면 바뀐다 */
    private val signedInAt = Instant.now().epochSecond - 3_600

    @BeforeEach
    fun setUp() {
        clearMocks(firebaseTokenVerifier, fcmService)
        uid = newUid()
    }

    @AfterEach
    fun deleteCreatedUsers() {
        transactionTemplate.executeWithoutResult {
            uids.mapNotNull(userRepository::findByProviderId).forEach(userRepository::delete)
        }
        uids.clear()
    }

    @Nested
    @DisplayName("기기 로그인")
    inner class SignIn {

        @Test
        fun `처음 로그인하면 가입하고 기기를 기록한다`() {
            login(PHONE)
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.isNewUser").value(true))
                .andExpect(jsonPath("$.user.providerId").value(uid))
                .andExpect(jsonPath("$.deviceId").isNumber)
                .andExpect(jsonPath("$.accessToken").isString)
        }

        @Test
        fun `같은 기기로 다시 로그인하면 기기가 늘지 않고 이름과 버전이 새것이 된다`() {
            val first = signIn(PHONE)
            val second = signIn(PHONE.copy(name = "iPhone 17", appVersion = "1.9.0"))

            assertThat(second.deviceId).isEqualTo(first.deviceId)
            devices(second)
                .andExpect(jsonPath("$", hasSize<Any>(1)))
                .andExpect(jsonPath("$[0].name").value("iPhone 17"))
                .andExpect(jsonPath("$[0].appVersion").value("1.9.0"))
                .andExpect(jsonPath("$[0].platform").value("IPHONE"))
                .andExpect(jsonPath("$[0].current").value(true))
        }

        @Test
        fun `로그인한 시각은 사람이 새로 로그인할 때만 바뀐다`() {
            val phone = signIn(PHONE)
            val first = signedInAt(phone)

            signIn(PHONE)
            assertThat(signedInAt(phone)).isEqualTo(first)

            signIn(PHONE, authTime = signedInAt + 60)
            assertThat(signedInAt(phone)).isEqualTo(first.plusMinutes(1))
        }

        @Test
        fun `화면 없이 한 로그인은 마지막으로 연 시각을 바꾸지 않는다`() {
            val phone = signIn(PHONE)
            val openedAt = openedAt(phone)

            signIn(PHONE, opened = false)
            assertThat(openedAt(phone)).isEqualTo(openedAt)

            signIn(PHONE, opened = true)
            assertThat(openedAt(phone)).isGreaterThan(openedAt)
        }

        @Test
        fun `ID 토큰이 만료됐으면 로그인이 끝났다고 401 로 답한다`() {
            every { firebaseTokenVerifier.verifyIdToken(any()) } throws InvalidIdTokenException("만료")

            postLogin(PHONE)
                .andExpect(status().isUnauthorized)
                .andExpect(jsonPath("$.code").value("LOGIN_EXPIRED"))
        }

        @Test
        fun `공개 키를 받지 못한 것 같은 서버 사정은 로그인이 끝난 것이 아니라서 5xx 다`() {
            every { firebaseTokenVerifier.verifyIdToken(any()) } throws RuntimeException("공개 키 없음")

            postLogin(PHONE).andExpect(status().isInternalServerError)
        }

        @Test
        fun `기기 값이 짧거나 기기 종류를 모르면 400`() {
            login(PHONE.copy(key = "short")).andExpect(status().isBadRequest)
            login(PHONE.copy(platform = "FRIDGE")).andExpect(status().isBadRequest)
        }

        @Test
        fun `기기가 너무 많아지면 가장 오래 열지 않은 기기부터 로그아웃한다`() {
            val oldest = signIn(PHONE)
            val latest = (1..LoginDeviceService.MAX_SIGNED_IN_DEVICES).map { signIn(PHONE.copy(key = "device-key-number-$it")) }.last()

            devices(latest).andExpect(jsonPath("$", hasSize<Any>(LoginDeviceService.MAX_SIGNED_IN_DEVICES)))
            me(oldest).andExpect(status().isUnauthorized)
            me(latest).andExpect(status().isOk)
        }
    }

    @Nested
    @DisplayName("기기 목록")
    inner class Devices {

        @Test
        fun `지금 기기가 맨 앞이고 나머지는 최근에 연 순서다`() {
            val phone = signIn(PHONE)
            signIn(TABLET)
            signIn(WEB)

            devices(phone).andExpect(jsonPath("$[*].name", contains(PHONE.name, WEB.name, TABLET.name)))
                .andExpect(jsonPath("$[*].current", contains(true, false, false)))
        }

        @Test
        fun `다른 사람의 기기는 보이지 않는다`() {
            signIn(PHONE)
            uid = newUid()
            val other = signIn(PHONE)

            devices(other).andExpect(jsonPath("$", hasSize<Any>(1)))
                .andExpect(jsonPath("$[0].id").value(other.deviceId))
        }

        @Test
        fun `기기 정보를 보내지 않는 앱의 로그인은 나오지 않는다`() {
            val token = accessToken(postV1Login().andExpect(status().isOk))

            mockMvc.perform(get("/api/v1/devices").header("Authorization", "Bearer $token"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$", hasSize<Any>(0)))
        }

        @Test
        fun `비로그인이면 401`() {
            mockMvc.perform(get("/api/v1/devices"))
                .andExpect(status().isUnauthorized)
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
        }
    }

    @Nested
    @DisplayName("기기 로그아웃")
    inner class SignOut {

        @Test
        fun `다른 기기에서 로그아웃시키면 그 기기의 토큰은 바로 쓸 수 없고 목록에서도 빠진다`() {
            val phone = signIn(PHONE)
            val tablet = signIn(TABLET)

            signOut(phone, tablet.deviceId).andExpect(status().isNoContent)

            me(tablet).andExpect(status().isUnauthorized).andExpect(jsonPath("$.code").value("DEVICE_SIGNED_OUT"))
            me(phone).andExpect(status().isOk)
            devices(phone).andExpect(jsonPath("$[*].id", contains(phone.deviceId.toInt())))
        }

        @Test
        fun `로그아웃시킨 기기는 저장해 둔 소셜 로그인으로 다시 들어오지 못한다`() {
            val phone = signIn(PHONE)
            val tablet = signIn(TABLET, authTime = signedInAt + 10)
            signOut(phone, tablet.deviceId).andExpect(status().isNoContent)

            login(TABLET, authTime = signedInAt + 10).andExpect(status().isUnauthorized).andExpect(jsonPath("$.code").value("DEVICE_SIGNED_OUT"))
            // 기기 값을 바꾸거나 기기 정보 없이 와도 같은 소셜 로그인이면 마찬가지다
            login(TABLET.copy(key = "another-device-key"), authTime = signedInAt + 10).andExpect(status().isUnauthorized)
            postV1Login(authTime = signedInAt + 10).andExpect(status().isUnauthorized)
            // 다른 기기의 소셜 로그인은 그대로다
            login(PHONE).andExpect(status().isOk)
        }

        @Test
        fun `사람이 새로 로그인하면 같은 기기로 돌아오고, 로그아웃 전의 토큰은 그대로 쓸 수 없다`() {
            val phone = signIn(PHONE)
            val before = signIn(TABLET)
            signOut(phone, before.deviceId).andExpect(status().isNoContent)

            val after = signIn(TABLET, authTime = Instant.now().epochSecond + 5)

            assertThat(after.deviceId).isEqualTo(before.deviceId)
            me(after).andExpect(status().isOk)
            me(before).andExpect(status().isUnauthorized)
        }

        @Test
        fun `로그아웃시킨 기기로는 푸시가 가지 않고, 그 기기에만 조용히 알린다`() {
            val phone = signIn(PHONE)
            val tablet = signIn(TABLET)
            registerPushToken(phone, "phone-token")
            registerPushToken(tablet, "tablet-token")

            signOut(phone, tablet.deviceId).andExpect(status().isNoContent)

            assertThat(pushTokens()).containsExactly("phone-token")
            verify(timeout = 3_000, exactly = 1) { fcmService.sendSilently(listOf("tablet-token"), SilentPushType.DEVICE_SIGNED_OUT) }
        }

        @Test
        fun `지금 기기에서 로그아웃하면 토큰과 푸시 토큰을 함께 거둔다`() {
            val phone = signIn(PHONE)
            registerPushToken(phone, "phone-token")

            mockMvc.perform(delete("/api/v1/devices/current").header("Authorization", phone.bearer)).andExpect(status().isNoContent)

            me(phone).andExpect(status().isUnauthorized)
            assertThat(pushTokens()).isEmpty()
            verify(exactly = 0) { fcmService.sendSilently(any(), any()) }
        }

        @Test
        fun `기기 정보 없이 로그인했으면 지금 기기를 로그아웃할 수 없다`() {
            val token = accessToken(postV1Login())

            mockMvc.perform(delete("/api/v1/devices/current").header("Authorization", "Bearer $token")).andExpect(status().isConflict)
        }

        @Test
        fun `이미 로그아웃한 기기여도 204, 남의 기기나 없는 기기면 404`() {
            val phone = signIn(PHONE)
            val tablet = signIn(TABLET)
            repeat(2) { signOut(phone, tablet.deviceId).andExpect(status().isNoContent) }
            signOut(phone, 999_999_999).andExpect(status().isNotFound)

            uid = newUid()
            val other = signIn(PHONE)
            signOut(other, phone.deviceId).andExpect(status().isNotFound)
            me(phone).andExpect(status().isOk)
        }
    }

    @Nested
    @DisplayName("기기에서 연 일지")
    inner class OpenDiary {

        @Test
        fun `켜지 않았으면 모두 잠겨 있고, 켜면 연 기기만 열려 있다고 나온다`() {
            val phone = signIn(PHONE)
            val tablet = signIn(TABLET)
            devices(phone).andExpect(jsonPath("$[*].diaryOpen", contains(false, false)))

            diaryOf(phone).turnOn().andExpect(status().isCreated)

            devices(phone).andExpect(jsonPath("$[*].diaryOpen", contains(true, false)))
            devices(tablet).andExpect(jsonPath("$[*].diaryOpen", contains(false, true)))
        }

        @Test
        fun `다른 기기의 일지를 잠그면 그 기기에만 한 번 조용히 알린다`() {
            val phone = signIn(PHONE)
            val tablet = signIn(TABLET)
            registerPushToken(phone, "phone-token")
            registerPushToken(tablet, "tablet-token")
            diaryOf(phone).turnOn().andExpect(status().isCreated)
            diaryOf(tablet).open().andExpect(status().isNoContent)

            repeat(2) { diaryOf(phone).lock(tablet.deviceId).andExpect(status().isNoContent) }

            verify(timeout = 3_000, exactly = 1) { fcmService.sendSilently(listOf("tablet-token"), SilentPushType.DIARY_LOCKED) }
            devices(phone).andExpect(jsonPath("$[*].diaryOpen", contains(true, false)))
        }

        @Test
        fun `지금 기기의 일지를 잠그면 푸시를 보내지 않는다`() {
            val phone = signIn(PHONE)
            registerPushToken(phone, "phone-token")
            diaryOf(phone).turnOn().andExpect(status().isCreated)

            diaryOf(phone).lock(phone.deviceId).andExpect(status().isNoContent)

            devices(phone).andExpect(jsonPath("$[*].diaryOpen", contains(false)))
            verify(exactly = 0) { fcmService.sendSilently(any(), any()) }
        }

        @Test
        fun `로그아웃시킨 기기는 다시 로그인해도 비밀번호를 넣기 전까지 잠겨 있다`() {
            val phone = signIn(PHONE)
            val before = signIn(TABLET)
            diaryOf(phone).turnOn().andExpect(status().isCreated)
            diaryOf(before).open().andExpect(status().isNoContent)
            signOut(phone, before.deviceId).andExpect(status().isNoContent)

            val after = signIn(TABLET, authTime = Instant.now().epochSecond + 5)

            assertThat(after.deviceId).isEqualTo(before.deviceId)
            devices(after).andExpect(jsonPath("$[*].diaryOpen", contains(false, true)))
            diaryOf(after).requestSync().andExpect(status().isConflict).andExpect(jsonPath("$.code").value("DIARY_LOCKED"))
            diaryOf(after).open().andExpect(status().isNoContent)
            diaryOf(after).requestSync().andExpect(status().isOk)
        }

        private fun diaryOf(session: Session) = DiaryApi(mockMvc, objectMapper, session.bearer, vaultId = "diary-vault-id-0001")
    }

    @Nested
    @DisplayName("푸시 토큰")
    inner class PushTokens {

        @Test
        fun `한 기기의 푸시 토큰은 마지막에 등록한 하나다`() {
            val phone = signIn(PHONE)
            val tablet = signIn(TABLET)
            registerPushToken(phone, "old-phone-token")
            registerPushToken(tablet, "tablet-token")

            registerPushToken(phone, "new-phone-token")

            assertThat(pushTokens()).containsExactlyInAnyOrder("tablet-token", "new-phone-token")
        }

        @Test
        fun `기기 정보 없이 등록했던 토큰을 새 앱이 다시 등록하면 그 기기에 이어진다`() {
            val v1Token = accessToken(postV1Login())
            registerPushToken("Bearer $v1Token", "phone-token")
            val phone = signIn(PHONE)
            val tablet = signIn(TABLET)
            registerPushToken(phone, "phone-token")

            signOut(tablet, phone.deviceId).andExpect(status().isNoContent)

            assertThat(pushTokens()).isEmpty()
        }
    }

    private data class Device(val key: String, val name: String, val platform: String, val appVersion: String? = "1.8.0")

    private data class Session(val accessToken: String, val deviceId: Long) {
        val bearer get() = "Bearer $accessToken"
    }

    private fun signIn(device: Device, authTime: Long = signedInAt, opened: Boolean = true): Session {
        val body = objectMapper.readTree(login(device, authTime, opened).andExpect(status().isOk).andReturn().response.contentAsString)
        return Session(body["accessToken"].asText(), body["deviceId"].asLong())
    }

    private fun login(device: Device, authTime: Long = signedInAt, opened: Boolean = true): ResultActions {
        stubIdToken(authTime)
        return postLogin(device, opened)
    }

    private fun postLogin(device: Device, opened: Boolean = true): ResultActions = mockMvc.perform(
        post("/api/v2/auth/social").contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(mapOf("idToken" to "id-token", "device" to device, "opened" to opened)))
    )

    private fun postV1Login(authTime: Long = signedInAt): ResultActions {
        stubIdToken(authTime)
        return mockMvc.perform(
            post("/api/v1/auth/social").contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString("id-token"))
        )
    }

    private fun stubIdToken(authTime: Long) {
        every { firebaseTokenVerifier.verifyIdToken(any()) } returns FirebaseTokenClaims(
            uid = uid,
            name = uid,
            claims = mapOf("firebase" to mapOf("sign_in_provider" to "google.com"), "auth_time" to authTime),
        )
    }

    private fun accessToken(result: ResultActions): String =
        objectMapper.readTree(result.andReturn().response.contentAsString)["accessToken"].asText()

    private fun devices(session: Session): ResultActions =
        mockMvc.perform(get("/api/v1/devices").header("Authorization", session.bearer)).andExpect(status().isOk)

    private fun openedAt(session: Session): String =
        objectMapper.readTree(devices(session).andReturn().response.contentAsString)[0]["openedAt"].asText()

    private fun signedInAt(session: Session): LocalDateTime =
        LocalDateTime.parse(objectMapper.readTree(devices(session).andReturn().response.contentAsString)[0]["signedInAt"].asText())

    private fun signOut(session: Session, deviceId: Long): ResultActions =
        mockMvc.perform(delete("/api/v1/devices/$deviceId").header("Authorization", session.bearer))

    private fun me(session: Session): ResultActions = mockMvc.perform(get("/api/v1/users/me").header("Authorization", session.bearer))

    private fun registerPushToken(session: Session, token: String) = registerPushToken(session.bearer, token)

    private fun registerPushToken(bearer: String, token: String) {
        mockMvc.perform(patch("/api/v1/users/device/$token").header("Authorization", bearer)).andExpect(status().isOk)
    }

    private fun pushTokens(): List<String> = userDeviceTokenRepository.findTokensByUserId(userRepository.findByProviderId(uid)!!.id!!)

    private fun newUid(): String = "device-test-${UUID.randomUUID()}".also(uids::add)

    companion object {
        private val PHONE = Device(key = "phone-key-0123456789", name = "iPhone 16", platform = "IPHONE")
        private val TABLET = Device(key = "tablet-key-0123456789", name = "Galaxy Tab", platform = "ANDROID_TABLET")
        private val WEB = Device(key = "web-key-0123456789", name = "Chrome", platform = "WEB", appVersion = null)
    }
}
