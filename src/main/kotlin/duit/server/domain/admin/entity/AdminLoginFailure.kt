package duit.server.domain.admin.entity

import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDateTime

/** 관리자 비밀번호 실패. 관리자마다 최근 실패 수로 비밀번호 확인을 제한한다 (AdminAuthService) */
@Entity
@Table(
    name = "admin_login_failures",
    indexes = [
        Index(name = "idx_admin_login_failures_admin_created", columnList = "admin_id, created_at")
    ]
)
class AdminLoginFailure(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admin_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val admin: Admin,

    @Column(nullable = false, length = 45)
    val ipAddress: String,

    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime,
)
