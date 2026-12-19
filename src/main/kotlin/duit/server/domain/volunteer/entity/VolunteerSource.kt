package duit.server.domain.volunteer.entity

/** 봉사 공고의 출처. [bit] 은 카드가 어느 출처에 실렸는지 모은 값(volunteer_programs.source_mask)의 자리 */
enum class VolunteerSource(val displayName: String, val bit: Int) {
    DUIT("듀잇", 1),
    V1365("1365 자원봉사포털", 2),
    VMS("VMS 사회복지자원봉사", 4);

    companion object {
        fun fromMask(mask: Int): List<VolunteerSource> = entries.filter { mask and it.bit != 0 }
    }
}
