package duit.server.domain.assistant.entity

enum class AssistantTurnStatus(val isFinished: Boolean) {
    RUNNING(false),
    COMPLETED(true),

    /** 공급자·서버 오류로 답을 끝내지 못했다 (사용자는 다시 보낼 수 있다) */
    FAILED(true),

    /** 서버가 내려가 차례가 끊겼다 (오래 RUNNING 으로 남은 차례를 다음 요청이 정리한다) */
    INTERRUPTED(true),

    /** 사용자가 멈췄다 */
    CANCELLED(true),
}
