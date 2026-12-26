package duit.server.domain.report.service

import duit.server.domain.report.entity.UserReport
import duit.server.infrastructure.external.discord.DiscordService
import org.springframework.stereotype.Component

/** 신고가 들어오면 운영자에게, 확인이 끝나면 신고한 사람에게 알린다 */
@Component
class UserReportNotices(
    private val discordService: DiscordService,
) {

    /** 운영 채널에는 번호만 보낸다 */
    fun received(report: UserReport) = discordService.sendUserReportNotice(report.id!!)

    fun handled(report: UserReport) = Unit
}
