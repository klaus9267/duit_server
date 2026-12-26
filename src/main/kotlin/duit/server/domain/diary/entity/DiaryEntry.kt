package duit.server.domain.diary.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.domain.Persistable
import java.io.Serializable
import java.time.LocalDateTime

/**
 * 잠근 일지 한 장. 폰이 잠근 글을 맡아 둘 뿐이라, 서버는 무슨 글인지도 어느 날의 것인지도 모른다.
 *
 * - [version]: 이 장을 몇 번째 고친 것인지. 폰은 받아 본 version 을 함께 보내고, 그사이 다른 기기가 고쳐 version 이 다르면 덮어쓰지 않는다
 * - [revision]: 이 장이 마지막으로 바뀐 번호 ([DiaryVault.revision])
 * - 지운 장도 행을 남긴다 ([deleted]). 그래야 다른 기기가 지운 것을 안다
 *
 * 키를 앱이 정하므로 [Persistable] 로 새 장임을 알린다. 그러지 않으면 `save` 가 merge 로 바뀌어 장마다 먼저 조회한다
 */
@Entity
@Table(
    name = "diary_entries",
    indexes = [
        // deleted 까지 넣어 장 수를 셀 때 본문이 든 행을 읽지 않는다
        Index(name = "idx_diary_entries_user_revision", columnList = "user_id, revision, deleted"),
        Index(name = "idx_diary_entries_user_photo", columnList = "user_id, photo_hash"),
    ],
)
class DiaryEntry(
    @EmbeddedId
    private val id: DiaryEntryId,

    @MapsId("userId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    content: DiaryContent,
    revision: Long,
    now: LocalDateTime,
) : Persistable<DiaryEntryId> {

    @Column(nullable = false)
    var version: Int = FIRST_VERSION
        protected set

    @Column(nullable = false)
    var revision: Long = revision
        protected set

    @Column(columnDefinition = "MEDIUMBLOB")
    var body: ByteArray? = content.body
        protected set

    /** 이 장에 붙인 사진 ([DiaryPhotoId.photoHash]) */
    @Column(length = DiaryPhoto.HASH_LENGTH)
    var photoHash: String? = content.photoHash
        protected set

    @Column(nullable = false)
    var deleted: Boolean = content.body == null
        protected set

    @Column(nullable = false)
    var savedAt: LocalDateTime = now
        protected set

    @Transient
    private var isNewEntry: Boolean = true

    val entryId: String
        get() = id.entryId

    override fun getId(): DiaryEntryId = id

    override fun isNew(): Boolean = isNewEntry

    @PostLoad
    @PostPersist
    fun markPersisted() {
        isNewEntry = false
    }

    /** 담긴 것이 [content] 와 완전히 같은지 */
    fun has(content: DiaryContent): Boolean = photoHash == content.photoHash && body.contentEquals(content.body)

    fun rewrite(content: DiaryContent, revision: Long, now: LocalDateTime) {
        version++
        this.revision = revision
        body = content.body
        photoHash = content.photoHash
        deleted = content.body == null
        savedAt = now
    }

    companion object {
        const val ID_LENGTH = 43
        const val FIRST_VERSION = 1
        private val ID_FORMAT = Regex("[A-Za-z0-9_-]{16,$ID_LENGTH}")

        fun requireValidId(id: String) = require(ID_FORMAT.matches(id)) { "장의 ID 가 아닙니다" }
    }
}

@Embeddable
data class DiaryEntryId(
    val userId: Long,

    /** 앱이 일지 열쇠로 만든 값. 같은 날은 어느 기기에서 써도 같고, 열쇠가 없으면 날짜를 알 수 없다 */
    @Column(length = DiaryEntry.ID_LENGTH)
    val entryId: String,
) : Serializable
