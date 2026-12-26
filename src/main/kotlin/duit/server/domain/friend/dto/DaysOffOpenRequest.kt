package duit.server.domain.friend.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Pattern

data class DaysOffOpenRequest(
    @field:Pattern(regexp = "[A-Za-z0-9_-]{16,64}", message = "viewer 는 영문·숫자 16~64자여야 합니다")
    @field:Schema(
        description = "브라우저가 처음 열 때 만들어 저장해 두는 난수. 한 사람에게 보낸 링크를 다시 열 때 처음 연 브라우저인지 본다",
        example = "7Qm2c0r9XvLk4TzB",
    )
    val viewer: String,
)
