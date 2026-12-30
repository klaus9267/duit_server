package duit.server.domain.job.entity

/** 채용공고 경력 필터의 구간. 공고에는 받는 구간을 모두 [bit] 로 저장한다 (`job_postings.career_bits`) */
enum class JobCareer(val displayName: String) {
    /** 졸업을 앞두고 아직 면허가 없는 간호대생 */
    GRADUATE("예비 간호사"),

    /** 면허는 있고 아직 일해 보지 않은 간호사 */
    ENTRY("신규 간호사"),
    ONE_TO_THREE("경력 1~3년"),
    THREE_TO_FIVE("경력 3~5년"),
    FIVE_TO_TEN("경력 5~10년"),
    TEN_PLUS("경력 10년 이상"),
    ;

    /** 저장하는 값이라 순서를 바꾸거나 중간에 끼워 넣지 않는다 */
    val bit: Int get() = 1 shl ordinal

    companion object {
        fun bitsOf(careers: Collection<JobCareer>): Int = careers.fold(0) { bits, career -> bits or career.bit }
    }
}
