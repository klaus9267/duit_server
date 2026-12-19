package duit.server.domain.job.entity

import jakarta.persistence.*
import java.time.LocalDateTime

/**
 * 공고 → 근무지 주소 매핑. 공고 엔티티를 건드리지 않고 위치 기능을 붙이려고 따로 둔다.
 * 공고의 updated_at 이 이 행의 updated_at 보다 늦으면 주소가 바뀌었을 수 있어 다시 매핑한다.
 */
@Entity
@Table(
    name = "job_posting_locations",
    indexes = [Index(name = "idx_job_posting_locations_address", columnList = "address_location_id")]
)
class JobPostingLocation(
    @Id
    @Column(name = "job_posting_id")
    val jobPostingId: Long,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "address_location_id", nullable = false)
    var addressLocation: AddressLocation,

    @Column(nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) {
    fun remap(addressLocation: AddressLocation, now: LocalDateTime) {
        this.addressLocation = addressLocation
        updatedAt = now
    }
}
