package duit.server.domain.volunteer.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.dto.pagination.CursorPageInfo
import duit.server.domain.common.dto.pagination.CursorPageResponse
import duit.server.domain.user.service.UserService
import duit.server.domain.volunteer.dto.VolunteerBookmarkToggleResponse
import duit.server.domain.volunteer.dto.VolunteerSummaryResponse
import duit.server.domain.volunteer.entity.VolunteerBookmark
import duit.server.domain.volunteer.repository.VolunteerBookmarkRepository
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Base64

/**
 * 봉사 카드 북마크. DU-IT 행사 카드도 행사 북마크가 아니라 이 북마크를 쓴다 (봉사 피드의 북마크는 한 가지).
 * 북마크한 카드는 모집 시작·마감 때([duit.server.domain.deadline.service.DeadlineAlarmService])와 다시 열릴 때([VolunteerNotificationService]) 알린다.
 */
@Service
@Transactional(readOnly = true)
class VolunteerBookmarkService(
    private val bookmarkRepository: VolunteerBookmarkRepository,
    private val programRepository: VolunteerProgramRepository,
    private val userService: UserService,
    private val securityUtil: SecurityUtil,
) {
    @Transactional
    fun toggle(programId: Long): VolunteerBookmarkToggleResponse {
        val userId = securityUtil.getCurrentUserId()
        bookmarkRepository.findByUserIdAndProgramId(userId, programId)?.let {
            bookmarkRepository.delete(it)
            return VolunteerBookmarkToggleResponse(programId, isBookmarked = false)
        }
        val program = programRepository.findById(programId).orElse(null)?.takeUnless { it.hidden }
            ?: throw EntityNotFoundException("봉사를 찾을 수 없습니다: $programId")
        bookmarkRepository.save(VolunteerBookmark(user = userService.findUserById(userId), program = program))
        return VolunteerBookmarkToggleResponse(programId, isBookmarked = true)
    }

    /** 최근에 북마크한 순 */
    fun getBookmarks(cursor: String?, size: Int): CursorPageResponse<VolunteerSummaryResponse> {
        require(size in 1..MAX_SIZE) { "size 는 1~$MAX_SIZE 사이여야 합니다" }
        val userId = securityUtil.getCurrentUserId()
        val rows = bookmarkRepository.findPage(userId, cursor?.let(::decode), PageRequest.of(0, size + 1))
        val page = rows.take(size)
        val next = page.lastOrNull()?.takeIf { rows.size > size }?.id?.let(::encode)
        return CursorPageResponse(
            content = page.map { VolunteerSummaryResponse.from(it.program, isBookmarked = true) },
            pageInfo = CursorPageInfo(hasNext = next != null, nextCursor = next, pageSize = page.size),
        )
    }

    private fun encode(id: Long): String = Base64.getUrlEncoder().withoutPadding().encodeToString(id.toString().toByteArray())

    private fun decode(cursor: String): Long =
        runCatching { String(Base64.getUrlDecoder().decode(cursor)).toLong() }
            .getOrElse { throw IllegalArgumentException("유효하지 않은 커서입니다") }

    companion object {
        const val MAX_SIZE = 50
    }
}
