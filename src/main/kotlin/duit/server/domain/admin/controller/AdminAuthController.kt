package duit.server.domain.admin.controller

import duit.server.application.security.ClientIpResolver
import duit.server.domain.admin.dto.AdminLoginRequest
import duit.server.domain.admin.dto.AdminLoginResponse
import duit.server.domain.admin.dto.AdminLoginVerifyRequest
import duit.server.domain.admin.dto.AdminLoginVerifyResponse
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
    @Operation(
        summary = "관리자 로그인",
        description = "관리자 ID와 비밀번호로 로그인합니다. 신뢰 기기(deviceToken)면 accessToken 을 바로 주고, " +
            "아니면 Discord 로 6자리 인증 코드를 보내고 verificationRequired=true 와 challengeToken 을 줍니다. " +
            "인증 코드는 /login/verify 로 확인합니다"
    )
    @ResponseStatus(HttpStatus.OK)
    fun login(
        @RequestBody @Valid request: AdminLoginRequest,
        httpRequest: HttpServletRequest
    ): AdminLoginResponse = adminAuthService.login(request.adminId, request.password, request.deviceToken, loginClient(httpRequest))

    @PostMapping("/login/verify")
    @Operation(
        summary = "관리자 로그인 인증 코드 확인",
        description = "로그인 응답의 challengeToken 과 Discord 로 받은 6자리 코드를 확인하고 관리자 토큰과 기기 토큰을 줍니다. " +
            "코드는 5분 동안 유효하고 5번 틀리면 처음부터 다시 로그인해야 합니다"
    )
    @ResponseStatus(HttpStatus.OK)
    fun verifyLoginCode(
        @RequestBody @Valid request: AdminLoginVerifyRequest,
        httpRequest: HttpServletRequest
    ): AdminLoginVerifyResponse = adminAuthService.verifyLoginCode(request.challengeToken, request.code, loginClient(httpRequest))

    private fun loginClient(httpRequest: HttpServletRequest) =
        LoginClient(clientIpResolver.resolve(httpRequest), httpRequest.getHeader(HttpHeaders.USER_AGENT))
}
