package duit.server.domain.volunteer.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable

/**
 * 자격·성격 표시. 공고는 규칙 분류값을, 카드는 공고들(과 AI 판단)을 합친 값을 둔다.
 *
 * 제한 표시([licenseRequired], [studentOnly], [youthOnly])는 카드의 모든 회차가 그럴 때만 카드에 켠다 — 한 회차라도 열려 있으면 지원할 수 있다.
 * 안내 표시([nursePreferred], [studentWelcome], [patientContact])는 한 회차라도 그러면 켠다.
 */
@Embeddable
data class VolunteerTraits(
    /** 간호사(의료인) 면허가 있어야 한다 */
    @Column(name = "license_required", nullable = false)
    val licenseRequired: Boolean = false,

    /** 학생만 지원할 수 있다 */
    @Column(name = "student_only", nullable = false)
    val studentOnly: Boolean = false,

    /** 청소년만 지원할 수 있다 */
    @Column(name = "youth_only", nullable = false)
    val youthOnly: Boolean = false,

    /** 간호사를 찾거나 우대한다 */
    @Column(name = "nurse_preferred", nullable = false)
    val nursePreferred: Boolean = false,

    /** 간호학생·대학생을 반긴다 */
    @Column(name = "student_welcome", nullable = false)
    val studentWelcome: Boolean = false,

    /** 환자·이용자를 직접 돕는다 (측정, 보조, 돌봄) */
    @Column(name = "patient_contact", nullable = false)
    val patientContact: Boolean = false,
) {
    fun allows(eligibility: VolunteerEligibility): Boolean = !youthOnly && when (eligibility) {
        VolunteerEligibility.ALL -> true
        VolunteerEligibility.NURSING_STUDENT -> !licenseRequired
        VolunteerEligibility.NURSE -> !studentOnly
    }

    companion object {
        /** 여러 회차를 한 카드로 합친다. 비어 있으면 아무 표시도 없다 */
        fun combine(traits: Collection<VolunteerTraits>): VolunteerTraits =
            if (traits.isEmpty()) VolunteerTraits()
            else VolunteerTraits(
                licenseRequired = traits.all { it.licenseRequired },
                studentOnly = traits.all { it.studentOnly },
                youthOnly = traits.all { it.youthOnly },
                nursePreferred = traits.any { it.nursePreferred },
                studentWelcome = traits.any { it.studentWelcome },
                patientContact = traits.any { it.patientContact },
            )
    }
}
