package duit.server.domain.device.dto

import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.entity.LoginDevice
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

@Schema(description = "로그인하는 기기")
data class LoginDeviceRequest(
    @field:Pattern(regexp = "^[A-Za-z0-9_-]{16,64}$", message = "기기 값은 영문·숫자·-·_ 16~64자여야 합니다")
    @field:Schema(
        description = "앱이 설치될 때 만들어 이 기기에만 저장하는 임의의 값 (UUID). 같은 값으로 로그인하면 같은 기기로 본다",
        example = "7f0b7c1e-6a57-4a0e-9a53-0d1c6f7f2b11",
    )
    val key: String,

    @field:Size(max = 200, message = "기기 이름이 너무 깁니다")
    @field:Schema(description = "기기 목록에 보일 이름. 40자가 넘으면 앞 40자만 쓴다", example = "iPhone 16")
    val name: String,

    @field:Schema(description = "기기 종류")
    val platform: DevicePlatform,

    @field:Size(max = 100, message = "앱 버전이 너무 깁니다")
    @field:Schema(description = "앱 버전", example = "1.8.0", nullable = true)
    val appVersion: String? = null,
) {
    /** 보여 주기만 하는 값이라 이상한 이름이 로그인을 막지 않게 다듬어 쓴다 */
    fun displayName(): String = name.tidied(LoginDevice.NAME_LENGTH).ifEmpty { UNNAMED }

    fun tidiedAppVersion(): String? = appVersion?.tidied(LoginDevice.APP_VERSION_LENGTH)?.ifEmpty { null }

    // 이모지가 반으로 잘리지 않게 글자(코드 포인트) 단위로 자른다
    private fun String.tidied(maxLength: Int): String {
        val visible = replace(WHITESPACE, " ").trim()
        if (visible.length <= maxLength) return visible
        val end = if (visible[maxLength - 1].isHighSurrogate()) maxLength - 1 else maxLength
        return visible.substring(0, end).trimEnd()
    }

    companion object {
        private const val UNNAMED = "이름 없는 기기"
        private val WHITESPACE = Regex("""[\p{Cc}\s]+""")
    }
}
