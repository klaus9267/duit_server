package duit.server.domain.sync.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.domain.Persistable
import java.io.Serializable

/**
 * 기기끼리 맞추는 한 줄 (하루의 근무, 근무 종류 하나). 기본 키는 회원 ID 와 앱이 정한 키다.
 * 키를 DB 가 정하지 않으므로 [Persistable] 로 새 줄임을 알린다. 그러지 않으면 `save` 가 merge 로 바뀌어 줄마다 먼저 조회한다
 */
@MappedSuperclass
abstract class SyncedRow<ID : Serializable>(
    @MapsId("userId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,
) : Persistable<ID> {

    @Embedded
    val stamp: SyncStamp = SyncStamp()

    @Transient
    private var isNewRow: Boolean = true

    /** 종류의 이름. 앱과의 약속이라 바꾸지 않는다 */
    abstract val collection: String

    /** 그 종류 안에서 이 줄을 가리키는 값 (날짜, 근무 종류 ID) */
    abstract val key: String

    override fun isNew(): Boolean = isNewRow

    @PostLoad
    @PostPersist
    fun markPersisted() {
        isNewRow = false
    }
}
