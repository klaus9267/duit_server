package duit.server.domain.duty.entity

/** 근무표로 셈한 지금 상태. 근무표를 보여 주지 않는 사람에게도 이것만 따로 보여 줄 수 있다 */
enum class DutyStatus {
    BEFORE_WORK,
    WORKING,

    /** 집에서 기다리는 온콜 시간 */
    ON_CALL,

    AFTER_WORK,

    /** 나이트를 마치고 자는 시간 */
    SLEEPING,

    DAY_OFF,

    /** 근무표가 없거나 시각을 모르는 근무 */
    UNKNOWN,
}
