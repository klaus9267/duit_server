package duit.server.domain.volunteer.controller

import duit.server.domain.common.dto.pagination.CursorPageResponse
import duit.server.domain.volunteer.dto.VolunteerDetailResponse
import duit.server.domain.volunteer.dto.VolunteerFeedParam
import duit.server.domain.volunteer.dto.VolunteerOrganizationDetailResponse
import duit.server.domain.volunteer.dto.VolunteerOrganizationResponse
import duit.server.domain.volunteer.dto.VolunteerSummaryResponse
import duit.server.domain.volunteer.service.VolunteerQueryService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/volunteers")
@Tag(name = "Volunteer", description = "봉사 피드 — DU-IT 봉사 행사 + 1365 + VMS 를 중복 없이 모은 카드")
class VolunteerController(
    private val queryService: VolunteerQueryService,
) {
    @GetMapping
    @Operation(
        summary = "봉사 피드",
        description = """
DU-IT 봉사 행사, 1365, VMS 공고를 한 피드로 준다. 같은 봉사의 회차(매주 올라오는 공고)와 출처별 중복은 카드 하나로 묶는다.
로그인하지 않아도 되고, 로그인하면 isBookmarked 가 채워진다.

- 기본: 모집 중·예정, 간호 역량·병원·보건 현장·건강 캠페인, 마감 임박순
- 청소년만 받는 봉사와 관리자가 숨긴 카드는 나오지 않는다
- eligibility 로 내 자격(간호학생·간호사)으로 지원할 수 없는 봉사를 뺀다
- 커서 페이지: 응답의 pageInfo.nextCursor 를 다음 요청의 cursor 로 (정렬을 바꾸면 처음부터)

데이터는 서버가 1365·VMS 에서 주기적으로 모은 것이다 (1365 1시간, VMS 6시간). 이 요청은 외부를 부르지 않는다.
        """,
    )
    @ResponseStatus(HttpStatus.OK)
    fun getFeed(@Valid @ParameterObject param: VolunteerFeedParam): CursorPageResponse<VolunteerSummaryResponse> =
        queryService.getFeed(param)

    @GetMapping("{programId}")
    @Operation(
        summary = "봉사 상세",
        description = """
카드와 함께 모집 안내 본문, 자격 요건, 회차 목록(신청 링크), AI 정리, DU-IT 행사(있으면)를 준다.
회차에는 지난 회차도 있다 (기관의 모집 이력). 신청은 회차의 applyUrl(1365·VMS) 또는 event.uri(DU-IT 행사)로 한다.
마감한 카드도 볼 수 있다. 숨긴 카드는 404.
        """,
    )
    @ResponseStatus(HttpStatus.OK)
    fun getDetail(@PathVariable programId: Long): VolunteerDetailResponse = queryService.getDetail(programId)

    @GetMapping("organizations")
    @Operation(
        summary = "봉사 기관 검색",
        description = "기관 이름으로 찾는다 (기관 구독·기관 필터용). 검색어가 없으면 모집 중인 카드가 많은 기관부터.",
    )
    @ResponseStatus(HttpStatus.OK)
    fun searchOrganizations(
        @Parameter(description = "기관 이름 일부", example = "서울대")
        @RequestParam(required = false) keyword: String?,
        @Parameter(description = "개수 (1~50)", example = "20")
        @RequestParam(defaultValue = "20") size: Int,
    ): List<VolunteerOrganizationResponse> = queryService.searchOrganizations(keyword, size)

    @GetMapping("organizations/{organizationId}")
    @Operation(
        summary = "봉사 기관 상세",
        description = "기관과 기관의 카드(모집 중·예정 먼저, 지난 모집 포함 최대 50개). 로그인하면 이 기관 구독 ID(subscriptionId)를 준다.",
    )
    @ResponseStatus(HttpStatus.OK)
    fun getOrganization(@PathVariable organizationId: Long): VolunteerOrganizationDetailResponse =
        queryService.getOrganization(organizationId)
}
