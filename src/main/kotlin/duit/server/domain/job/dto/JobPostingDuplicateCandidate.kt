package duit.server.domain.job.dto

import java.time.LocalDateTime

/** 출처 간 중복 판정에 필요한 공고 컬럼만 담는다. 동기화 중 공고 본문(TEXT 40여 개)을 읽지 않기 위한 조회 전용 값 */
data class JobPostingDuplicateCandidate(
    val id: Long,
    val title: String?,
    val companyName: String?,
    val postedAt: LocalDateTime,
    val expiresAt: LocalDateTime?,
    val duplicateOfId: Long? = null,
    /** 수집 출처가 같은 공고라고 알려 준 우선 출처 공고 ID */
    val duplicateHintIds: Set<Long> = emptySet(),
    /** 근무예정지 원문. 시도가 다르면 같은 공고로 보지 않는다 */
    val workRegion: String? = null,
)
