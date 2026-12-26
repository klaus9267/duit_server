package duit.server.domain.jobapplication.entity

import duit.server.domain.job.entity.SelectionDay
import duit.server.domain.job.entity.SelectionSchedule
import duit.server.domain.job.entity.SelectionStep
import duit.server.domain.sync.entity.SyncValue
import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import java.time.LocalDate

/**
 * 지원 일정에 적어 둔 것. 앱과 주고받는 값이기도 하다. 수험번호는 폰에만 둔다.
 *
 * 날짜마다 붙은 Manual 이 참이면 본인이 정한 것이라(날짜를 비운 것도) 공고가 바뀌어도 덮지 않는다. 거짓이면 공고에서 읽은 날짜를 따라간다
 */
@Embeddable
data class JobApplicationDetail(
    /** 지원한 날. 준비 중이면 null */
    val appliedOn: LocalDate? = null,

    val documentResultOn: LocalDate? = null,
    @Column(nullable = false)
    val documentResultManual: Boolean = false,

    val interviewOn: LocalDate? = null,
    /** 면접이 며칠에 걸치면 마지막 날 */
    val interviewUntil: LocalDate? = null,
    @Column(nullable = false)
    val interviewManual: Boolean = false,

    val finalResultOn: LocalDate? = null,
    @Column(nullable = false)
    val finalResultManual: Boolean = false,

    /** 발표날 아침과 면접 전날 저녁, 공고의 날짜가 바뀌었을 때 알린다 */
    @Column(nullable = false)
    val alarm: Boolean = true,
) : SyncValue {

    operator fun get(step: SelectionStep): SelectionDay? =
        SelectionSchedule(documentResultOn, interviewOn, interviewUntil, finalResultOn)[step]

    fun isManual(step: SelectionStep): Boolean = when (step) {
        SelectionStep.DOCUMENT_RESULT -> documentResultManual
        SelectionStep.INTERVIEW -> interviewManual
        SelectionStep.FINAL_RESULT -> finalResultManual
    }

    /** 공고에서 읽은 날로 바꾼다 */
    fun withPostingDay(step: SelectionStep, day: SelectionDay): JobApplicationDetail = when (step) {
        SelectionStep.DOCUMENT_RESULT -> copy(documentResultOn = day.on, documentResultManual = false)
        SelectionStep.INTERVIEW -> copy(interviewOn = day.on, interviewUntil = day.until, interviewManual = false)
        SelectionStep.FINAL_RESULT -> copy(finalResultOn = day.on, finalResultManual = false)
    }

    override fun requireValid() {
        require(listOfNotNull(appliedOn, documentResultOn, interviewOn, interviewUntil, finalResultOn).all { it.year in YEARS }) {
            "날짜는 ${YEARS.first}~${YEARS.last}년이어야 합니다"
        }
        val until = interviewUntil ?: return
        val on = interviewOn
        require(on != null && until > on && until <= on.plusDays(MAX_INTERVIEW_DAYS)) {
            "interviewUntil 은 interviewOn 보다 뒤이고 ${MAX_INTERVIEW_DAYS}일 안이어야 합니다"
        }
    }

    companion object {
        private val YEARS = 2000..2099
        private const val MAX_INTERVIEW_DAYS = 14L
    }
}
