package duit.server.domain.report.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.dto.pagination.PageInfo
import duit.server.domain.common.dto.pagination.PageResponse
import duit.server.domain.common.extensions.findByIdOrThrow
import duit.server.domain.friend.service.FriendConnector
import duit.server.domain.friend.service.PersonFinder
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.profile.service.PublicProfileService
import duit.server.domain.report.dto.UserReportHandleRequest
import duit.server.domain.report.dto.UserReportPaginationParam
import duit.server.domain.report.dto.UserReportRequest
import duit.server.domain.report.dto.UserReportResponse
import duit.server.domain.report.entity.UserReport
import duit.server.domain.report.repository.UserReportRepository
import duit.server.domain.user.repository.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 사람 신고. 신고하면 그 사람을 차단하고, 관리자가 확인한 결과를 신고한 사람에게 알린다 */
@Service
@Transactional(readOnly = true)
class UserReportService(
    private val userReportRepository: UserReportRepository,
    private val userRepository: UserRepository,
    private val personFinder: PersonFinder,
    private val friendConnector: FriendConnector,
    private val peopleTransaction: PeopleTransaction,
    private val publicProfileService: PublicProfileService,
    private val userReportNotices: UserReportNotices,
    private val securityUtil: SecurityUtil,
) {

    @Transactional(propagation = Propagation.SUPPORTS)
    fun report(request: UserReportRequest, now: LocalDateTime = LocalDateTime.now()) {
        val userId = securityUtil.getCurrentUserId()
        val reportedId = personFinder.find(userId, request.person)
        val report = peopleTransaction.run(listOf(userId, reportedId)) {
            friendConnector.block(userId, reportedId, now)
            userReportRepository.save(
                UserReport(
                    reporter = userRepository.getReferenceById(userId),
                    reported = userRepository.getReferenceById(reportedId),
                    reason = request.reason,
                    reportedName = publicProfileService.nameOf(reportedId),
                    createdAt = now,
                )
            )
        }
        userReportNotices.received(report)
    }

    fun getReports(param: UserReportPaginationParam): PageResponse<UserReportResponse> {
        val page = userReportRepository.findPage(param.status, param.toPageable())
        val reportedIds = page.content.mapTo(HashSet()) { it.reported.id!! }
        val names = publicProfileService.namesOf(reportedIds)
        val counts = if (reportedIds.isEmpty()) emptyMap()
        else userReportRepository.countByReported(reportedIds).associate { it.userId to it.count }

        return PageResponse(
            content = page.content.map { UserReportResponse.from(it, names[it.reported.id], counts[it.reported.id] ?: 0) },
            pageInfo = PageInfo.from(page),
        )
    }

    @Transactional
    fun handle(reportId: Long, request: UserReportHandleRequest, now: LocalDateTime = LocalDateTime.now()) {
        val report = userReportRepository.findByIdOrThrow(reportId)
        report.handle(request.result, now)
        if (request.resetName) publicProfileService.resetName(report.reported.id!!)
        userReportNotices.handled(report)
    }
}
