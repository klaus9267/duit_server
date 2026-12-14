package duit.server.domain.job.dto

import duit.server.domain.job.entity.Company
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "회사 목록 항목 (회사 찾기, 북마크한 회사)")
data class CompanySummaryResponse(
    @field:Schema(description = "회사 ID", example = "42")
    val id: Long,

    @field:Schema(description = "회사명", example = "한빛대학교병원")
    val corpNm: String?,

    @field:Schema(description = "업종명", example = "종합 병원")
    val indTpCdNm: String?,

    @field:Schema(description = "회사규모", example = "대기업")
    val busiSize: String?,

    @field:Schema(description = "회사주소", example = "서울특별시 종로구 대학로 101")
    val corpAddr: String?,

    @field:Schema(description = "지금 채용 목록에 보이는 이 회사 공고 수", example = "3")
    val activeJobPostingCount: Long,

    @field:Schema(description = "현재 사용자의 회사 북마크 여부 (비로그인 false)", example = "true")
    val isBookmarked: Boolean,
) {
    companion object {
        fun from(company: Company, activeJobPostingCount: Long, isBookmarked: Boolean) = CompanySummaryResponse(
            id = company.id!!,
            corpNm = company.corpNm,
            indTpCdNm = company.indTpCdNm,
            busiSize = company.busiSize,
            corpAddr = company.corpAddr,
            activeJobPostingCount = activeJobPostingCount,
            isBookmarked = isBookmarked,
        )
    }
}
