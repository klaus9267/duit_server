package duit.server.domain.job.controller

import duit.server.domain.common.dto.pagination.CursorPageResponse
import duit.server.domain.job.dto.JobPostingCalendarRequest
import duit.server.domain.job.dto.JobPostingCalendarResponse
import duit.server.domain.job.dto.JobPostingCursorPaginationParam
import duit.server.domain.job.dto.JobPostingFilterParam
import duit.server.domain.job.dto.JobPostingResponse
import duit.server.domain.job.service.JobPostingService
import duit.server.domain.location.entity.LocationUsagePurpose
import duit.server.domain.location.service.LocationUsageService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/job-postings")
@Tag(name = "Job Posting", description = "채용공고 관련 API")
class JobPostingController(
    private val jobPostingService: JobPostingService,
    private val locationUsageService: LocationUsageService,
) {

    @GetMapping
    @Operation(
        summary = "채용공고 목록 조회",
        description = """
            커서 기반 페이지네이션으로 채용공고 목록을 조회합니다.

            **사용법:**
            1. 첫 페이지: cursor 없이 요청
            2. 다음 페이지: 응답의 pageInfo.nextCursor를 cursor 파라미터로 전달
            3. 마지막 페이지: pageInfo.hasNext = false

            **위치 조건 (latitude·longitude, radiusKm, field=DISTANCE):**
            - 근무지 좌표를 찾은 공고만 나오고, 응답에 거리(distanceKm)만 담습니다. 좌표는 담지 않습니다
            - 로그인한 상태로 위치 조건을 쓰면 위치정보 이용사실(사용자·일시·목적, 위치 값 제외)을 기록해 6개월 보존합니다

            **주의사항:**
            - 페이지 번호 점프는 지원하지 않습니다 (순차 탐색만 가능)
        """
    )
    @ResponseStatus(HttpStatus.OK)
    fun getJobPostings(@Valid @ParameterObject param: JobPostingCursorPaginationParam): CursorPageResponse<JobPostingResponse> {
        recordLocationUsage(param)
        return jobPostingService.getJobPostings(param)
    }

    @GetMapping("count")
    @Operation(
        summary = "조건에 맞는 채용공고 개수 조회",
        description = """
            목록 조회와 같은 조건을 받아 맞는 공고가 몇 건인지 숫자 하나로 줍니다.

            - 같은 조건으로 목록을 끝까지 넘겼을 때 나오는 공고 수와 같습니다
            - 정렬과 페이지(field, size, cursor)는 개수에 영향이 없어 받지 않습니다
            - bookmarked=true 를 로그인하지 않고 보내면 목록처럼 전체 공고에서 셉니다
            - 위치 조건(latitude·longitude, radiusKm)을 쓰면 근무지 좌표를 찾은 공고만 셉니다. 로그인한 상태면 목록과 똑같이 위치정보 이용사실을 기록합니다
        """
    )
    @ResponseStatus(HttpStatus.OK)
    fun getJobPostingCount(@Valid @ParameterObject param: JobPostingFilterParam): Long {
        recordLocationUsage(param)
        return jobPostingService.countJobPostings(param)
    }

    @GetMapping("calendar")
    @Operation(
        summary = "채용공고 달력 조회",
        description = """
            월별 달력에 그릴 채용공고를 조회합니다. 페이지네이션 없이 한 달 치를 모두 줍니다.

            - 등록일(postedAt)이나 마감일(expiresAt)이 그 달에 있는 공고를 포함합니다. 달력에는 두 날짜에 각각 표시합니다
            - 채용시까지·상시 공고는 마감일이 없어 등록일에만 표시합니다
            - 노출 조건은 목록과 같습니다 (활성 공고, 간호사 공고, 우선 출처와 겹치는 공고 숨김). 다만 마감이 지난 공고도 빼지 않습니다
            - bookmarked=false (기본값): 로그인하지 않아도 되고, 로그인하면 isBookmarked 가 채워집니다
            - bookmarked=true: 로그인 필요 (없으면 401). 북마크한 공고만 나오고 isBookmarked 는 모두 true
            - 등록일 순으로 정렬합니다
        """
    )
    @ResponseStatus(HttpStatus.OK)
    fun getCalendarJobPostings(@Valid @ParameterObject param: JobPostingCalendarRequest): List<JobPostingCalendarResponse> =
        jobPostingService.getCalendarJobPostings(param)

    @GetMapping("{jobPostingId}")
    @Operation(summary = "채용공고 상세 조회", description = "채용공고 상세 정보를 조회합니다.")
    @ResponseStatus(HttpStatus.OK)
    fun getJobPostingDetail(@PathVariable jobPostingId: Long) =
        jobPostingService.getJobPostingDetail(jobPostingId)

    // 위치정보법 제16조 제2항: 개인위치정보를 쓰기 전에 이용사실을 남긴다. 검색 트랜잭션과 따로 남겨 커넥션을 하나만 잡는다
    private fun recordLocationUsage(param: JobPostingFilterParam) {
        if (param.latitude != null) locationUsageService.recordCurrentUser(LocationUsagePurpose.JOB_POSTING_SEARCH)
    }
}
