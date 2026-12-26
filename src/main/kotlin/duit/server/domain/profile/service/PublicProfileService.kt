package duit.server.domain.profile.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.tidied
import duit.server.domain.profile.dto.MyProfileRequest
import duit.server.domain.profile.dto.MyProfileResponse
import duit.server.domain.profile.entity.PublicProfile
import duit.server.domain.profile.repository.PublicProfileRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 친구와 병동 사람에게 보이는 이름 */
@Service
@Transactional(readOnly = true)
class PublicProfileService(
    private val publicProfileRepository: PublicProfileRepository,
    private val securityUtil: SecurityUtil,
) {

    fun getMyProfile(): MyProfileResponse {
        val userId = securityUtil.getCurrentUserId()
        return MyProfileResponse(
            name = nameOf(userId),
            chosen = publicProfileRepository.findByIdOrNull(userId)?.name != null,
        )
    }

    @Transactional
    fun updateMyName(request: MyProfileRequest): MyProfileResponse {
        val name = request.name.tidied()
        require(name.isNotEmpty() && name.length <= PublicProfile.NAME_LENGTH) { "이름은 1~${PublicProfile.NAME_LENGTH}자여야 합니다" }

        rename(securityUtil.getCurrentUserId(), name)
        return MyProfileResponse(name = name, chosen = true)
    }

    /** 신고를 확인하고 이름을 지운다. 다시 정할 때까지 [RESET_NAME] 으로 보인다 */
    @Transactional
    fun resetName(userId: Long) = rename(userId, RESET_NAME)

    /** 탈퇴한 회원은 빠진다 */
    fun namesOf(userIds: Collection<Long>): Map<Long, String> =
        if (userIds.isEmpty()) emptyMap()
        else publicProfileRepository.findNames(userIds).associate { it.userId to it.name }

    fun nameOf(userId: Long): String =
        namesOf(listOf(userId))[userId] ?: throw EntityNotFoundException("사용자를 찾을 수 없습니다: $userId")

    private fun rename(userId: Long, name: String) {
        publicProfileRepository.lockAll(listOf(userId))
        publicProfileRepository.updateName(userId, name)
    }

    companion object {
        const val RESET_NAME = "이름 없음"
    }
}
