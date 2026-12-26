package duit.server.domain.common.extensions

import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.sql.SQLException

/** 지금 트랜잭션이 커밋되면 [action] 을 한다. 롤백되면 하지 않고, 트랜잭션 밖이면 바로 한다 */
fun runAfterCommit(action: () -> Unit) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
        action()
        return
    }
    TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
        override fun afterCommit() = action()
    })
}

private const val DEADLOCK = "40001"

/** [action] 은 DB 만 바꾼다. 다른 요청과 엇갈려 되돌려지면 처음부터 한 번 더 한다 */
fun <T> TransactionTemplate.executeRetryingDeadlock(action: () -> T): T = try {
    executeOnce(action)
} catch (e: PessimisticLockingFailureException) {
    if ((e.rootCause as? SQLException)?.sqlState != DEADLOCK) throw e
    executeOnce(action)
}

@Suppress("UNCHECKED_CAST") // execute 는 action 이 준 값을 그대로 준다. action 이 null 을 주는 것도 결과다
private fun <T> TransactionTemplate.executeOnce(action: () -> T): T = execute { action() } as T
