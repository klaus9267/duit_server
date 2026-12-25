package duit.server.domain.user.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.bookmark.service.BookmarkedEventIdsCache
import duit.server.domain.job.repository.CompanyBookmarkRepository
import duit.server.domain.job.repository.JobBookmarkRepository
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.user.dto.UpdateNicknameRequest
import duit.server.domain.user.dto.UpdateUserSettingsRequest
import duit.server.domain.user.entity.ProviderType
import duit.server.domain.user.entity.User
import duit.server.domain.user.entity.UserDeviceToken
import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.domain.user.repository.UserRepository
import duit.server.infrastructure.external.firebase.FirebaseUtil
import io.mockk.*
import jakarta.persistence.EntityNotFoundException
import org.junit.jupiter.api.*
import org.junit.jupiter.api.Assertions.*
import java.time.LocalDateTime
import java.util.*

@DisplayName("UserService 단위 테스트")
class UserServiceUnitTest {

    private lateinit var userRepository: UserRepository
    private lateinit var userDeviceTokenRepository: UserDeviceTokenRepository
    private lateinit var subscriptionRepository: SubscriptionRepository
    private lateinit var jobBookmarkRepository: JobBookmarkRepository
    private lateinit var companyBookmarkRepository: CompanyBookmarkRepository
    private lateinit var bookmarkedEventIdsCache: BookmarkedEventIdsCache
    private lateinit var firebaseUtil: FirebaseUtil
    private lateinit var securityUtil: SecurityUtil
    private lateinit var userService: UserService

    @BeforeEach
    fun setUp() {
        userRepository = mockk()
        userDeviceTokenRepository = mockk()
        subscriptionRepository = mockk(relaxed = true)
        jobBookmarkRepository = mockk(relaxed = true)
        companyBookmarkRepository = mockk(relaxed = true)
        bookmarkedEventIdsCache = mockk(relaxed = true)
        firebaseUtil = mockk(relaxed = true)
        securityUtil = mockk()
        userService = UserService(
            userRepository, userDeviceTokenRepository, subscriptionRepository, jobBookmarkRepository,
            companyBookmarkRepository, bookmarkedEventIdsCache, firebaseUtil, securityUtil,
        )
    }

    private fun createUser(
        id: Long = 1L,
        nickname: String = "테스트유저",
        email: String? = "test@example.com",
        providerId: String = "provider-1",
        autoAddBookmarkToCalendar: Boolean = false,
    ) = User(
        id = id,
        nickname = nickname,
        email = email,
        providerType = ProviderType.GOOGLE,
        providerId = providerId,
        autoAddBookmarkToCalendar = autoAddBookmarkToCalendar,
    )

    @Nested
    @DisplayName("createUser - 닉네임 생성 로직")
    inner class CreateUserTests {

        @Test
        @DisplayName("기본 닉네임이 고유하면 그대로 사용한다")
        fun usesBaseNameWhenUnique() {
            every { userRepository.existsByNickname("홍길동") } returns false
            every { userRepository.save(any<User>()) } answers { firstArg() }
            val result = userService.createUser(ProviderType.GOOGLE, "uid-123", "hong@example.com", "홍길동")
            assertEquals("홍길동", result.nickname)
        }

        @Test
        @DisplayName("기본 닉네임이 중복이면 카운터를 붙여 생성한다")
        fun appendsCounterWhenDuplicate() {
            every { userRepository.existsByNickname("홍길동") } returns true
            every { userRepository.existsByNickname("홍길동1") } returns false
            every { userRepository.save(any<User>()) } answers { firstArg() }
            val result = userService.createUser(ProviderType.GOOGLE, "uid-123", "hong@example.com", "홍길동")
            assertEquals("홍길동1", result.nickname)
        }

        @Test
        @DisplayName("여러 번 중복이면 카운터를 증가시킨다")
        fun incrementsCounterMultipleTimes() {
            every { userRepository.existsByNickname("유저") } returns true
            every { userRepository.existsByNickname("유저1") } returns true
            every { userRepository.existsByNickname("유저2") } returns true
            every { userRepository.existsByNickname("유저3") } returns false
            every { userRepository.save(any<User>()) } answers { firstArg() }
            val result = userService.createUser(ProviderType.GOOGLE, "uid-456", "user@example.com", "유저")
            assertEquals("유저3", result.nickname)
        }

        @Test
        @DisplayName("name이 null이면 email 앞부분을 사용한다")
        fun usesEmailPrefixWhenNameNull() {
            every { userRepository.existsByNickname("myemail") } returns false
            every { userRepository.save(any<User>()) } answers { firstArg() }
            val result = userService.createUser(ProviderType.GOOGLE, "uid-789", "myemail@example.com", null)
            assertEquals("myemail", result.nickname)
        }

        @Test
        @DisplayName("name과 email 모두 null이면 '사용자'를 사용한다")
        fun usesDefaultWhenBothNull() {
            every { userRepository.existsByNickname("사용자") } returns false
            every { userRepository.save(any<User>()) } answers { firstArg() }
            val result = userService.createUser(ProviderType.GOOGLE, "uid-000", null, null)
            assertEquals("사용자", result.nickname)
            assertEquals("", result.email)
        }
    }

    @Nested
    @DisplayName("checkNicknameAvailable")
    inner class CheckNicknameAvailableTests {

        @Test
        @DisplayName("사용 가능한 닉네임이면 예외가 발생하지 않는다")
        fun availableNickname() {
            every { userRepository.existsByNickname("새닉네임") } returns false

            assertDoesNotThrow { userService.checkNicknameAvailable("새닉네임") }
        }

        @Test
        @DisplayName("이미 존재하는 닉네임이면 IllegalArgumentException이 발생한다")
        fun duplicateNickname() {
            every { userRepository.existsByNickname("중복닉네임") } returns true

            val exception = assertThrows<IllegalArgumentException> {
                userService.checkNicknameAvailable("중복닉네임")
            }
            assertTrue(exception.message!!.contains("중복닉네임"))
        }
    }

    @Nested
    @DisplayName("updateCurrentUserNickname")
    inner class UpdateNicknameTests {

        @Test
        @DisplayName("현재 닉네임과 같은 닉네임으로 수정하면 중복 체크 없이 성공한다")
        fun sameNicknameSkipsDuplicateCheck() {
            val user = createUser(nickname = "기존닉네임")
            every { securityUtil.getCurrentUserId() } returns 1L
            every { userRepository.findById(1L) } returns Optional.of(user)

            val result = userService.updateCurrentUserNickname(UpdateNicknameRequest("기존닉네임"))

            assertEquals("기존닉네임", result.nickname)
            verify(exactly = 0) { userRepository.existsByNickname(any()) }
        }

        @Test
        @DisplayName("다른 닉네임으로 수정 시 사용 가능하면 성공한다")
        fun differentNicknameAvailable() {
            val user = createUser(nickname = "기존닉네임")
            every { securityUtil.getCurrentUserId() } returns 1L
            every { userRepository.findById(1L) } returns Optional.of(user)
            every { userRepository.existsByNickname("새닉네임") } returns false

            val result = userService.updateCurrentUserNickname(UpdateNicknameRequest("새닉네임"))

            assertEquals("새닉네임", result.nickname)
        }

        @Test
        @DisplayName("다른 닉네임으로 수정 시 이미 사용 중이면 IllegalArgumentException이 발생한다")
        fun differentNicknameTaken() {
            val user = createUser(nickname = "기존닉네임")
            every { securityUtil.getCurrentUserId() } returns 1L
            every { userRepository.findById(1L) } returns Optional.of(user)
            every { userRepository.existsByNickname("사용중닉네임") } returns true

            assertThrows<IllegalArgumentException> {
                userService.updateCurrentUserNickname(UpdateNicknameRequest("사용중닉네임"))
            }
        }
    }

    @Nested
    @DisplayName("getCurrentUser")
    inner class GetCurrentUserTests {

        @Test
        @DisplayName("현재 사용자 정보를 반환한다")
        fun returnsCurrentUser() {
            val user = createUser()
            every { securityUtil.getCurrentUserId() } returns 1L
            every { userRepository.findById(1L) } returns Optional.of(user)

            val result = userService.getCurrentUser()

            assertEquals(1L, result.id)
            assertEquals("테스트유저", result.nickname)
        }

        @Test
        @DisplayName("사용자가 존재하지 않으면 EntityNotFoundException이 발생한다")
        fun throwsWhenNotFound() {
            every { securityUtil.getCurrentUserId() } returns 999L
            every { userRepository.findById(999L) } returns Optional.empty()

            assertThrows<EntityNotFoundException> {
                userService.getCurrentUser()
            }
        }
    }

    @Nested
    @DisplayName("registerDeviceToken")
    inner class RegisterDeviceTokenTests {

        @BeforeEach
        fun setUpCurrentUser() {
            every { securityUtil.getCurrentUserId() } returns 1L
        }

        @Test
        @DisplayName("새 디바이스 토큰을 등록한다")
        fun registerNewToken() {
            val user = createUser()
            every { userRepository.findById(1L) } returns Optional.of(user)
            every { userDeviceTokenRepository.findByToken("new-fcm-token") } returns null

            userService.registerDeviceToken("new-fcm-token")

            assertEquals(listOf("new-fcm-token"), user.deviceTokens.map { it.token })
        }

        @Test
        @DisplayName("이미 등록한 토큰이면 새로 저장하지 않고 등록 시각만 갱신한다")
        fun refreshRegisteredAtOfOwnToken() {
            val user = createUser()
            val registeredAt = LocalDateTime.now().minusDays(3)
            val existing = UserDeviceToken(id = 1L, user = user, token = "existing-token", updatedAt = registeredAt)
            user.deviceTokens.add(existing)
            every { userRepository.findById(1L) } returns Optional.of(user)
            every { userDeviceTokenRepository.findByToken("existing-token") } returns existing

            userService.registerDeviceToken("existing-token")

            assertEquals(1, user.deviceTokens.size)
            assertTrue(existing.updatedAt.isAfter(registeredAt))
        }

        @Test
        @DisplayName("다른 사용자가 등록한 토큰이면 현재 사용자로 옮긴다")
        fun takeOverTokenOfAnotherUser() {
            val user = createUser()
            val otherUser = createUser(id = 2L, providerId = "provider-2")
            val shared = UserDeviceToken(id = 10L, user = otherUser, token = "shared-token")
            otherUser.deviceTokens.add(shared)
            every { userRepository.findById(1L) } returns Optional.of(user)
            every { userDeviceTokenRepository.findByToken("shared-token") } returns shared

            userService.registerDeviceToken("shared-token")

            assertSame(user, shared.user)
            assertEquals(listOf("shared-token"), user.deviceTokens.map { it.token })
        }

        @Test
        @DisplayName("사용자당 토큰 수를 넘으면 가장 오래전에 등록된 토큰부터 지운다")
        fun dropOldestTokenOverLimit() {
            val user = createUser()
            val now = LocalDateTime.now()
            repeat(User.MAX_DEVICE_TOKENS) { index ->
                user.deviceTokens.add(
                    UserDeviceToken(user = user, token = "token-$index", updatedAt = now.minusDays(index + 1L))
                )
            }
            every { userRepository.findById(1L) } returns Optional.of(user)
            every { userDeviceTokenRepository.findByToken("new-token") } returns null

            userService.registerDeviceToken("new-token")

            val tokens = user.deviceTokens.map { it.token }
            assertEquals(User.MAX_DEVICE_TOKENS, tokens.size)
            assertTrue("new-token" in tokens)
            assertFalse("token-${User.MAX_DEVICE_TOKENS - 1}" in tokens)
        }
    }

    @Nested
    @DisplayName("deleteDeviceToken")
    inner class DeleteDeviceTokenTests {

        @Test
        @DisplayName("현재 사용자에게 연결된 디바이스 토큰만 삭제한다")
        fun deleteCurrentUserToken() {
            val user = createUser().apply {
                registerDeviceToken("keep-token")
                registerDeviceToken("delete-me")
            }
            every { securityUtil.getCurrentUserId() } returns 1L
            every { userRepository.findById(1L) } returns Optional.of(user)

            userService.deleteDeviceToken("delete-me")

            assertEquals(listOf("keep-token"), user.deviceTokens.map { it.token })
        }
    }

    @Nested
    @DisplayName("updateUserSettings")
    inner class UpdateSettingsTests {

        @Test
        @DisplayName("알림 설정을 정상적으로 업데이트한다")
        fun updatesSettings() {
            val user = createUser()
            every { securityUtil.getCurrentUserId() } returns 1L
            every { userRepository.findById(1L) } returns Optional.of(user)

            val request = UpdateUserSettingsRequest(
                autoAddBookmarkToCalendar = true,
                alarmSettings = UpdateUserSettingsRequest.AlarmSettingsDto(
                    push = false, bookmark = true, calendar = false, marketing = false
                )
            )

            val result = userService.updateUserSettings(request)

            assertTrue(result.autoAddBookmarkToCalendar)
            assertEquals(false, result.alarmSettings.push)
            assertEquals(true, result.alarmSettings.bookmark)
        }
    }

    @Nested
    @DisplayName("withdraw")
    inner class WithdrawTests {

        @Test
        @DisplayName("회원의 구독·채용공고 북마크·회사 북마크를 먼저 지운 뒤 회원과 Firebase 계정을 지운다")
        fun deletesCurrentUser() {
            val user = createUser(providerId = "firebase-uid")
            every { securityUtil.getCurrentUserId() } returns 1L
            every { userRepository.findForUpdateById(1L) } returns user
            every { userRepository.delete(user) } just runs

            userService.withdraw()

            verifyOrder {
                subscriptionRepository.deleteAllByUserId(1L)
                jobBookmarkRepository.deleteAllByUserId(1L)
                companyBookmarkRepository.deleteAllByUserId(1L)
                userRepository.delete(user)
            }
            verify(exactly = 1) { bookmarkedEventIdsCache.evictAfterCommit(1L) }
            verify(exactly = 1) { firebaseUtil.deleteUserAfterCommit("firebase-uid") }
        }

        @Test
        @DisplayName("이미 탈퇴한 회원이면 아무것도 하지 않고 끝낸다")
        fun ignoresAlreadyWithdrawnUser() {
            every { securityUtil.getCurrentUserId() } returns 1L
            every { userRepository.findForUpdateById(1L) } returns null

            assertDoesNotThrow { userService.withdraw() }

            verify(exactly = 0) { userRepository.delete(any()) }
            verify(exactly = 0) { firebaseUtil.deleteUserAfterCommit(any()) }
        }
    }
}
