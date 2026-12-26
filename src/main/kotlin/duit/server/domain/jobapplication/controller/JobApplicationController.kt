package duit.server.domain.jobapplication.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.jobapplication.dto.AppliedJobPostingResponse
import duit.server.domain.jobapplication.service.JobApplicationService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/job-applications")
@Tag(name = "Job Application", description = "지원 일정. 단계와 날짜는 `/api/v1/sync` 의 jobApplications 로 맞춘다")
class JobApplicationController(
    private val jobApplicationService: JobApplicationService,
) {

    @GetMapping("/postings")
    @Operation(
        summary = "지원 일정에 있는 공고 보기",
        description = "기관 이름처럼 지원 일정에 저장하지 않는 것을 준다. 마감한 공고도 주고, 지워진 공고는 빠진다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getJobPostings(): List<AppliedJobPostingResponse> = jobApplicationService.getJobPostings()
}
