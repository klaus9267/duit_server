package duit.server.domain.common.lease

import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.lang.management.ManagementFactory
import java.time.Duration
import java.time.LocalDateTime
import java.util.UUID

/**
 * DB 임대로 작업을 한 서버에서만 돌린다. 임대 행이 없으면 만든다.
 * 잡고 놓는 것은 각각 짧은 트랜잭션이다 — 작업 내내 트랜잭션(커넥션)을 잡지 않는다.
 */
@Service
class SchedulerLeaseService(
    private val repository: SchedulerLeaseRepository,
    private val transactionTemplate: TransactionTemplate,
) {
    /** 이 서버(프로세스)를 가리키는 이름. 같은 컨테이너가 다시 떠도 겹치지 않게 임의 값을 붙인다 */
    val owner: String = "${ManagementFactory.getRuntimeMXBean().name}-${UUID.randomUUID().toString().take(8)}".take(100)

    /** @return 잡았으면 true. 내가 이미 잡고 있으면 기한만 늘린다 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun tryAcquire(name: String, duration: Duration, now: LocalDateTime = LocalDateTime.now()): Boolean {
        ensureExists(name)
        return transactionTemplate.execute { repository.tryAcquire(name, owner, now, now.plus(duration)) } == 1
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun release(name: String) {
        transactionTemplate.executeWithoutResult { repository.release(name, owner) }
    }

    /**
     * 임대를 잡은 동안만 [block] 을 실행한다. 못 잡으면 실행하지 않고 false.
     * [block] 은 오래 걸리면 [tryAcquire] 로 기한을 늘린다.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun runExclusively(name: String, duration: Duration, block: () -> Unit): Boolean {
        if (!tryAcquire(name, duration)) return false
        try {
            block()
        } finally {
            release(name)
        }
        return true
    }

    private fun ensureExists(name: String) {
        if (transactionTemplate.execute { repository.existsById(name) } == true) return
        try {
            transactionTemplate.executeWithoutResult { repository.saveAndFlush(SchedulerLease(name = name)) }
        } catch (_: DataIntegrityViolationException) {
            // 다른 서버가 먼저 만들었다
        }
    }
}
