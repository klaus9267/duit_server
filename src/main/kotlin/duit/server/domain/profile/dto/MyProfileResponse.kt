package duit.server.domain.profile.dto

import io.swagger.v3.oas.annotations.media.Schema

data class MyProfileResponse(
    @field:Schema(description = "친구와 병동 사람에게 보이는 이름", example = "강채린")
    val name: String,

    @field:Schema(description = "직접 정한 이름인지. false 면 아직 정하지 않아 닉네임이 보인다")
    val chosen: Boolean,
)
