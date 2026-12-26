package duit.server.domain.profile.service

import duit.server.domain.profile.repository.PublicProfileRepository
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate
import java.sql.SQLException

/**
 * 사람과 사람 사이의 일(친구, 요청, 차단)을 바꾸는 트랜잭션. 관련된 사람들을 먼저 잠가, 같은 사람들의 요청이 겹쳐도 하나씩 지나간다.
 *
 * 잠근 뒤에 읽은 것만 믿을 수 있으므로 트랜잭션 밖에서 부른다. 누구를 잠글지 알아내려고 미리 읽은 것은 안에서 다시 확인한다
 */
@Component
class PeopleTransaction(
    private val publicProfileRepository: PublicProfileRepository,
    private val transactionTemplate: TransactionTemplate,
) {
    /** [action] 은 DB 만 바꾼다. 다른 요청과 엇갈려 되돌려지면 처음부터 한 번 더 한다 */
    fun <T> run(userIds: Collection<Long>, action: () -> T): T = try {
        attempt(userIds, action)
    } catch (e: PessimisticLockingFailureException) {
        if ((e.rootCause as? SQLException)?.sqlState != DEADLOCK) throw e
        attempt(userIds, action)
    }

    private fun <T> attempt(userIds: Collection<Long>, action: () -> T): T = transactionTemplate.execute {
        // 언제나 번호 순서로 잠근다. 그래야 겹친 요청이 서로를 기다리지 않는다
        userIds.toSortedSet().forEach(publicProfileRepository::lock)
        action()
    }!!

    companion object {
        private const val DEADLOCK = "40001"
    }
}
