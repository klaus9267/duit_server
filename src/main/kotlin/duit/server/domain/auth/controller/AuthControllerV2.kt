package duit.server.domain.auth.controller

import duit.server.domain.auth.dto.SocialLoginRequest
import duit.server.domain.auth.dto.SocialLoginResponse
import duit.server.domain.auth.service.AuthService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v2/auth")
@Tag(name = "Auth V2", description = "기기별 로그인")
class AuthControllerV2(
    private val authService: AuthService,
) {

    @PostMapping("/social")
    @Operation(
        summary = "소셜 로그인 (기기별)",
        description = """Firebase ID 토큰으로 로그인하거나 가입한다. 기기를 함께 기록해 기기 목록에 보이고, 다른 기기에서 로그아웃시킬 수 있다.

- 401 이면 로그인이 정말 끝난 것이다. 앱은 사람에게 다시 로그인해 달라고 한다
  - `LOGIN_EXPIRED`: ID 토큰이 만료됐거나 잘못됐다
  - `DEVICE_SIGNED_OUT`: 이 기기를 다른 기기에서 로그아웃시켰다. 저장해 둔 소셜 로그인으로는 들어올 수 없다
- 5xx 나 응답 없음은 로그인이 끝난 것이 아니다. 저장된 것을 그대로 보여 주고 나중에 다시 시도한다""",
    )
    @ResponseStatus(HttpStatus.OK)
    fun socialLogin(@Valid @RequestBody request: SocialLoginRequest): SocialLoginResponse = authService.socialLogin(request)
}
