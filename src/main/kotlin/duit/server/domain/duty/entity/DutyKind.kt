package duit.server.domain.duty.entity

/** 근무 종류가 뜻하는 것. 글자와 시간은 병동마다 달라도 이 뜻으로 색과 통계, 친구에게 보이는 상태를 정한다 */
enum class DutyKind {
    DAY,
    EVENING,
    NIGHT,

    /** 교육, 회의 */
    EDUCATION,
    OFF,

    /** 연차에서 빠질 수 있는 휴가 */
    LEAVE,

    /** 집에서 기다리는 온콜 */
    CALL,

    /** 옮겨 온 달력에서 뜻을 모르는 글자 */
    UNKNOWN;

    /** 쉬는 날. 반차처럼 하루의 일부만 쉬는 휴가도 들어간다 */
    val isOff: Boolean get() = this == OFF || this == LEAVE

    /** 병동에 나가서 하는 근무 */
    val isShift: Boolean get() = this == DAY || this == EVENING || this == NIGHT || this == EDUCATION
}
