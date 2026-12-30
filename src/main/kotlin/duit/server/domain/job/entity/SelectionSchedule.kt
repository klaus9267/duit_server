package duit.server.domain.job.entity

import jakarta.persistence.Embeddable
import java.time.LocalDate

/** 지원한 뒤에 기다리는 날들. 차례대로 적는다 */
enum class SelectionStep(val label: String) {
    DOCUMENT_RESULT("서류 발표"),
    INTERVIEW("면접"),
    FINAL_RESULT("최종 발표"),
}

/** 한 단계의 날. 면접이 며칠에 걸치면 [until] 이 마지막 날이다 */
data class SelectionDay(val on: LocalDate, val until: LocalDate? = null) {
    val last: LocalDate get() = until ?: on
}

/** 발표와 면접 날짜. 모르는 날은 null */
@Embeddable
data class SelectionSchedule(
    val documentResultOn: LocalDate? = null,
    val interviewOn: LocalDate? = null,
    /** 하루면 null */
    val interviewUntil: LocalDate? = null,
    val finalResultOn: LocalDate? = null,
) {
    operator fun get(step: SelectionStep): SelectionDay? = when (step) {
        SelectionStep.DOCUMENT_RESULT -> documentResultOn?.let { SelectionDay(it) }
        SelectionStep.INTERVIEW -> interviewOn?.let { SelectionDay(it, interviewUntil) }
        SelectionStep.FINAL_RESULT -> finalResultOn?.let { SelectionDay(it) }
    }

    /** 모르는 날만 [other] 의 것으로 채운다 */
    fun orElse(other: SelectionSchedule?): SelectionSchedule = of { step -> this[step] ?: other?.get(step) }

    companion object {
        fun of(dayOf: (SelectionStep) -> SelectionDay?): SelectionSchedule {
            val interview = dayOf(SelectionStep.INTERVIEW)
            return SelectionSchedule(
                documentResultOn = dayOf(SelectionStep.DOCUMENT_RESULT)?.on,
                interviewOn = interview?.on,
                interviewUntil = interview?.until,
                finalResultOn = dayOf(SelectionStep.FINAL_RESULT)?.on,
            )
        }
    }
}
