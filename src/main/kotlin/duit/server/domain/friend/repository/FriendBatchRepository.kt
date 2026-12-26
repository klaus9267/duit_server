package duit.server.domain.friend.repository

import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.friend.entity.FriendGroupMemberId
import jakarta.persistence.EntityManager
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

/**
 * 친구와 그룹에 든 사람을 여러 행씩 한 문장으로 넣는다. 50명이 모인 방이면 2,450행이라, 한 행씩 넣으면 그 사람들을 너무 오래 잠근다.
 *
 * 다른 표에서 골라 넣지(`INSERT … SELECT … WHERE id IN (…)`) 않고 값을 적어 넣는다. 골라 넣으면 읽은 행도 잠그는데,
 * 표가 작을 때 MySQL 은 표를 통째로 읽는 쪽을 고른다. 그러면 같은 때 끝난 다른 방이 넣은 행까지 잠그려다 서로를 기다린다
 */
@Repository
class FriendBatchRepository(
    private val entityManager: EntityManager,
) {
    /** [pairs] 는 (목록의 주인, 친구) 다. 이미 친구인 짝은 넘기지 않는다 */
    fun insertFriendships(pairs: Collection<Pair<Long, Long>>, shares: DutySharing, now: LocalDateTime) = insert(
        into = "friendships (user_id, friend_id, shows_duty, shows_days_off, shows_sleep, shows_status, favorite, created_at)",
        rows = pairs.map { (userId, friendId) ->
            listOf(userId, friendId, shares.duty, shares.daysOff, shares.sleep, shares.status, false, now)
        },
    )

    /** 이미 들어 있는 친구는 그대로 둔다. 그룹 주인의 친구인지 확인한 번호만 넘긴다 */
    fun insertGroupMembers(members: Collection<FriendGroupMemberId>) = insert(
        into = "friend_group_members (group_id, friendship_id)",
        rows = members.map { listOf(it.groupId, it.friendshipId) },
        onDuplicate = "ON DUPLICATE KEY UPDATE group_id = group_id",
    )

    private fun insert(into: String, rows: List<List<Any>>, onDuplicate: String = "") = rows.chunked(ROWS_PER_STATEMENT).forEach { chunk ->
        val row = chunk.first().joinToString(prefix = "(", postfix = ")") { "?" }
        val query = entityManager.createNativeQuery("INSERT INTO $into VALUES ${chunk.joinToString { row }} $onDuplicate")
        chunk.flatten().forEachIndexed { index, value -> query.setParameter(index + 1, value) }
        query.executeUpdate()
    }

    companion object {
        private const val ROWS_PER_STATEMENT = 500
    }
}
