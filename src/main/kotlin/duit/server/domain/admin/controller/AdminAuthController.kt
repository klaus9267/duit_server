package duit.server.domain.admin.controller

import duit.server.application.security.ClientIpResolver
import duit.server.domain.admin.dto.AdminLoginRequest
import duit.server.domain.admin.dto.AdminLoginResponse
import duit.server.domain.admin.service.AdminAuthService
import duit.server.domain.auth.dto.LoginClient
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/admin/auth")
@Tag(name = "Admin Auth", description = "관리자 인증 API")
class AdminAuthController(
    private val adminAuthService: AdminAuthService,
    private val clientIpResolver: ClientIpResolver,
) {

    @PostMapping("/login")
    @Operation(summary = "관리자 로그인", description = "관리자 ID와 비밀번호로 로그인합니다")
    @ResponseStatus(HttpStatus.OK)
    fun login(
        @RequestBody @Valid request: AdminLoginRequest,
        httpRequest: HttpServletRequest
    ): AdminLoginResponse = adminAuthService.login(
        request.adminId,
        request.password,
        LoginClient(clientIpResolver.resolve(httpRequest), httpRequest.getHeader(HttpHeaders.USER_AGENT)),
    )
}
