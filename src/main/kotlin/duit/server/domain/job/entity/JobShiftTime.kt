package duit.server.domain.job.entity

/**
 * 듀티표의 근무 (D·E·N).
 *
 * 공고에는 "이 근무만 골랐을 때 일할 수 있는 자리가 있는가" 를 고르는 경우마다 비트 하나로 저장한다 (`job_postings.shift_bits`).
 * 고른 근무의 묶음(D=1, E=2, N=4 의 합, 1~7)이 비트 번호다. 3교대와 상근을 함께 뽑는 공고처럼 자리가 여럿이어도 컬럼 하나로 거른다.
 */
enum class JobShiftTime(val displayName: String) {
    DAY("데이"),
    EVENING("이브닝"),
    NIGHT("나이트"),
    ;

    companion object {
        /** 고른 근무의 묶음에 해당하는 비트 */
        fun choiceBit(chosen: Collection<JobShiftTime>): Int = 1 shl maskOf(chosen)

        /** 자리마다의 근무 [jobs] 로, 고르는 경우마다 맞는 자리가 있는지를 비트로 만든다. 근무를 알 수 없으면 0 */
        fun bitsOf(jobs: Collection<Set<JobShiftTime>>): Int {
            val masks = jobs.map(::maskOf)
            return (1..ALL).fold(0) { bits, chosen ->
                if (masks.any { it and chosen == it }) bits or (1 shl chosen) else bits
            }
        }

        private fun maskOf(times: Collection<JobShiftTime>): Int = times.fold(0) { mask, time -> mask or (1 shl time.ordinal) }

        private const val ALL = 0b111
    }
}
