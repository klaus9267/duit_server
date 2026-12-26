package duit.server.domain.sync.service

import duit.server.domain.sync.entity.SyncState
import duit.server.domain.sync.entity.SyncedRow
import duit.server.domain.user.entity.User

/** 서버가 한 사람의 값을 고치는 동안. [SyncLedger.edit] 만 만든다 */
class SyncEdit internal constructor(private val state: SyncState, private val now: Long) {

    val user: User
        get() = state.user

    /** 고친 줄에 번호를 매긴다. 부르지 않은 줄은 기기에 가지 않는다 */
    fun mark(row: SyncedRow<*>, deleted: Boolean = false) = row.stamp.mark(
        revision = state.nextRevision(),
        changedAt = maxOf(now, row.stamp.changedAt + 1),
        changedBy = null,
        deleted = deleted,
    )
}
