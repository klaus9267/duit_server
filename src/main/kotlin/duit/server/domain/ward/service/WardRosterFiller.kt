package duit.server.domain.ward.service

import duit.server.application.config.WardExecutorConfig.Companion.WARD_EXECUTOR
import duit.server.domain.common.extensions.runAfterCommit
import duit.server.domain.duty.service.RosterCalendar
import duit.server.domain.duty.service.RosterDuty
import duit.server.domain.sync.service.SyncLedger
import duit.server.domain.ward.entity.WardMember
import duit.server.domain.ward.repository.WardMemberRepository
import duit.server.domain.ward.repository.WardRosterFillRepository
import duit.server.domain.ward.repository.WardRosterRepository
import duit.server.domain.ward.repository.WardRosterRowRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.concurrent.Executor

/**
 * 병동 근무표를 들어온 사람들의 달력에 옮긴다.
 *
 * 할 일을 근무표와 함께 저장해 두고([request]) 커밋된 뒤에 옮긴다. 사람마다 따로 커밋하므로 한 사람에게서 실패해도 나머지는 채워진다.
 * 실패했거나 서버가 꺼져 남은 것은 [retryLeft] 가 이어서 한다
 */
@Component
class WardRosterFiller(
    private val wardRosterFillRepository: WardRosterFillRepository,
    private val wardMemberRepository: WardMemberRepository,
    private val wardRosterRepository: WardRosterRepository,
    private val wardRosterRowRepository: WardRosterRowRepository,
    private val rosterCalendar: RosterCalendar,
    private val syncLedger: SyncLedger,
    private val transactionTemplate: TransactionTemplate,
    @Qualifier(WARD_EXECUTOR) private val executor: Executor,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * [userIds] 의 [months] 달력을 근무표에 맞추라고 남긴다. 근무표에 있거나 방금까지 있던 달만 넘긴다. 근무표에 없는 달은 비우기 때문이다.
     * 병동을 바꾸는 트랜잭션 안에서 부른다
     */
    fun request(userIds: Collection<Long>, months: Collection<LocalDate>, now: LocalDateTime) {
        userIds.sorted().forEach { userId -> months.forEach { wardRosterFillRepository.request(userId, it, now) } }
    }

    /** 커밋되면 남긴 것을 옮기기 시작한다. 요청은 기다리지 않는다 */
    fun startAfterCommit(userIds: Collection<Long>) {
        if (userIds.isNotEmpty()) runAfterCommit { executor.execute { userIds.forEach(::fill) } }
    }

    /** 한 사람에게 남은 것을 지금 옮긴다. 실패하면 남겨 두고 나중에 다시 한다 */
    fun fill(userId: Long) = try {
        syncLedger.edit(userId) { edit ->
            val member = wardMemberRepository.findByUser(userId)
            wardRosterFillRepository.findAllByUser(userId).forEach { fill ->
                val monthStart = fill.id.monthStart
                // 병동에서 나갔으면 달력을 그대로 둔다
                if (member != null) {
                    rosterCalendar.follow(edit, YearMonth.from(monthStart), rosterOf(member, monthStart), wardIds = setOf(member.ward.id!!))
                }
                wardRosterFillRepository.deleteDone(userId, monthStart, fill.requestCount)
            }
        }
    } catch (e: Exception) {
        logger.warn("병동 근무표를 달력에 옮기지 못했다. 나중에 다시 한다 - userId: {}", userId, e)
    }

    fun retryLeft(now: LocalDateTime = LocalDateTime.now()) {
        val abandoned = transactionTemplate.execute { wardRosterFillRepository.deleteAbandoned(before = now - GIVE_UP_AFTER) } ?: 0
        if (abandoned > 0) logger.error("병동 근무표 {}건을 하루 동안 달력에 옮기지 못해 그만둔다", abandoned)
        wardRosterFillRepository.findUserIdsLeftSince(now - RETRY_AFTER, Limit.of(RETRY_USERS)).forEach(::fill)
    }

    /** 지금 근무표에 적힌 [member] 의 근무. 근무표를 지웠거나 그 근무표에 없으면 빈 목록이다 */
    private fun rosterOf(member: WardMember, monthStart: LocalDate): List<RosterDuty?> {
        val wardId = member.ward.id!!
        val roster = wardRosterRepository.findByMonth(wardId, monthStart)
        val row = roster?.let { wardRosterRowRepository.findByMember(it.id!!, member.id!!) } ?: return emptyList()
        return row.duties.map { typeId -> typeId?.let(roster::typeOf)?.let { RosterDuty(typeId, it, wardId) } }
    }

    companion object {
        /** 이만큼 지나도 남아 있으면 실패한 것으로 본다 */
        private val RETRY_AFTER: Duration = Duration.ofMinutes(2)
        private val GIVE_UP_AFTER: Duration = Duration.ofDays(1)
        private const val RETRY_USERS = 500
    }
}
