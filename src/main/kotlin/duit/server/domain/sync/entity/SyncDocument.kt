package duit.server.domain.sync.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import java.io.Serializable

/**
 * 서버가 찾거나 계산하지 않고 다른 기기에 전해 주기만 하는 값 (설정, 달마다 적는 것). 종류마다 테이블을 만들지 않고 JSON 으로 둔다.
 * 어떤 종류가 있고 무엇을 담는지는 [duit.server.domain.sync.service.SyncDocumentType] 으로 정한다
 */
@Entity
@Table(
    name = "sync_documents",
    indexes = [Index(name = "idx_sync_documents_user_revision", columnList = "user_id, revision")],
)
class SyncDocument(
    @EmbeddedId
    private val id: SyncDocumentId,

    user: User,

    @Column(nullable = false, columnDefinition = "TEXT")
    var body: String = EMPTY_BODY,

    /** 이 줄이 쓰는 그림 ([SyncImageValue.image]). 아무 줄도 쓰지 않는 그림을 찾으려고 본문에서 꺼내 둔다 */
    @Column(length = 64)
    var imageHash: String? = null,
) : SyncedRow<SyncDocumentId>(user) {

    override val collection: String
        get() = id.collection

    override val key: String
        get() = id.itemKey

    override fun getId(): SyncDocumentId = id

    companion object {
        /** 지운 값의 내용은 남기지 않는다 */
        const val EMPTY_BODY = "{}"
        const val COLLECTION_LENGTH = 30
        const val KEY_LENGTH = 64
    }
}

@Embeddable
data class SyncDocumentId(
    val userId: Long,

    @Column(length = SyncDocument.COLLECTION_LENGTH)
    val collection: String,

    @Column(length = SyncDocument.KEY_LENGTH)
    val itemKey: String,
) : Serializable
