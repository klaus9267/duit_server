package duit.server.domain.friend.dto

import duit.server.domain.friend.repository.UserBlockRow
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Schema(description = "차단한 사람")
data class UserBlockResponse(
    @field:Schema(description = "차단 번호. 차단을 풀 때 쓴다", example = "3")
    val id: Long,

    @field:Schema(description = "차단한 사람의 이름", example = "윤수아")
    val name: String,

    val blockedAt: LocalDateTime,
) {
    companion object {
        fun from(row: UserBlockRow) = UserBlockResponse(row.id, row.name, row.blockedAt)
    }
}
