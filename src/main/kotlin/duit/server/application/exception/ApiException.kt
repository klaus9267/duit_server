package duit.server.application.exception

import duit.server.application.common.ErrorCode

/**
 * 앱이 응답의 코드를 보고 다르게 움직이는 정해진 거절 (로그아웃한 기기, 한도, 점검). 서버 오류가 아니라서 알림을 보내지 않는다.
 * 메시지는 사용자에게 그대로 보인다.
 */
open class ApiException(
    val errorCode: ErrorCode,
    message: String? = null,
    /** 다시 시도해 볼 만한 때까지 남은 초 (모르면 null) */
    val retryAfterSeconds: Long? = null,
) : RuntimeException(message ?: errorCode.message)
