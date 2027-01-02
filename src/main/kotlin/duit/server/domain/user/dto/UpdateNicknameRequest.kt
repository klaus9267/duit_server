package duit.server.domain.user.dto

import duit.server.domain.user.entity.User
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class UpdateNicknameRequest(
    @field:NotBlank(message = "닉네임은 필수입니다")
    @field:Size(min = 2, max = User.MAX_NICKNAME_LENGTH, message = "닉네임은 2-20자 사이여야 합니다")
    val nickname: String
)
