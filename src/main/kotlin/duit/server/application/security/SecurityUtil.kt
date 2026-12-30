package duit.server.application.security

import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component

@Component
class SecurityUtil {

    /**
     * 현재 인증된 사용자의 ID 조회
     *
     * @return 현재 사용자 ID
     * @throws IllegalStateException 인증되지 않은 사용자인 경우
     */
    fun getCurrentUserId(): Long {
        val authentication = SecurityContextHolder.getContext().authentication
            ?: throw IllegalStateException("인증되지 않은 사용자입니다")

        return when (val principal = authentication.principal) {
            is Long -> principal
            is String -> principal.toLongOrNull()
                ?: throw IllegalStateException("유효하지 않은 사용자 정보입니다")

            is ServiceClient -> throw AccessDeniedException("사용자 로그인이 필요한 기능입니다")
            else -> throw IllegalStateException("인증되지 않은 사용자입니다")
        }
    }

    /**
     * 현재 인증된 사용자의 ID 조회 (인증되지 않은 경우 null 반환)
     *
     * @return 현재 사용자 ID 또는 null (비로그인 사용자)
     */
    fun getCurrentUserIdOrNull(): Long? {
        val authentication = SecurityContextHolder.getContext().authentication
            ?: return null

        return when (val principal = authentication.principal) {
            is Long -> principal
            is String -> principal.toLongOrNull()
            else -> null
        }
    }

    /** 지금 요청을 보낸 기기의 로그인 정보. 기기 정보를 보내지 않는 앱이거나 비로그인이면 null */
    fun getCurrentDeviceOrNull(): DeviceSession? =
        SecurityContextHolder.getContext().authentication?.details as? DeviceSession

    /**
     * 지금 요청을 보낸 기기의 로그인 정보. 기기마다 따로 다루는 기능에서 쓴다
     *
     * @throws IllegalStateException 기기 정보를 보내지 않는 앱으로 로그인했다 (409)
     */
    fun getCurrentDevice(): DeviceSession =
        checkNotNull(getCurrentDeviceOrNull()) { "기기 정보 없이 로그인한 상태입니다. 다시 로그인해 주세요." }
}
