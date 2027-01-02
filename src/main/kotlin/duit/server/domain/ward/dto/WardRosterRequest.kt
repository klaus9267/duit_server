package duit.server.domain.ward.dto

import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.entity.DutyType
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.service.DefaultDutyTypes
import duit.server.domain.ward.service.WardNames
import duit.server.domain.ward.service.WardNames.Companion.normalized
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import java.time.YearMonth

@Schema(description = "폰이 사진에서 읽은 한 달 근무표. 사진은 보내지 않는다")
data class WardRosterRequest(
    @field:Size(max = MAX_TYPES, message = "근무 종류는 ${MAX_TYPES}개까지입니다")
    @field:Schema(description = "이 근무표의 글자가 뜻하는 근무. 고치지 않은 기본 종류(D, E, N, O …)는 빼도 된다")
    val types: List<WardRosterTypeRequest> = emptyList(),

    @field:NotEmpty(message = "근무표에 사람이 없습니다")
    @field:Size(max = MAX_ROWS, message = "근무표는 ${MAX_ROWS}명까지 올릴 수 있습니다")
    @field:Schema(description = "사람마다 한 줄 (근무표에 적힌 순서)")
    val rows: List<WardRosterRowRequest>,
) {
    /** 잘못된 줄은 이름 대신 몇 번째 줄인지로 알린다. 이름은 오류 메시지에도 남기지 않는다 */
    fun requireValid(month: YearMonth) {
        types.forEach { DutyType.requireValidId(it.id); it.toDetail().requireValid() }
        require(types.distinctBy { it.id }.size == types.size) { "types 의 id 가 겹칩니다" }

        val typeIds = types.mapTo(HashSet()) { it.id } + DefaultDutyTypes.ids
        rows.forEachIndexed { index, row ->
            WardNames.tidy(row.name)
            require(row.duties.size <= month.lengthOfMonth()) { "${index + 1}번째 줄의 근무가 그 달의 날보다 많습니다" }
            require(row.duties.all { it == null || it in typeIds }) { "${index + 1}번째 줄에 types 에 없는 근무가 있습니다" }
        }
        rows.withIndex().groupBy({ it.value.name.normalized() }, { it.index + 1 }).values.find { it.size > 1 }?.let { lines ->
            throw IllegalArgumentException("${lines.joinToString(", ")}번째 줄의 이름이 같습니다. 끝에 A, B 를 붙여 구분해 주세요")
        }
    }

    companion object {
        const val MAX_TYPES = 60
        const val MAX_ROWS = 200
    }
}

/** 수당이나 수면휴가 기준처럼 올린 사람에게만 맞는 것은 받지 않는다 */
data class WardRosterTypeRequest(
    @field:Schema(description = "올리는 사람이 쓰는 근무 종류의 ID", example = "D")
    val id: String,

    @field:Schema(description = "근무표에 적힌 글자", example = "D")
    val letter: String,

    @field:Schema(example = "데이")
    val name: String,

    val kind: DutyKind,

    @field:Schema(description = "시작 시각 (0시부터 센 분). 시간이 없는 종류면 null", example = "420", nullable = true)
    val startMinute: Int? = null,

    @field:Schema(description = "끝나는 시각. 시작보다 이르면 다음 날이다", example = "900", nullable = true)
    val endMinute: Int? = null,

    @field:Schema(description = "연차에서 빠지는 양. 하루 4, 반차 2, 반반차 1")
    val leaveQuarters: Int = 0,

    @field:Schema(description = "응급 오프")
    val emergencyOff: Boolean = false,
) {
    fun toDetail() = DutyTypeDetail(
        letter = letter,
        name = name,
        kind = kind,
        startMinute = startMinute,
        endMinute = endMinute,
        leaveQuarters = leaveQuarters,
        emergencyOff = emergencyOff,
    )
}

data class WardRosterRowRequest(
    @field:Schema(description = "근무표에 적힌 이름. 아직 들어오지 않은 사람은 가린 이름만 남기고 버리고, 무슨 휴가인지도 남기지 않는다", example = "강예린")
    val name: String,

    @field:Schema(description = "1일부터의 근무 종류 ID. 비어 있는 날은 null", example = "[\"D\", \"E\", null, \"O\"]")
    val duties: List<String?>,
)
