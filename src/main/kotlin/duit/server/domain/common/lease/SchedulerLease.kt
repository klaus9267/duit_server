package duit.server.domain.common.lease

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDateTime

/**
 * 여러 서버(blue-green 전환 중 두 컨테이너)가 같은 작업을 동시에 돌리지 않도록 잡는 임대.
 * [leaseUntil] 이 지나면 다른 서버가 가져갈 수 있다. 잡은 쪽이 죽어도 임대가 끝나면 풀린다.
 */
@Entity
@Table(name = "scheduler_leases")
class SchedulerLease(
    @Id
    @Column(nullable = false, length = 50)
    val name: String,

    @Column(length = 100)
    var owner: String? = null,

    @Column(name = "lease_until")
    var leaseUntil: LocalDateTime? = null,
)
