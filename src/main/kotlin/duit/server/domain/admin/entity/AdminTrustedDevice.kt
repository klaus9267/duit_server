package duit.server.domain.admin.entity

import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * 인증 코드를 확인한 브라우저. 기기 토큰은 확인 응답으로만 주고 SHA-256 만 둔다.
 * 만료 전까지 이 기기 토큰을 함께 보낸 관리자 로그인은 인증 코드 없이 통과한다. 만료는 확인 시점부터 고정이다 (쓸 때마다 늘리지 않는다).
 */
@Entity
@Table(
    name = "admin_trusted_devices",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_admin_trusted_devices_token_hash", columnNames = ["token_hash"])
    ],
    indexes = [
        Index(name = "idx_admin_trusted_devices_admin", columnList = "admin_id")
    ]
)
@EntityListeners(AuditingEntityListener::class)
class AdminTrustedDevice(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admin_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val admin: Admin,

    @Column(nullable = false, length = 64)
    val tokenHash: String,

    @Column(nullable = false, length = 45)
    val ipAddress: String,

    @Column(length = 500)
    val userAgent: String?,

    @Column(nullable = false)
    val expiresAt: LocalDateTime,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),
) {
    fun trusts(admin: Admin, now: LocalDateTime): Boolean = this.admin.id == admin.id && now.isBefore(expiresAt)
}
