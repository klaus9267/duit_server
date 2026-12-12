package duit.server.domain.job.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.common.dto.pagination.PageResponse
import duit.server.domain.job.dto.CompanyDetailResponse
import duit.server.domain.job.dto.CompanySearchParam
import duit.server.domain.job.dto.CompanySummaryResponse
import duit.server.domain.job.service.CompanyService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("api/v1/companies")
@Tag(name = "Company", description = "회사 정보 관련 API")
class CompanyController(
    private val companyService: CompanyService,
) {

    @GetMapping
    @Operation(
        summary = "회사 찾기",
        description = """
회사명으로 회사를 찾는다. 로그인 없이 호출할 수 있고, 로그인하면 isBookmarked 가 채워진다.

- keyword 없음: 지금 진행 중 공고가 있는 회사를 공고 많은 순으로
- keyword 있음: 이름에 키워드가 들어간 회사 (띄어쓰기·대소문자 무시). 이름이 정확히 같은 회사 → 키워드로 시작하는 회사 → 공고 많은 순.
  지금 공고가 없는 회사도 나온다 (북마크·새 공고 알림을 미리 걸 수 있게)

activeJobPostingCount 는 GET /api/v1/job-postings?companyId={id} 가 돌려주는 공고 수와 같은 기준이다.
        """,
    )
    @ResponseStatus(HttpStatus.OK)
    fun searchCompanies(@ParameterObject param: CompanySearchParam): PageResponse<CompanySummaryResponse> =
        companyService.searchCompanies(param)

    @GetMapping("bookmarked")
    @Operation(
        summary = "내가 북마크한 회사 목록 조회",
        description = "현재 로그인한 사용자가 북마크한 회사 목록을 최신 북마크 순으로 조회합니다. 회사마다 진행 중 공고 수를 함께 준다."
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getBookmarkedCompanies(): List<CompanySummaryResponse> = companyService.getBookmarkedCompanies()

    @GetMapping("{companyId}")
    @Operation(
        summary = "회사 상세 조회",
        description = """
회사 상세 정보를 조회합니다. 진행 중 공고 수와 북마크한 사용자 수를 함께 준다.
인증된 사용자가 호출하면 isBookmarked 와 subscriptionId (이 회사 새 공고 알림 구독) 가 채워집니다.
        """,
    )
    @ResponseStatus(HttpStatus.OK)
    fun getCompanyDetail(@PathVariable companyId: Long): CompanyDetailResponse =
        companyService.getCompanyDetail(companyId)
}
