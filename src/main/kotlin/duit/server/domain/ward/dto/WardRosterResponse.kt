package duit.server.domain.ward.dto

import duit.server.domain.duty.dto.SharedDutyResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

@Schema(description = "병동의 한 달 근무")
data class WardRosterResponse(
    @field:Schema(example = "2027-01")
    val month: YearMonth,

    @field:Schema(description = "근무표를 마지막으로 올린 때. 아직 올라오지 않았으면 null 이고, 들어온 사람이 달력에 적은 근무만 보인다", nullable = true)
    val uploadedAt: LocalDateTime?,

    @field:Schema(description = "올린 사람. 병동에서 나갔으면 null", example = "강예린", nullable = true)
    val uploaderName: String?,

    @field:Schema(description = "나, 들어온 사람, 아직 들어오지 않은 사람 순서")
    val people: List<WardRosterPersonResponse>,

    @field:Schema(description = "내 달력이 근무표와 다른 날. 내가 따로 고친 날이라 근무표가 바뀌어도 그대로 둔다")
    val differences: List<WardRosterDifferenceResponse>,
)

data class WardRosterPersonResponse(
    @field:Schema(description = "병동 사람 번호. 아직 들어오지 않은 사람이면 null", example = "13", nullable = true)
    val memberId: Long?,

    @field:Schema(description = "아직 들어오지 않은 사람은 가린 이름이다", example = "임○아")
    val name: String,

    @field:Schema(description = "올라온 근무표에 있는 사람인지")
    val inRoster: Boolean,

    @field:Schema(description = "근무마다 묶은 날짜. 들어온 사람은 자기 달력의 근무가, 들어오지 않은 사람은 근무표의 근무가 보인다. 휴가는 이름 없이 휴가로만 보인다")
    val duties: List<SharedDutyResponse>,

    @field:Schema(description = "`duties` 가운데 다른 병동 근무표가 채운 근무의 날 (날짜순). 이 병동에서 일하는 날이 아니다. 이 병동의 근무표가 없는 달에는 비어 있다")
    val elsewhere: List<LocalDate>,
)

data class WardRosterDifferenceResponse(
    val date: LocalDate,

    @field:Schema(description = "근무표에 적힌 근무. 내가 쓰는 근무 종류의 ID 라 그대로 달력에 적으면 된다", example = "E")
    val typeId: String,
)
