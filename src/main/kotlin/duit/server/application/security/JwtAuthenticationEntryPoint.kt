package duit.server.application.security

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.application.common.ErrorCode
import duit.server.domain.common.dto.ErrorResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.MediaType
import org.springframework.security.core.AuthenticationException
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/**
 * JWT 인증 실패 시 처리하는 EntryPoint
 */
@Component
class JwtAuthenticationEntryPoint(
    private val objectMapper: ObjectMapper
) : AuthenticationEntryPoint {
    
    override fun commence(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authException: AuthenticationException
    ) {
        // 앱은 DEVICE_SIGNED_OUT 이면 스스로 다시 로그인하지 않고 로그인 화면을 보여 준다
        val signedOut = request.getAttribute(JwtAuthenticationFilter.DEVICE_SIGNED_OUT_ATTRIBUTE) == true
        val errorCode = if (signedOut) ErrorCode.DEVICE_SIGNED_OUT else ErrorCode.UNAUTHORIZED
        val errorResponse = ErrorResponse(
            code = errorCode.name,
            message = errorCode.message,
            fieldErrors = emptyList(),
            timestamp = LocalDateTime.now(),
            path = request.requestURI,
        )
        
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.status = HttpServletResponse.SC_UNAUTHORIZED
        response.characterEncoding = "UTF-8"
        
        response.writer.write(objectMapper.writeValueAsString(errorResponse))
    }
}
