package duit.server.domain.profile.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank

data class MyProfileRequest(
    @field:NotBlank(message = "이름을 적어 주세요")
    @field:Schema(description = "친구와 병동 사람에게 보일 이름. 다른 사람과 같아도 된다 (1~20자, 줄바꿈과 보이지 않는 글자는 지운다)", example = "강채린")
    val name: String,
)
