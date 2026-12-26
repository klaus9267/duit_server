package duit.server.domain.job.entity

import java.time.LocalDateTime

enum class CloseType(val displayName: String) {
    /** 특정 마감일이 명시된 공고 */
    FIXED("마감일"),

    /** 채용 확정 시 즉시 마감 — expiresAt null */
    ON_HIRE("채용시"),

    /** 상시 채용 — expiresAt null */
    ONGOING("상시"),
    ;

    companion object {
        /** 접수마감일 원문([JobPosting.receiptCloseDt])에 들어 있는 말 */
        const val ON_HIRE_TEXT = "채용시까지"
        const val ONGOING_TEXT = "상시"

        /** 마감 시각도 위의 말도 없으면 마감을 모르는 공고라 null */
        fun of(expiresAt: LocalDateTime?, receiptCloseDt: String?): CloseType? = when {
            expiresAt != null -> FIXED
            receiptCloseDt == null -> null
            ON_HIRE_TEXT in receiptCloseDt -> ON_HIRE
            ONGOING_TEXT in receiptCloseDt -> ONGOING
            else -> null
        }
    }
}
