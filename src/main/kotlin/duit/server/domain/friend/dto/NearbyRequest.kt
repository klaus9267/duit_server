package duit.server.domain.friend.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size

data class NearbyRequest(
    @field:Size(max = 100, message = "한 번에 100개까지 보낼 수 있습니다")
    @field:Schema(description = "폰이 블루투스로 받은 번호들. 아직 없으면 빈 목록", example = "[\"K7QX2MZA\"]")
    val codes: Set<String>,
)
