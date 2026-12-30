package duit.server.domain.assistant.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException

/** 비서가 질문을 받지 못하는 사정 (한도·점검·공급자 장애) */
class AssistantException(
    errorCode: ErrorCode,
    message: String? = null,
    retryAfterSeconds: Long? = null,
) : ApiException(errorCode, message, retryAfterSeconds)
