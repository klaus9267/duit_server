package duit.server.domain.sync.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable

/** 기기끼리 맞추는 행이 마지막으로 바뀐 때. 새 행은 [mark] 하기 전까지 아직 바뀐 적이 없다 */
@Embeddable
class SyncStamp {

    /** 한 사람의 변경에 하나씩 매기는 번호 ([SyncState.revision]). 기기는 마지막으로 받은 번호 뒤의 것만 가져간다 */
    @Column(nullable = false)
    var revision: Long = 0
        protected set

    /** 사람이 바꾼 시각 (epoch 밀리초). 두 기기가 같은 것을 따로 바꿨을 때 나중 것을 고른다 */
    @Column(nullable = false)
    var changedAt: Long = 0
        protected set

    /** 바꾼 기기 (`login_devices.id`). 서버가 바꿨으면 null. 오래된 기기의 행은 지워지므로 외래키를 두지 않는다 */
    var changedBy: Long? = null
        protected set

    /** 지웠다는 것도 다른 기기에 알려야 하므로 행을 남긴다 */
    @Column(nullable = false)
    var deleted: Boolean = false
        protected set

    fun mark(revision: Long, changedAt: Long, changedBy: Long?, deleted: Boolean) {
        this.revision = revision
        this.changedAt = changedAt
        this.changedBy = changedBy
        this.deleted = deleted
    }

    /** 같은 값을 더 늦게 바꾼 기기가 있다. 값은 그대로라 번호를 올리지 않는다 */
    fun touch(changedAt: Long) {
        this.changedAt = maxOf(this.changedAt, changedAt)
    }
}
