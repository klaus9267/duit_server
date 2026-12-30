package duit.server.domain.ward.service

import duit.server.domain.ward.entity.WardJoinRequest
import duit.server.domain.ward.repository.WardJoinRequestRepository
import duit.server.domain.ward.repository.WardPersonRepository
import duit.server.domain.ward.repository.WardRepository
import duit.server.domain.ward.repository.WardRosterRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime
import java.time.YearMonth

/** 아무도 없는 병동, 오래된 근무표, 답이 없던 요청을 지운다 */
@Service
class WardCleanupService(
    private val wardRepository: WardRepository,
    private val wardRosterRepository: WardRosterRepository,
    private val wardPersonRepository: WardPersonRepository,
    private val wardJoinRequestRepository: WardJoinRequestRepository,
    private val transactionTemplate: TransactionTemplate,
) {

    /** @return 지운 행의 수 (병동, 근무표, 근무표의 사람, 요청) */
    fun deleteUnused(now: LocalDateTime = LocalDateTime.now()): Int {
        val emptyWardIds = wardRepository.findEmptyIds()
        val oldRosterIds = wardRosterRepository.findIdsOlderThan(YearMonth.from(now).minusMonths(WardRosterService.KEPT_MONTHS).atDay(1))
        val expiredRequests = transactionTemplate.execute {
            if (emptyWardIds.isNotEmpty()) wardRepository.deleteAllByIdInBatch(emptyWardIds)
            if (oldRosterIds.isNotEmpty()) wardRosterRepository.deleteAllByIdInBatch(oldRosterIds)
            wardJoinRequestRepository.deleteExpired(before = now - WardJoinRequest.OPEN_FOR)
        }!!
        return emptyWardIds.size + oldRosterIds.size + expiredRequests + wardRepository.findIdsWithUnusedPeople().sumOf(::deleteUnusedPeople)
    }

    /** 근무표를 올리는 사람이 방금 다시 적은 사람을 지우지 않게 병동을 잠그고 다시 찾는다 */
    private fun deleteUnusedPeople(wardId: Long): Int = transactionTemplate.execute {
        wardRepository.findForUpdate(wardId)
        wardPersonRepository.findUnusedIds(wardId).also { if (it.isNotEmpty()) wardPersonRepository.deleteAllByIdInBatch(it) }.size
    }!!
}
