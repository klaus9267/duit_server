package duit.server.domain.ward.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import java.time.LocalDateTime
import java.time.YearMonth

data class AdminWardResponse(
    @field:Schema(example = "7")
    val id: Long,

    @field:Schema(example = "가나대학교병원")
    val hospital: String,

    @field:Schema(example = "72병동")
    val name: String,

    @field:Schema(description = "들어온 사람 수", example = "12")
    val memberCount: Long,

    val createdAt: LocalDateTime,
)

data class WardOptOutRequest(
    @field:NotBlank(message = "이름을 적어 주세요")
    @field:Schema(description = "근무표에 적힌 온전한 이름. 저장하지 않는다", example = "임수아")
    val name: String,

    @field:Schema(description = "true 면 빼고, false 면 잘못 뺀 것을 되돌린다")
    val optedOut: Boolean,
)

data class WardOptOutResponse(
    val optedOut: Boolean,

    @field:Schema(description = "이 사람의 줄을 지운 달. 비어 있으면 올라온 근무표에 그 이름이 없었다", example = "[\"2027-01\"]")
    val removedMonths: List<YearMonth>,
)
