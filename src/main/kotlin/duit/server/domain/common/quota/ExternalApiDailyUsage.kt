package duit.server.domain.common.quota

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.LocalDate
import java.time.LocalDateTime

/** 외부 API 의 하루 호출 수. 공급자 한도는 한국 날짜로 초기화된다 */
@Entity
@Table(
    name = "external_api_daily_usages",
    uniqueConstraints = [UniqueConstraint(name = "uk_external_api_daily_usages", columnNames = ["api", "usage_date"])],
)
class ExternalApiDailyUsage(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, updatable = false)
    val api: ExternalApi,

    @Column(name = "usage_date", nullable = false, updatable = false)
    val usageDate: LocalDate,

    @Column(name = "call_count", nullable = false)
    var callCount: Int = 0,

    @Column(name = "blocked_until")
    var blockedUntil: LocalDateTime? = null,
)
