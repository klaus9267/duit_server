package duit.server.domain.assistant.service

import duit.server.application.common.ErrorCode

/**
 * 비서가 질문을 받지 못하는 사정 (한도·점검·공급자 장애). 서버 오류가 아니라 정해진 거절이라 알림을 보내지 않는다.
 * 메시지는 사용자에게 그대로 보인다.
 */
class AssistantException(
    val errorCode: ErrorCode,
    message: String? = null,
    /** 다시 시도해 볼 만한 때까지 남은 초 (모르면 null) */
    val retryAfterSeconds: Long? = null,
) : RuntimeException(message ?: errorCode.message)
