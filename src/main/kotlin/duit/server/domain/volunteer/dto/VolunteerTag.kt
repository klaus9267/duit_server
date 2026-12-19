package duit.server.domain.volunteer.dto

import duit.server.domain.volunteer.entity.VolunteerTraits

/** 카드에 붙이는 지원 자격·활동 칩 */
enum class VolunteerTag(val displayName: String) {
    LICENSE_REQUIRED("면허 필요"),
    STUDENT_ONLY("학생만"),
    NURSE_PREFERRED("간호사 우대"),
    STUDENT_WELCOME("학생 가능"),
    PATIENT_CONTACT("환자 접촉"),
    ONLINE("비대면");

    companion object {
        fun of(traits: VolunteerTraits, online: Boolean): List<VolunteerTag> = listOfNotNull(
            LICENSE_REQUIRED.takeIf { traits.licenseRequired },
            STUDENT_ONLY.takeIf { traits.studentOnly },
            NURSE_PREFERRED.takeIf { traits.nursePreferred },
            STUDENT_WELCOME.takeIf { traits.studentWelcome && !traits.studentOnly },
            PATIENT_CONTACT.takeIf { traits.patientContact },
            ONLINE.takeIf { online },
        )
    }
}
