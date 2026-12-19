package duit.server.domain.admin.entity

import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.security.MessageDigest
import java.time.LocalDateTime

/**
 * 비밀번호는 맞았지만 신뢰 기기가 아니라 인증 코드 확인을 기다리는 관리자 로그인.
 * 확인 토큰은 로그인 응답으로만 주고 SHA-256 만 둔다. 인증 코드는 확인 토큰을 키로 한 HMAC 으로만 둔다 (AdminLoginSecrets).
 */
@Entity
@Table(
    name = "admin_login_challenges",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_admin_login_challenges_token_hash", columnNames = ["token_hash"])
    ],
    indexes = [
        Index(name = "idx_admin_login_challenges_admin_created", columnList = "admin_id, created_at")
    ]
)
@EntityListeners(AuditingEntityListener::class)
class AdminLoginChallenge(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admin_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val admin: Admin,

    @Column(nullable = false, length = 64)
    val tokenHash: String,

    @Column(nullable = false, length = 64)
    val codeHash: String,

    @Column(nullable = false, length = 45)
    val ipAddress: String,

    @Column(length = 500)
    val userAgent: String?,

    @Column(nullable = false)
    val expiresAt: LocalDateTime,

    @Column(nullable = false)
    var failedAttempts: Int = 0,

    var verifiedAt: LocalDateTime? = null,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),
) {
    val remainingAttempts: Int
        get() = (MAX_ATTEMPTS - failedAttempts).coerceAtLeast(0)

    fun isUsable(now: LocalDateTime): Boolean = verifiedAt == null && remainingAttempts > 0 && now.isBefore(expiresAt)

    fun matches(codeHash: String): Boolean = MessageDigest.isEqual(this.codeHash.toByteArray(), codeHash.toByteArray())

    fun recordFailure() {
        failedAttempts++
    }

    fun markVerified(now: LocalDateTime) {
        check(verifiedAt == null) { "이미 확인한 인증 요청입니다" }
        verifiedAt = now
    }

    companion object {
        const val MAX_ATTEMPTS = 5
    }
}
