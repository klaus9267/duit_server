package duit.server.domain.wake.service

import duit.server.domain.wake.entity.WakeHelper
import duit.server.domain.wake.repository.WakeAlarmRepository
import duit.server.domain.wake.repository.WakeHelperRepository
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime

/**
 * 울린 지 하루가 지난 알람과, 거둔 지 오래됐거나 이제 모르는 사이인 부탁을 지운다.
 * 번호를 먼저 읽고 그 행만 지운다. 조건으로 지우면 지금 알람을 맡기는 다른 사람의 insert 까지 막는다
 */
@Service
class WakeCleanupService(
    private val wakeAlarmRepository: WakeAlarmRepository,
    private val wakeHelperRepository: WakeHelperRepository,
    private val transactionTemplate: TransactionTemplate,
) {

    /** @return 지운 행의 수 */
    fun deleteOld(now: LocalDateTime = LocalDateTime.now()): Int = deleteHelpers(now) + deleteAlarms(now.minusDays(1))

    private fun deleteHelpers(now: LocalDateTime): Int {
        val before = now - WakeHelper.DECLINED_FOR
        val released = wakeHelperRepository.findReleasedIds(before).chunked(ROWS_PER_DELETE)
            .sumOf { ids -> transactionTemplate.execute { wakeHelperRepository.deleteReleased(ids, before) }!! }
        val strangers = wakeHelperRepository.findStrangerIds()
        strangers.chunked(ROWS_PER_DELETE).forEach(wakeHelperRepository::deleteAllByIdInBatch)
        return released + strangers.size
    }

    private fun deleteAlarms(before: LocalDateTime): Int {
        var deleted = 0
        do {
            val ids = wakeAlarmRepository.findIdsBefore(before, Limit.of(ROWS_PER_DELETE))
            wakeAlarmRepository.deleteAllByIdInBatch(ids)
            deleted += ids.size
        } while (ids.size == ROWS_PER_DELETE)
        return deleted
    }

    companion object {
        private const val ROWS_PER_DELETE = 1_000
    }
}
