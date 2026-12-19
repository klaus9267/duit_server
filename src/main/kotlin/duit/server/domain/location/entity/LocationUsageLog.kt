package duit.server.domain.location.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDateTime

/**
 * 위치정보 이용사실 확인자료 (위치정보법 제16조 제2항). 누가·언제·무엇에 위치를 썼는지만 남기고 위치 값은 남기지 않는다.
 * 6개월 보존 후 지우고, 회원 탈퇴 시 DB 외래키(ON DELETE CASCADE)로 함께 지워진다.
 */
@Entity
@Table(
    name = "location_usage_logs",
    indexes = [
        Index(name = "idx_location_usage_logs_user_used_at", columnList = "user_id, used_at"),
        Index(name = "idx_location_usage_logs_used_at", columnList = "used_at"),
    ]
)
class LocationUsageLog(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    val purpose: LocationUsagePurpose,

    @Column(nullable = false)
    val usedAt: LocalDateTime,
)
