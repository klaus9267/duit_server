package duit.server.domain.profile.service

import duit.server.domain.profile.repository.PublicProfileRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate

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
    fun <T> run(userIds: Collection<Long>, action: () -> T): T = transactionTemplate.execute {
        publicProfileRepository.lockAll(userIds)
        action()
    }!!
}
