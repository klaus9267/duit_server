package duit.server.domain.job.entity

import jakarta.persistence.*
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.Duration
import java.time.LocalDateTime

/**
 * 정규화한 근무지 주소와 그 좌표 (UTM-K, EPSG:5179, 미터 단위 정수).
 *
 * 좌표는 행정안전부 주소기반산업지원서비스에서 받은 자료라 국외 반출과 인터넷·모바일 표시가 금지돼 있다.
 * 서버 안에서 거리 계산에만 쓰고 응답·로그로 내보내지 않는다.
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "address_locations",
    uniqueConstraints = [UniqueConstraint(name = "uk_address_locations_address", columnNames = ["address"])],
    indexes = [
        Index(name = "idx_address_locations_status_next", columnList = "status, next_attempt_at"),
        Index(name = "idx_address_locations_xy", columnList = "utmk_x, utmk_y"),
    ]
)
class AddressLocation(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(nullable = false)
    val address: String,

    @Column(name = "utmk_x")
    var utmkX: Int? = null,

    @Column(name = "utmk_y")
    var utmkY: Int? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: AddressLocationStatus = AddressLocationStatus.PENDING,

    @Column(nullable = false)
    var attempts: Int = 0,

    var nextAttemptAt: LocalDateTime? = null,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) {
    fun resolve(x: Int, y: Int) {
        utmkX = x
        utmkY = y
        status = AddressLocationStatus.RESOLVED
        attempts += 1
        nextAttemptAt = null
    }

    fun markNotFound(now: LocalDateTime) {
        status = AddressLocationStatus.NOT_FOUND
        attempts += 1
        nextAttemptAt = now.plus(NOT_FOUND_RETRY)
    }

    // 일시 오류: 5분부터 두 배씩 늘려 하루까지
    fun markFailed(now: LocalDateTime) {
        status = AddressLocationStatus.FAILED
        attempts += 1
        val backoff = FAILED_RETRY_BASE.multipliedBy(1L shl (attempts - 1).coerceAtMost(9))
        nextAttemptAt = now.plus(minOf(backoff, FAILED_RETRY_MAX))
    }

    companion object {
        val NOT_FOUND_RETRY: Duration = Duration.ofDays(7)
        val FAILED_RETRY_BASE: Duration = Duration.ofMinutes(5)
        val FAILED_RETRY_MAX: Duration = Duration.ofDays(1)
    }
}
