package duit.server.domain.sync.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction

/**
 * 한 사람의 변경에 번호를 매기는 행. 쓰는 요청은 이 행을 먼저 잠가 한 사람의 변경을 한 줄로 세운다.
 *
 * [epoch]: 이 번호들이 어느 때의 것인지. 백업에서 되살려 번호가 뒤로 갔으면 이 값을 바꾼다. 그러면 기기들이 처음부터 다시 맞춘다
 */
@Entity
@Table(name = "sync_states")
class SyncState(
    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(nullable = false, updatable = false)
    val epoch: Long,
) {
    @Id
    val userId: Long? = null

    @Column(nullable = false)
    var revision: Long = 0
        protected set

    fun nextRevision(): Long = ++revision
}
