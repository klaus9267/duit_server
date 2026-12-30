package duit.server.domain.duty.dto

import duit.server.domain.duty.entity.DutyLink
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "내 근무 링크")
data class DutyLinkResponse(
    @field:Schema(description = "보낼 주소. 링크를 열어 두지 않았으면 null", example = "https://www.dutyit.net/d/3q2-7wAbCdEfGhIjKlMnOp", nullable = true)
    val url: String?,

    @field:Schema(description = "지난 근무 숨기기")
    val hidesPast: Boolean,

    @field:Schema(description = "자는 시간 함께 보이기")
    val showsSleep: Boolean,
) {
    companion object {
        /** 처음 여는 링크는 지난 근무를 숨기고 자는 시간을 함께 보여 준다 */
        val CLOSED = DutyLinkResponse(url = null, hidesPast = true, showsSleep = true)

        fun from(link: DutyLink, url: String) = DutyLinkResponse(url, link.hidesPast, link.showsSleep)
    }
}
