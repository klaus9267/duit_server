package duit.server.domain.report.service

import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.service.AlarmMessage
import duit.server.domain.alarm.service.MessageAlarmService
import duit.server.domain.report.entity.UserReport
import duit.server.domain.report.entity.UserReportStatus
import duit.server.infrastructure.external.discord.DiscordService
import org.springframework.stereotype.Component

/** 신고가 들어오면 운영자에게, 확인이 끝나면 신고한 사람에게 알린다 */
@Component
class UserReportNotices(
    private val discordService: DiscordService,
    private val messageAlarmService: MessageAlarmService,
) {

    /** 운영 채널에는 번호만 보낸다 */
    fun received(report: UserReport) = discordService.sendUserReportNotice(report.id!!)

    /** 누구를 신고했는지는 적지 않는다. 잠긴 화면에도 뜨는 글이다 */
    fun handled(report: UserReport) {
        val reporterId = report.reporter?.id ?: return
        val result =
            if (report.status == UserReportStatus.ACTION_TAKEN) "확인하고 조치했어요. 알려 주셔서 고마워요"
            else "살펴봤지만 문제를 찾지 못했어요. 계속 불편하면 다시 알려 주세요"
        messageAlarmService.send(
            listOf(AlarmMessage(reporterId, AlarmType.USER_REPORT_RESULT, "신고하신 내용을 확인했어요", result, link = "/friends/blocked"))
        )
    }
}
