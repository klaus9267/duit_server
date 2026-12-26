package duit.server.domain.deadline.dto

import duit.server.domain.job.entity.SelectionSchedule

/** 한 사용자가 지원한 공고 하나와 그 발표·면접 날짜. 날짜는 본인이 고쳤으면 고친 것이다 */
data class AppliedPosting(
    val userId: Long,
    val jobPostingId: Long,
    val schedule: SelectionSchedule,
)
