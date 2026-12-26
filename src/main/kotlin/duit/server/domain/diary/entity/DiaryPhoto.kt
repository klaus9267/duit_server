package duit.server.domain.diary.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.io.Serializable
import java.time.LocalDateTime

/** 일지에 붙인 사진을 폰이 잠근 것. 암호문의 해시가 이름이라 바뀌지 않고, 한 번 받은 사진은 다시 받지 않는다 */
@Entity
@Table(name = "diary_photos")
class DiaryPhoto(
    @EmbeddedId
    val id: DiaryPhotoId,

    @MapsId("userId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(nullable = false, columnDefinition = "MEDIUMBLOB")
    val content: ByteArray,

    /** 마지막으로 올렸거나 장에 붙이거나 뗀 시각. 어느 장도 쓰지 않은 지 얼마나 되었는지 본다 */
    @Column(nullable = false)
    val lastUsedAt: LocalDateTime,
) {
    companion object {
        const val HASH_LENGTH = 64
        private val HASH_FORMAT = Regex("[0-9a-f]{$HASH_LENGTH}")

        fun requireValidHash(hash: String) = require(HASH_FORMAT.matches(hash)) { "사진의 해시가 아닙니다" }
    }
}

@Embeddable
data class DiaryPhotoId(
    val userId: Long,

    /** 암호문의 SHA-256 (소문자 16진수) */
    @Column(length = DiaryPhoto.HASH_LENGTH)
    val photoHash: String,
) : Serializable
