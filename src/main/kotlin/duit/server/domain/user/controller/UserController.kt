package duit.server.domain.user.controller

import duit.server.application.common.RequireAdmin
import duit.server.application.common.RequireAuth
import duit.server.domain.common.dto.pagination.PageResponse
import duit.server.domain.user.dto.UpdateNicknameRequest
import duit.server.domain.user.dto.UpdateUserSettingsRequest
import duit.server.domain.user.dto.UserPaginationParam
import duit.server.domain.user.dto.UserResponse
import duit.server.domain.user.service.UserService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.HttpStatus
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.*

@RestController
@Validated
@RequestMapping("api/v1/users")
@Tag(name = "User", description = "사용자 관련 API")
class UserController(
    private val userService: UserService
) {

    @GetMapping
    @Operation(summary = "사용자 목록 조회 (관리자)", description = "모든 사용자를 페이징하여 조회합니다")
    @RequireAdmin
    @ResponseStatus(HttpStatus.OK)
    fun getAllUsers(
        @Valid @ParameterObject param: UserPaginationParam
    ): PageResponse<UserResponse> = userService.getAllUsers(param)

    @GetMapping("/check-nickname")
    @Operation(summary = "닉네임 중복 확인", description = "닉네임 사용 가능 여부를 확인합니다")
    @ResponseStatus(HttpStatus.OK)
    fun checkNicknameDuplicate(
        @Parameter(description = "확인할 닉네임", required = true)
        @RequestParam nickname: String
    ): Unit = userService.checkNicknameAvailable(nickname)

    @GetMapping("/me")
    @Operation(summary = "현재 사용자 정보 조회", description = "로그인한 사용자의 정보를 조회합니다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getCurrentUser(): UserResponse = userService.getCurrentUser()

    @PatchMapping("/nickname")
    @Operation(summary = "닉네임 수정", description = "현재 사용자의 닉네임을 수정합니다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateCurrentUserNickname(
        @Valid @RequestBody request: UpdateNicknameRequest
    ): UserResponse = userService.updateCurrentUserNickname(request)

    @PatchMapping("/device/{token}")
    @Operation(
        summary = "디바이스 토큰 등록",
        description = "푸시 알림을 위한 디바이스 토큰을 등록합니다. 한 사용자가 여러 기기를 등록할 수 있고(최대 10개, 넘으면 가장 오래전에 등록된 것부터 삭제) 알림은 모든 기기로 갑니다. " +
            "다른 계정에 등록된 토큰이면 현재 계정으로 옮깁니다. 앱 실행·로그인·토큰 갱신 때마다 호출해도 됩니다."
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun registerDeviceToken(
        @PathVariable
        @NotBlank(message = "유효한 디바이스 토큰이어야 합니다")
        @Pattern(
            regexp = "^(?!null$)\\S(?:.*\\S)?$",
            message = "유효한 디바이스 토큰이어야 합니다"
        )
        token: String
    ) = userService.registerDeviceToken(token)

    @DeleteMapping("/device/{token}")
    @Operation(summary = "디바이스 토큰 삭제", description = "로그아웃한 현재 기기의 디바이스 토큰을 삭제합니다")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteDeviceToken(
        @PathVariable
        @NotBlank(message = "유효한 디바이스 토큰이어야 합니다")
        @Pattern(
            regexp = "^(?!null$)\\S(?:.*\\S)?$",
            message = "유효한 디바이스 토큰이어야 합니다"
        )
        token: String
    ) = userService.deleteDeviceToken(token)

    @PatchMapping("/settings")
    @Operation(summary = "사용자 설정 수정", description = "알림 설정 및 캘린더 자동 추가 설정을 수정합니다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateUserSettings(
        @Valid @RequestBody request: UpdateUserSettingsRequest
    ): UserResponse = userService.updateUserSettings(request)

    @DeleteMapping
    @Operation(
        summary = "회원 탈퇴",
        description = "현재 사용자와 북마크·구독·알림 등 사용자가 가진 데이터를 모두 삭제하고, 로그인에 쓴 Firebase 계정도 삭제합니다. " +
            "이미 탈퇴한 사용자가 다시 불러도 204를 반환합니다."
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun withdraw() = userService.withdraw()
}