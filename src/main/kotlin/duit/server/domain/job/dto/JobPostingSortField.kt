package duit.server.domain.job.dto

enum class JobPostingSortField {
    CREATED_AT,
    EXPIRES_AT,
    SALARY,

    /** 기준 위치에서 가까운 순. latitude·longitude 가 필요하다 */
    DISTANCE,
}
