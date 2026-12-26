package duit.server.domain.plus.dto

import duit.server.domain.plus.entity.PlusStore
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.FutureOrPresent
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.LocalDate

data class PlusPurchaseRequest(
    @field:Schema(description = "산 곳", example = "APPLE", allowableValues = ["APPLE", "GOOGLE"])
    val store: PlusStore,

    @field:Schema(
        description = "스토어가 구매마다 기기에 준 값. APPLE 은 StoreKit 2 의 서명된 거래(JWS), GOOGLE 은 구매 토큰. " +
            "Flutter 의 `verificationData.serverVerificationData` 를 그대로 보낸다",
    )
    @field:NotBlank
    @field:Size(max = 20_000)
    val verificationData: String,

    @field:Schema(description = "‘구독 복원’ 을 눌러서 보낸다. 다른 듀잇 계정에서 쓰던 구독이면 이 계정으로 옮긴다")
    val restore: Boolean = false,
)

data class PlusGiftRequest(
    @field:Schema(description = "이날까지 쓴다", example = "2027-03-31")
    @field:FutureOrPresent
    val until: LocalDate,
)
