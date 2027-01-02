package duit.server.domain.ward.service

import duit.server.application.config.WardExecutorConfig.Companion.WARD_EXECUTOR
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.service.AlarmMessage
import duit.server.domain.alarm.service.MessageAlarmService
import duit.server.domain.common.extensions.runAfterCommit
import duit.server.domain.ward.entity.WardMember
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate
import java.time.YearMonth
import java.util.concurrent.Executor

/**
 * 병동 일로 보내는 알림. 거절한 것과 내보낸 것은 그 사람에게 알리지 않는다.
 *
 * 병동을 바꾼 것이 커밋된 뒤에 따로 넣는다. 받는 사람이 그사이 탈퇴해도 병동 일은 그대로 끝나고, 여러 사람에게 보내는 동안 병동을 잠가 두지 않는다.
 * 달력을 채우는 스레드에서 이어서 하므로, 알림을 보고 열면 달력이 이미 채워져 있다
 */
@Component
class WardNotices(
    private val messageAlarmService: MessageAlarmService,
    private val transactionTemplate: TransactionTemplate,
    @Qualifier(WARD_EXECUTOR) private val executor: Executor,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /** [name] 이 들어오고 싶어 한다고 병동을 맡은 [owner] 에게 알린다. 알림함에 오래 남으므로 이름은 가려서 적는다 */
    fun joinRequested(owner: WardMember, name: String, inRoster: Boolean) = send(
        AlarmMessage(
            userId = owner.user.id!!,
            type = AlarmType.WARD_JOIN_REQUEST,
            title = "${WardNames.mask(name)}님이 들어오고 싶어 해요",
            body = "${owner.ward.name} · ${if (inRoster) "근무표에 있는 이름이에요" else "아는 사람인지 확인해 주세요"}",
            link = linkTo(owner),
        )
    )

    /** 병동을 맡은 사람이 확인해 들어왔다. [filledDays] 칸이 달력에 채워진다 */
    fun accepted(member: WardMember, filledDays: Int) = send(
        AlarmMessage(
            userId = member.user.id!!,
            type = AlarmType.WARD_JOINED,
            title = "${member.ward.name}에 들어왔어요",
            body = if (filledDays > 0) "근무 ${filledDays}칸이 달력에 채워졌어요" else "이제 병동 사람들과 근무표를 함께 봐요",
            link = linkTo(member),
        )
    )

    /** 새 근무표가 올라왔다. @param filledDays 사람마다 근무표에 적힌 자기 근무의 수. 근무표에 없는 사람은 0 */
    fun rosterUploaded(month: YearMonth, filledDays: Map<WardMember, Int>) = send(
        filledDays.map { (member, days) ->
            val body = if (days > 0) "내 근무 ${days}칸을 달력에 채웠어요" else "병동 사람들의 근무를 확인해 보세요"
            rosterMessage(member, month, title = "${month.monthValue}월 근무표가 올라왔어요", body = body)
        }
    )

    /** 올라와 있던 근무표가 바뀌었다. @param changedDays 사람마다 달라진 자기 근무의 수 */
    fun rosterChanged(month: YearMonth, changedDays: Map<WardMember, Int>) = send(
        changedDays.map { (member, days) ->
            rosterMessage(member, month, title = "${month.monthValue}월 근무표가 바뀌었어요", body = "내 근무 ${days}칸이 달라졌어요")
        }
    )

    /** 병동을 맡게 됐다 */
    fun becameOwner(member: WardMember) = send(
        AlarmMessage(
            userId = member.user.id!!,
            type = AlarmType.WARD_OWNER,
            title = "병동을 맡게 됐어요",
            body = "${member.ward.name} · 들어올 사람을 확인하고 근무표를 맡길 수 있어요",
            link = linkTo(member),
        )
    )

    private fun rosterMessage(member: WardMember, month: YearMonth, title: String, body: String) =
        AlarmMessage(member.user.id!!, AlarmType.WARD_ROSTER, "${member.ward.name} $title", body, linkTo(member, "/rosters/$month"))

    /** 병동이 여럿일 수 있어 어느 병동인지 그곳에서의 번호로 적는다 */
    private fun linkTo(member: WardMember, page: String = "") = "/ward$page?me=${member.id}"

    private fun send(message: AlarmMessage) = send(listOf(message))

    private fun send(messages: List<AlarmMessage>) {
        if (messages.isNotEmpty()) runAfterCommit { executor.execute { deliver(messages) } }
    }

    /** 한꺼번에 넣다 실패하면 한 사람씩 다시 넣는다. 그사이 탈퇴한 한 사람 때문에 모두가 받지 못하면 안 된다 */
    private fun deliver(messages: List<AlarmMessage>): Unit = try {
        transactionTemplate.executeWithoutResult { messageAlarmService.send(messages) }
    } catch (e: Exception) {
        if (messages.size > 1) messages.forEach { deliver(listOf(it)) }
        else messages.single().let { logger.warn("병동 알림을 보내지 못했다 - userId: {}, type: {}", it.userId, it.type, e) }
    }
}
