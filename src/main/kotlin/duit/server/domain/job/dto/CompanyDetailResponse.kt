package duit.server.domain.job.dto

import duit.server.domain.job.entity.Company
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

/** 회사 상세. [JobCompanyResponse] 의 필드를 모두 두고(이전 클라이언트 호환) 회사 화면에 필요한 값을 더한다 */
@Schema(description = "회사 상세 응답")
data class CompanyDetailResponse(
    @field:Schema(description = "회사 ID", example = "42")
    val id: Long,

    @field:Schema(description = "회사명", example = "한빛대학교병원")
    val corpNm: String?,

    @field:Schema(description = "대표자명", example = "홍길동")
    val reperNm: String?,

    @field:Schema(description = "근로자 수", example = "1200")
    val totPsncnt: Long?,

    @field:Schema(description = "자본금")
    val capitalAmt: Long?,

    @field:Schema(description = "연매출액")
    val yrSalesAmt: Long?,

    @field:Schema(description = "업종명")
    val indTpCdNm: String?,

    @field:Schema(description = "주요사업내용")
    val busiCont: String?,

    @field:Schema(description = "회사주소")
    val corpAddr: String?,

    @field:Schema(description = "회사 홈페이지 URL")
    val homePg: String?,

    @field:Schema(description = "회사규모")
    val busiSize: String?,

    @field:Schema(description = "현재 사용자의 회사 북마크 여부 (비로그인 false)", example = "false")
    val isBookmarked: Boolean,

    @field:Schema(description = "지금 채용 목록에 보이는 이 회사 공고 수", example = "3")
    val activeJobPostingCount: Long,

    @field:Schema(description = "이 회사를 북마크한 사용자 수", example = "12")
    val bookmarkCount: Long,

    @field:Schema(
        description = "현재 사용자의 이 회사 새 공고 알림 구독(JOB_COMPANY) ID. 구독하지 않았거나 비로그인이면 null. " +
            "알림을 끄려면 DELETE /api/v1/subscriptions/{subscriptionId}",
        example = "7",
        nullable = true,
    )
    val subscriptionId: Long?,

    @field:Schema(description = "생성 시각", example = "2026-04-16T10:00:00")
    val createdAt: LocalDateTime,

    @field:Schema(description = "수정 시각", example = "2026-04-16T10:30:00")
    val updatedAt: LocalDateTime,
) {
    companion object {
        fun from(
            company: Company,
            isBookmarked: Boolean,
            activeJobPostingCount: Long,
            bookmarkCount: Long,
            subscriptionId: Long?,
        ) = CompanyDetailResponse(
            id = company.id!!,
            corpNm = company.corpNm,
            reperNm = company.reperNm,
            totPsncnt = company.totPsncnt,
            capitalAmt = company.capitalAmt,
            yrSalesAmt = company.yrSalesAmt,
            indTpCdNm = company.indTpCdNm,
            busiCont = company.busiCont,
            corpAddr = company.corpAddr,
            homePg = company.homePg,
            busiSize = company.busiSize,
            isBookmarked = isBookmarked,
            activeJobPostingCount = activeJobPostingCount,
            bookmarkCount = bookmarkCount,
            subscriptionId = subscriptionId,
            createdAt = company.createdAt,
            updatedAt = company.updatedAt,
        )
    }
}
