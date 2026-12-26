package duit.server.domain.duty.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable

/** 한 사람에게 보여 주는 것. 개인 일정, 메모, 연장근무는 누구에게도 보이지 않으므로 고르는 칸도 없다 */
@Embeddable
data class DutySharing(
    /** 근무 (데이, 이브닝, 나이트, 교육, 콜 …) */
    @Column(name = "shows_duty", nullable = false)
    val duty: Boolean = true,

    /** 쉬는 날 (오프와 휴가) */
    @Column(name = "shows_days_off", nullable = false)
    val daysOff: Boolean = true,

    /** 나이트 뒤 자는 시간 */
    @Column(name = "shows_sleep", nullable = false)
    val sleep: Boolean = false,

    /** 근무 중, 자는 중 같은 지금 상태 */
    @Column(name = "shows_status", nullable = false)
    val status: Boolean = false,
)
