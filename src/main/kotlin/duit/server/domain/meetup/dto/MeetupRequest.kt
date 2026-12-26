package duit.server.domain.meetup.dto

import duit.server.domain.meetup.entity.MeetupAnswer
import duit.server.domain.meetup.entity.MeetupPlan
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

data class MeetupRequest(
    @field:NotEmpty(message = "친구를 골라 주세요")
    @field:Size(max = MAX_GUESTS, message = "한 번에 ${MAX_GUESTS}명까지 물어볼 수 있습니다")
    @field:Schema(description = "이날 부르는 친구 전부. 그사이 친구가 아니게 된 번호는 건너뛴다", example = "[31, 32]")
    val friendIds: Set<Long>,

    @field:Schema(description = "false 면 볼지 물어보는 것(‘이날 볼 사람’), true 면 만나기로 적는 것(‘약속 잡기’)")
    val settled: Boolean,

    @field:Min(0) @field:Max(LAST_MINUTE)
    @field:Schema(description = "내가 이 시각부터 빈다 (0시부터 센 분). 아침부터 비면 보내지 않는다", example = "840", nullable = true)
    val freeFromMinute: Int? = null,

    @field:Min(0) @field:Max(LAST_MINUTE)
    @field:Schema(description = "내가 이 시각 전까지 빈다. 밤까지 비면 보내지 않는다", example = "1080", nullable = true)
    val freeUntilMinute: Int? = null,
) {
    fun toPlan(): MeetupPlan {
        require(freeFromMinute == null || freeUntilMinute == null || freeFromMinute < freeUntilMinute) {
            "freeUntilMinute 는 freeFromMinute 보다 뒤여야 합니다"
        }
        return MeetupPlan(settled, freeFromMinute, freeUntilMinute)
    }

    companion object {
        const val MAX_GUESTS = 100
        private const val LAST_MINUTE = 24 * 60L - 1
    }
}

data class MeetupAnswerRequest(
    @field:Schema(description = "YES = 좋아요, NO = 어려워요")
    val answer: MeetupAnswer,
)
