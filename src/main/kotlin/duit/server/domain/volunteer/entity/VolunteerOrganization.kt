package duit.server.domain.volunteer.entity

import duit.server.domain.job.entity.WorkRegion
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.DynamicUpdate
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * 봉사 기관. 출처마다 다르게 적힌 이름(법인 접두어, 띄어쓰기, 괄호)을 [organizationKey] 로 묶는다.
 * 카드 수([openProgramCount], [programCount])는 카드가 바뀔 때 다시 센다 (VolunteerOrganizationRepository.refreshCounts).
 * 카운트를 쿼리로 바꾸므로 [DynamicUpdate] 로 바뀐 열만 쓴다 — 읽어 둔 옛 카운트를 덮어쓰지 않게.
 */
@Entity
@DynamicUpdate
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "volunteer_organizations",
    uniqueConstraints = [UniqueConstraint(name = "uk_volunteer_organizations_key", columnNames = ["organization_key"])],
    indexes = [Index(name = "idx_volunteer_organizations_open", columnList = "open_program_count")],
)
class VolunteerOrganization(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(name = "organization_key", nullable = false, length = 100, updatable = false)
    val organizationKey: String,

    @Column(nullable = false, length = 200)
    var name: String,

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    var region: WorkRegion? = null,

    @Column(length = 40)
    var sigungu: String? = null,

    @Column(name = "open_program_count", nullable = false)
    var openProgramCount: Int = 0,

    @Column(name = "program_count", nullable = false)
    var programCount: Int = 0,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) {
    /** 처음 알게 된 지역을 채운다. 이미 아는 지역은 바꾸지 않는다 (기관은 한곳에 있다) */
    fun locate(region: WorkRegion?, sigungu: String?) {
        if (this.region != null || region == null) return
        this.region = region
        this.sigungu = sigungu
    }
}
