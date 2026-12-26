package duit.server.domain.job.dto

import duit.server.domain.job.entity.CloseType
import java.time.LocalDate

/** 동기화로 마감이나 지원 자격이 바뀐 진행 중 공고 */
data class JobPostingChange(
    val jobPostingId: Long,
    /** 마감이 바뀌지 않았으면 null */
    val deadline: JobDeadlineChange?,
    val requirementsChanged: Boolean,
)

data class JobDeadlineChange(val before: JobDeadline, val after: JobDeadline)

/** 접수를 언제 마감하는지. [date] 는 정해진 날일 때만 있다 */
data class JobDeadline(val closeType: CloseType, val date: LocalDate?)
