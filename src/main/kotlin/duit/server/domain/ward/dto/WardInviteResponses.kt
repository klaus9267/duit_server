package duit.server.domain.ward.dto

import duit.server.domain.ward.entity.Ward
import duit.server.domain.ward.entity.WardPerson
import duit.server.domain.ward.entity.WardRosterRow
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime
import java.time.YearMonth

@Schema(description = "지금 열리는 초대")
data class WardInviteResponse(
    @field:Schema(description = "불러 주는 여섯 글자", example = "724K9P")
    val code: String,

    @field:Schema(description = "QR 과 링크에 쓰는 주소", example = "https://www.dutyit.net/w/3q2-7wAbCdEfGhIjKlMnOp")
    val url: String,

    @field:Schema(description = "이때까지 쓸 수 있다")
    val expiresAt: LocalDateTime,
) {
    companion object {
        fun from(ward: Ward, url: String) = WardInviteResponse(ward.invite.code, url, ward.invite.expiresAt)
    }
}

@Schema(description = "초대받은 병동. 들어가기 전이라 사람 수만 보인다")
data class WardPreviewResponse(
    @field:Schema(description = "들어갈 때 쓰는 값. 링크 주소의 마지막 부분과 같다")
    val token: String,

    @field:Schema(example = "가나대학교병원")
    val hospital: String,

    @field:Schema(example = "72병동")
    val name: String,

    @field:Schema(description = "함께 보고 있는 사람 수", example = "11")
    val memberCount: Int,

    @field:Schema(description = "로그인한 사람이 이미 들어가 있는 병동인지")
    val joined: Boolean,
) {
    companion object {
        fun from(ward: Ward, memberCount: Int, joined: Boolean) =
            WardPreviewResponse(ward.invite.token, ward.hospital, ward.name, memberCount, joined)
    }
}

@Schema(description = "내가 들어가 있는 병동인지. 남의 병동은 있어도 없는 병동과 똑같이 답한다")
data class WardLookupResponse(
    @field:Schema(description = "`joined` 와 같다")
    val exists: Boolean,

    @field:Schema(description = "내 병동을 함께 보고 있는 사람 수. 아니면 0", example = "14")
    val memberCount: Int,

    @field:Schema(description = "내가 이미 들어가 있는 병동인지")
    val joined: Boolean,
) {
    companion object {
        val ABSENT = WardLookupResponse(exists = false, memberCount = 0, joined = false)
    }
}

@Schema(description = "올라와 있는 근무표에서 내 이름을 찾은 결과")
data class WardNameResponse(
    @field:Schema(description = "근무표에 있는 이름인지")
    val found: Boolean,

    @field:Schema(description = "이미 다른 사람이 이 이름으로 들어와 있다. 들어갈 수 없으니 병동을 맡은 사람에게 알려야 한다")
    val taken: Boolean,

    @field:Schema(description = "들어가면 내 달력에 채워질 달과 근무 수")
    val months: List<WardNameMonthResponse>,
) {
    companion object {
        val NOT_FOUND = WardNameResponse(found = false, taken = false, months = emptyList())

        fun from(person: WardPerson, rows: List<WardRosterRow>) = WardNameResponse(
            found = true,
            taken = person.member != null,
            months = rows.map { WardNameMonthResponse(YearMonth.from(it.roster.monthStart), it.dutyCount) },
        )
    }
}

data class WardNameMonthResponse(
    @field:Schema(example = "2027-01")
    val month: YearMonth,

    @field:Schema(description = "근무가 적힌 날의 수", example = "31")
    val days: Int,
)
