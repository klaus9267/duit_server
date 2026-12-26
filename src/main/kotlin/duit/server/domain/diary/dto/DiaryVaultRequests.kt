package duit.server.domain.diary.dto

import duit.server.domain.diary.entity.DiaryVault
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.Pattern

@Schema(description = "잠근 일지 켜기")
data class DiaryTurnOnRequest(
    @field:Schema(description = "앱이 켤 때마다 새로 만드는 임의의 값 (UUID)", example = "0f8fad5b-d9cb-469f-a165-70867728950e")
    @field:Pattern(regexp = DiaryVault.ID_FORMAT, message = "vaultId 는 영문·숫자·-_ 16~36자여야 합니다")
    val vaultId: String,

    @field:Schema(description = "비밀번호로 감싼 일지 열쇠")
    @field:Valid
    val passwordKey: WrappedDiaryKeyDto,

    @field:Schema(description = "복구 코드로 감싼 일지 열쇠")
    @field:Valid
    val recoveryKey: WrappedDiaryKeyDto,
)

@Schema(description = "비밀번호 바꾸기, 복구 코드 새로 만들기. 바꾸는 것만 보낸다")
data class DiaryKeysRequest(
    @field:Schema(description = "지금 열어 둔 일지")
    val vaultId: String,

    @field:Schema(description = "이 기기가 받아 본 keyVersion", example = "1")
    val keyVersion: Int,

    @field:Schema(description = "새 비밀번호로 감싼 일지 열쇠. 그대로면 null", nullable = true)
    @field:Valid
    val passwordKey: WrappedDiaryKeyDto? = null,

    @field:Schema(description = "새 복구 코드로 감싼 일지 열쇠. 그대로면 null", nullable = true)
    @field:Valid
    val recoveryKey: WrappedDiaryKeyDto? = null,
)

@Schema(description = "이 기기에서 일지를 열었다")
data class DiaryOpenRequest(
    @field:Schema(description = "비밀번호나 복구 코드로 연 일지")
    val vaultId: String,
)
