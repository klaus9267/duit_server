package duit.server.domain.jobapplication.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.jobapplication.dto.AppliedJobPostingResponse
import duit.server.domain.jobapplication.repository.JobApplicationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class JobApplicationService(
    private val jobApplicationRepository: JobApplicationRepository,
    private val securityUtil: SecurityUtil,
) {

    fun getJobPostings(): List<AppliedJobPostingResponse> =
        jobApplicationRepository.findJobPostings(securityUtil.getCurrentUserId()).map(AppliedJobPostingResponse::from)
}
