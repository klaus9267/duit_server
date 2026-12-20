package duit.server.domain.assistant.service

import duit.server.domain.assistant.ui.EntityKind
import duit.server.domain.assistant.ui.EntityRef
import duit.server.domain.bookmark.repository.BookmarkRepository
import duit.server.domain.bookmark.service.BookmarkService
import duit.server.domain.job.repository.CompanyBookmarkRepository
import duit.server.domain.job.repository.JobBookmarkRepository
import duit.server.domain.job.service.CompanyBookmarkService
import duit.server.domain.job.service.JobBookmarkService
import duit.server.domain.volunteer.repository.VolunteerBookmarkRepository
import duit.server.domain.volunteer.service.VolunteerBookmarkService
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate

/**
 * 북마크를 "켜기/끄기" 로 다룬다 (화면 API 는 누를 때마다 뒤집는다). 지금 상태를 보고 바꿀 때만 서비스를 부른다.
 * [AssistantUserScope.run] 안에서 부른다: 서비스가 그 사용자의 북마크를 바꾼다.
 */
@Component
class AssistantBookmarks(
    private val bookmarkRepository: BookmarkRepository,
    private val jobBookmarkRepository: JobBookmarkRepository,
    private val companyBookmarkRepository: CompanyBookmarkRepository,
    private val volunteerBookmarkRepository: VolunteerBookmarkRepository,
    private val bookmarkService: BookmarkService,
    private val jobBookmarkService: JobBookmarkService,
    private val companyBookmarkService: CompanyBookmarkService,
    private val volunteerBookmarkService: VolunteerBookmarkService,
    private val transactionTemplate: TransactionTemplate,
) {
    fun isBookmarked(scope: AssistantUserScope, ref: EntityRef): Boolean = when (ref.kind) {
        EntityKind.EVENT -> bookmarkRepository.findByEventIdAndUserId(ref.id, scope.userId) != null
        EntityKind.JOB -> jobBookmarkRepository.findByJobPostingIdAndUserId(ref.id, scope.userId) != null
        EntityKind.COMPANY -> companyBookmarkRepository.existsByCompanyIdAndUserId(ref.id, scope.userId)
        EntityKind.VOLUNTEER -> volunteerBookmarkRepository.findByUserIdAndProgramId(scope.userId, ref.id) != null
    }

    /** @return 바꿨으면 true, 이미 그 상태였으면 false */
    fun set(scope: AssistantUserScope, ref: EntityRef, bookmarked: Boolean): Boolean = scope.run {
        transactionTemplate.execute {
            if (isBookmarked(scope, ref) == bookmarked) return@execute false
            when (ref.kind) {
                EntityKind.EVENT -> bookmarkService.bookmarkEvent(ref.id).isBookmarked
                EntityKind.JOB -> jobBookmarkService.toggleBookmark(ref.id).isBookmarked
                EntityKind.COMPANY -> companyBookmarkService.toggleBookmark(ref.id).isBookmarked
                EntityKind.VOLUNTEER -> volunteerBookmarkService.toggle(ref.id).isBookmarked
            }
            true
        } ?: false
    }
}
