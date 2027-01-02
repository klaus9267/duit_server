package duit.server.domain.user.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.bookmark.service.BookmarkedEventIdsCache
import duit.server.domain.common.dto.pagination.PageInfo
import duit.server.domain.common.dto.pagination.PageResponse
import duit.server.domain.common.extensions.ellipsize
import duit.server.domain.common.extensions.executeRetryingDeadlock
import duit.server.domain.common.extensions.findByIdOrThrow
import duit.server.domain.common.extensions.tidied
import duit.server.domain.device.service.LoginDeviceService
import duit.server.domain.job.repository.CompanyBookmarkRepository
import duit.server.domain.job.repository.JobBookmarkRepository
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.user.dto.UpdateNicknameRequest
import duit.server.domain.user.dto.UpdateUserSettingsRequest
import duit.server.domain.user.dto.UserPaginationParam
import duit.server.domain.user.dto.UserResponse
import duit.server.domain.user.entity.ProviderType
import duit.server.domain.user.entity.User
import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.domain.user.repository.UserRepository
import duit.server.infrastructure.external.firebase.FirebaseUtil
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import kotlin.random.Random

@Service
@Transactional(readOnly = true)
class UserService(
    private val userRepository: UserRepository,
    private val userDeviceTokenRepository: UserDeviceTokenRepository,
    private val loginDeviceService: LoginDeviceService,
    private val subscriptionRepository: SubscriptionRepository,
    private val jobBookmarkRepository: JobBookmarkRepository,
    private val companyBookmarkRepository: CompanyBookmarkRepository,
    private val bookmarkedEventIdsCache: BookmarkedEventIdsCache,
    private val firebaseUtil: FirebaseUtil,
    private val securityUtil: SecurityUtil,
    private val transactionTemplate: TransactionTemplate,
) {

    /** [name] 은 소셜 계정의 이름이다. 가입하는 사람이 길이 제한 없이 정할 수 있고 친구와 병동 사람에게 보이므로, 직접 정하는 닉네임만큼만 받는다 */
    @Transactional
    fun createUser(providerType: ProviderType, uid: String, name: String?): User {
        val newUser = User(
            nickname = generateNickname(name?.tidied()?.ellipsize(User.MAX_NICKNAME_LENGTH)?.ifEmpty { null } ?: anonymousName()),
            providerType = providerType,
            providerId = uid
        )
        return userRepository.save(newUser)
    }

    // 소셜 계정에서 이름을 받지 못한 가입자. 번호를 차례로 붙이면 가입할 때마다 앞 번호를 모두 조회하므로 임의로 고른다
    private fun anonymousName(): String = "사용자${Random.nextInt(100_000, 1_000_000)}"

    private fun generateNickname(baseName: String): String {
        var nickname = baseName
        var counter = 1

        while (userRepository.existsByNickname(nickname)) {
            nickname = "${baseName}${counter}"
            counter++
        }

        return nickname
    }

    /**
     * 사용자 목록 조회 (관리자용)
     */
    fun getAllUsers(param: UserPaginationParam): PageResponse<UserResponse> {
        val pageable = param.toPageable()
        val page = userRepository.findAll(pageable)

        return PageResponse(
            content = page.map { UserResponse.from(it) }.toList(),
            pageInfo = PageInfo.from(page)
        )
    }

    /**
     * 현재 사용자 조회
     */
    fun getCurrentUser(): UserResponse {
        val currentUserId = securityUtil.getCurrentUserId()
        val user = findUserById(currentUserId)
        return UserResponse.from(user)
    }

    /**
     * 특정 사용자 조회 (관리자용 - 필요시 권한 체크 추가)
     */
    fun getUser(userId: Long): UserResponse {
        val user = findUserById(userId)
        return UserResponse.from(user)
    }

    /**
     * 현재 사용자 닉네임 수정
     */
    @Transactional
    fun updateCurrentUserNickname(request: UpdateNicknameRequest): UserResponse {
        val currentUserId = securityUtil.getCurrentUserId()
        val user = findUserById(currentUserId)

        // 몰래 고쳐 저장하면 앱이 보낸 닉네임과 달라 실패로 본다. 그래서 고치지 않고 거절한다
        val nickname = request.nickname.tidied()
        require(nickname == request.nickname.trim()) { "닉네임에 보이지 않는 글자나 이어진 공백은 쓸 수 없습니다" }
        require(nickname.length >= 2) { "닉네임은 2-20자 사이여야 합니다" }

        if (user.nickname != nickname && userRepository.existsByNickname(nickname)) {
            throw IllegalArgumentException("이미 사용 중인 닉네임입니다: $nickname")
        }

        user.updateNickname(nickname)
        return UserResponse.from(user)
    }

    /**
     * 다른 계정에 등록된 토큰이면 현재 계정으로 옮긴다.
     * 같은 기기에서 계정을 바꿨는데 거부하면, 새 계정은 푸시를 못 받고 이전 계정의 알림이 이 기기로 계속 간다.
     */
    @Transactional
    fun registerDeviceToken(token: String) {
        val user = findUserById(securityUtil.getCurrentUserId())
        val device = loginDeviceService.lockCurrentDeviceOrNull()
        val registered = userDeviceTokenRepository.findByToken(token)

        when {
            registered == null -> user.registerDeviceToken(token, device)
            registered.user.id == user.id -> registered.markRegistered(device)
            else -> user.takeOverDeviceToken(registered, device)
        }
    }

    @Transactional
    fun deleteDeviceToken(token: String) {
        findUserById(securityUtil.getCurrentUserId()).unregisterDeviceToken(token)
    }

    /**
     * 현재 사용자 설정 통합 수정 (알림 + 캘린더)
     */
    @Transactional
    fun updateUserSettings(request: UpdateUserSettingsRequest): UserResponse {
        val currentUserId = securityUtil.getCurrentUserId()
        val user = findUserById(currentUserId)
        user.updateSettings(
            newAlarmSettings = request.alarmSettings.toAlarmSettings(),
            autoAddBookmarkToCalendar = request.autoAddBookmarkToCalendar
        )
        return UserResponse.from(user)
    }

    /**
     * 회원 탈퇴. 회원이 가진 행은 User cascade 나 외래키(ON DELETE CASCADE)로 함께 지워지는데,
     * 구독·채용공고 북마크·회사 북마크는 둘 다 아니어서 먼저 지운다. 남아 있으면 외래키 위반으로 탈퇴가 막힌다.
     * 응답을 받지 못한 앱이 다시 부를 수 있으므로 이미 탈퇴한 회원이면 그대로 끝낸다.
     * 친구나 병동 사람들이 이 회원과 엮인 것을 바꾸는 중이었으면 서로를 기다리다 되돌려질 수 있어, 그때는 한 번 더 한다.
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun withdraw() {
        val userId = securityUtil.getCurrentUserId()
        transactionTemplate.executeRetryingDeadlock { delete(userId) }
    }

    private fun delete(userId: Long) {
        val user = userRepository.findForUpdateById(userId) ?: return

        subscriptionRepository.deleteAllByUserId(userId)
        jobBookmarkRepository.deleteAllByUserId(userId)
        companyBookmarkRepository.deleteAllByUserId(userId)
        userRepository.delete(user)

        bookmarkedEventIdsCache.evictAfterCommit(userId)
        user.providerId?.let(firebaseUtil::deleteUserAfterCommit)
    }

    /**
     * 닉네임 사용 가능 여부 확인
     */
    fun checkNicknameAvailable(nickname: String) {
        if (userRepository.existsByNickname(nickname)) {
            throw IllegalArgumentException("이미 사용 중인 닉네임입니다: $nickname")
        }
    }

    fun findUserById(userId: Long): User {
        return userRepository.findByIdOrThrow(userId)
    }
}
