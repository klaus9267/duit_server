package duit.server.domain.plus.entity

/** 스토어가 알려 준 구독의 상태. 갱신을 껐어도 기간이 남았으면 [ACTIVE] 다 */
enum class PlusStatus(val givesPlus: Boolean) {
    ACTIVE(true),

    /** 결제하지 못했지만 스토어가 다시 해 보는 동안 쓰게 한다 */
    GRACE_PERIOD(true),

    /** 결제하지 못했거나 본인이 잠시 멈췄다. 다시 이어질 수 있다 */
    ON_HOLD(false),

    /** 기간이 지났거나 환불했다 */
    ENDED(false),
}
