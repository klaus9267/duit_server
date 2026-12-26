package duit.server.domain.diary.dto

import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.diary.entity.DiaryVault
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "켜 둔 잠근 일지. 폰이 비밀번호로 여는 데 쓰는 값이다")
data class DiaryVaultResponse(
    @field:Schema(description = "일지의 ID. 껐다 다시 켜면 달라진다", example = "0f8fad5b-d9cb-469f-a165-70867728950e")
    val vaultId: String,

    @field:Schema(description = "감싼 열쇠를 몇 번째 바꾼 것인지. 비밀번호를 바꿀 때 함께 보낸다", example = "1")
    val keyVersion: Int,

    @field:Schema(description = "비밀번호로 감싼 일지 열쇠")
    val passwordKey: WrappedDiaryKeyDto,

    @field:Schema(description = "복구 코드로 감싼 일지 열쇠")
    val recoveryKey: WrappedDiaryKeyDto,

    @field:Schema(description = "저장된 장 수. 지운 장은 세지 않는다", example = "128")
    val entryCount: Long,

    @field:Schema(description = "마지막으로 장을 저장한 시각 (epoch 밀리초). 아직 없으면 null", example = "1798300800000", nullable = true)
    val lastSavedAt: Long?,

    @field:Schema(description = "이 기기에서 열려 있는지. false 면 비밀번호를 넣어야 열린다")
    val open: Boolean,
) {
    companion object {
        fun from(vault: DiaryVault, entryCount: Long, open: Boolean) = DiaryVaultResponse(
            vaultId = vault.vaultId,
            keyVersion = vault.keyVersion,
            passwordKey = WrappedDiaryKeyDto.from(vault.passwordKey),
            recoveryKey = WrappedDiaryKeyDto.from(vault.recoveryKey),
            entryCount = entryCount,
            lastSavedAt = vault.lastSavedAt?.toEpochMillis(),
            open = open,
        )
    }
}
