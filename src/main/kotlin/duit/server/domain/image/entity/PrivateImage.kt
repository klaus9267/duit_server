package duit.server.domain.image.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.io.Serializable
import java.time.LocalDateTime

/**
 * 올린 사람만 볼 수 있는 작은 그림 (디데이 사진, 내 소품). 내용의 해시가 이름이라 바뀌지 않고, 한 번 받은 그림은 다시 받지 않는다.
 *
 * 파일이 아니라 DB 에 둔다. 한 장이 수십 KB 라 무겁지 않고, 탈퇴하면 함께 지워지고, 백업에서 되살려도 그림만 빠지는 일이 없다
 */
@Entity
@Table(name = "private_images")
class PrivateImage(
    @EmbeddedId
    val id: PrivateImageId,

    @MapsId("userId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(nullable = false, columnDefinition = "MEDIUMBLOB")
    val content: ByteArray,

    /** 마지막으로 올렸거나, 어느 줄이 쓰기 시작했거나, 그만 쓴 시각. 쓰는 줄이 없는 그림을 언제 지울지 여기서부터 센다 */
    @Column(nullable = false)
    val lastUsedAt: LocalDateTime,
) {
    companion object {
        const val HASH_LENGTH = 64
        private val HASH_FORMAT = Regex("[0-9a-f]{$HASH_LENGTH}")

        fun requireValidHash(hash: String) = require(HASH_FORMAT.matches(hash)) { "그림의 해시가 아닙니다" }
    }
}

@Embeddable
data class PrivateImageId(
    val userId: Long,

    /** 내용의 SHA-256 (소문자 16진수) */
    @Column(length = PrivateImage.HASH_LENGTH)
    val imageHash: String,
) : Serializable
