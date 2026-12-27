package duit.server.domain.wake.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

/** 폰이 보낸 그대로 두었다가 태블릿에 준다. 서버는 무엇을 살폈는지 모르므로 새 버전 앱이 더한 것도 그대로 받는다 */
@Schema(description = "알람이 제대로 울릴 수 있는지 폰이 살핀 결과")
data class WakePhoneCheck(
    @field:Schema(description = "살핀 때 (epoch 밀리초)", example = "1798376400000")
    val checkedAt: Long,

    @field:Valid
    @field:Size(max = 12, message = "살핀 것은 {max}가지까지 보낼 수 있습니다")
    val items: List<WakePhoneCheckItem>,
)

data class WakePhoneCheckItem(
    @field:Pattern(regexp = "[A-Za-z0-9]{1,32}", message = "살핀 것의 이름은 영문·숫자 1~32자여야 합니다")
    @field:Schema(description = "무엇을 살폈는지. 앱이 정한다", example = "soundVolume")
    val name: String,

    @field:Schema(description = "알람이 울리는 데 괜찮은지")
    val ok: Boolean,

    @field:Schema(description = "함께 보여 줄 수 (배터리 퍼센트, 소리 크기, 지난 알람이 울린 시각 …)", example = "12", nullable = true)
    val value: Long? = null,

    @field:Schema(description = "가장 큰 수", example = "15", nullable = true)
    val max: Long? = null,
)
