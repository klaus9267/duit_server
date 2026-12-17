package duit.server.application.security

import duit.server.application.common.RequireAdmin
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor

/**
 * @RequireAdmin 이 붙은 핸들러 메서드 호출 전에 관리자 권한을 검증한다 (AdminAccess).
 * API 키는 @RequireAdmin(allowApiKey = true) 인 곳에서만 통과한다.
 */
@Component
class AdminAuthorizationInterceptor(
    private val adminAccess: AdminAccess,
) : HandlerInterceptor {

    override fun preHandle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        handler: Any,
    ): Boolean {
        (handler as? HandlerMethod)
            ?.getMethodAnnotation(RequireAdmin::class.java)
            ?.let { adminAccess.check(allowApiKey = it.allowApiKey) }
        return true
    }
}
