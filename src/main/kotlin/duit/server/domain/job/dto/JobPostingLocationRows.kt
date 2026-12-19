package duit.server.domain.job.dto

/** 위치를 다시 매핑해야 하는 공고의 근무지 원문 */
data class JobPostingAddressSource(val jobPostingId: Long, val workRegion: String)

/** 공고 좌표 (UTM-K, 미터). 서버 안에서 거리 계산에만 쓰고 응답으로 내보내지 않는다 */
data class JobPostingCoordinate(val jobPostingId: Long, val utmkX: Int, val utmkY: Int)
