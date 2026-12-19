package duit.server.domain.volunteer.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * VMS 센터 (봉사를 받는 시설·단체). VMS 목록에는 지역 이름만 있어, 센터 주소로 시군구를 채우고 센터 종류(보건의료 등)로 분류를 돕는다.
 * 센터장·담당자 이름은 두지 않는다.
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "volunteer_centers",
    uniqueConstraints = [UniqueConstraint(name = "uk_volunteer_centers_code", columnNames = ["center_code"])],
)
class VolunteerCenter(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(name = "center_code", nullable = false, length = 20, updatable = false)
    val centerCode: String,

    @Column(nullable = false, length = 200)
    var name: String,

    @Column(name = "type_name", length = 60)
    var typeName: String? = null,

    @Column(name = "area_name", length = 20)
    var areaName: String? = null,

    @Column(length = 300)
    var address: String? = null,

    @Column(length = 40)
    var phone: String? = null,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) {
    /** @return 값이 바뀌었으면 true */
    fun update(name: String, typeName: String?, areaName: String?, address: String?, phone: String?): Boolean {
        val changed = this.name != name || this.typeName != typeName || this.areaName != areaName ||
            this.address != address || this.phone != phone
        if (changed) {
            this.name = name
            this.typeName = typeName
            this.areaName = areaName
            this.address = address
            this.phone = phone
        }
        return changed
    }

    /** 의료 기관 종류 (VMS 센터 종류 "보건의료") */
    val isMedical: Boolean get() = typeName == MEDICAL_TYPE_NAME

    companion object {
        const val MEDICAL_TYPE_NAME = "보건의료"
    }
}
