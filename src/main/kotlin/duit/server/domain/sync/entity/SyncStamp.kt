package duit.server.domain.sync.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable

/**
 * 기기끼리 맞추는 행이 마지막으로 바뀐 때. 새 행은 [mark] 하기 전까지 아직 바뀐 적이 없다.
 * [revision] 은 누가 고쳤든 오르고, changed 로 시작하는 칸은 사람이 바꾼 것만 적는다
 */
@Embeddable
class SyncStamp {

    /** 한 사람의 변경에 하나씩 매기는 번호 ([SyncState.revision]). 기기는 마지막으로 받은 번호 뒤의 것만 가져간다 */
    @Column(nullable = false)
    var revision: Long = 0
        protected set

    /** 사람이 바꾼 때의 [revision]. 이 번호까지 받지 못한 기기가 고치면 두 사람의 변경이 겹친 것이다 */
    @Column(nullable = false)
    var changedRevision: Long = 0
        protected set

    /** 사람이 바꾼 시각 (epoch 밀리초). 겹쳤을 때 나중 것을 고른다. 사람이 바꾼 적이 없으면 0 */
    @Column(nullable = false)
    var changedAt: Long = 0
        protected set

    /** 바꾼 기기 (`login_devices.id`). 사람이 바꾼 적이 없으면 null. 오래된 기기의 행은 지워지므로 외래키를 두지 않는다 */
    var changedBy: Long? = null
        protected set

    /** 지웠다는 것도 다른 기기에 알려야 하므로 행을 남긴다 */
    @Column(nullable = false)
    var deleted: Boolean = false
        protected set

    /** 사람이 [changedBy] 기기에서 바꿨다 */
    fun mark(revision: Long, changedAt: Long, changedBy: Long, deleted: Boolean) {
        this.revision = revision
        this.deleted = deleted
        touch(changedAt, changedBy)
    }

    /**
     * 서버가 고쳤다. 사람이 바꾼 때는 그대로 둔다.
     * 서버가 고친 시각을 적으면, 그보다 먼저 고쳤지만 아직 보내지 못한 폰의 것이 늦은 것으로 밀려난다
     */
    fun markByServer(revision: Long, deleted: Boolean) {
        this.revision = revision
        this.deleted = deleted
    }

    /** 사람이 지금 있는 값과 똑같이 바꿨다. 값은 그대로라 [revision] 을 올리지 않는다 */
    fun touch(changedAt: Long, changedBy: Long) {
        this.changedRevision = revision
        this.changedAt = changedAt
        this.changedBy = changedBy
    }
}
