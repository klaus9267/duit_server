package duit.server.domain.event.dto

import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import java.time.LocalDateTime

/**
 * 행사 생성/수정 요청의 일정 입력. 행사 기간과 모집 기간 모두 선택이지만, 행사 기간이 없으면 모집 마감이 행사의 끝이 된다.
 */
interface EventScheduleSource {
    val startAt: LocalDateTime?
    val endAt: LocalDateTime?
    val recruitmentStartAt: LocalDateTime?
    val recruitmentEndAt: LocalDateTime?
}

class DateRangeValidator : ConstraintValidator<ValidDateRange, EventScheduleSource> {

    override fun isValid(value: EventScheduleSource?, context: ConstraintValidatorContext): Boolean {
        val errors = value?.let(::scheduleErrors).orEmpty()
        if (errors.isEmpty()) return true

        context.disableDefaultConstraintViolation()
        errors.forEach { context.buildConstraintViolationWithTemplate(it).addConstraintViolation() }
        return false
    }

    // 비교하는 두 날짜 중 하나라도 없으면 그 규칙은 검사하지 않는다
    private fun scheduleErrors(schedule: EventScheduleSource): List<String> = with(schedule) {
        buildList {
            // 끝나는 시점이 하나도 없으면 행사가 끝나지 않고 계속 진행 중으로 남는다
            if (startAt == null && recruitmentEndAt == null) add("행사 기간이 없으면 모집 마감일은 필수입니다")
            if (startAt == null && endAt != null) add("행사 종료일만 입력할 수 없습니다. 행사 시작일을 함께 입력해 주세요")
            if (endAt before startAt) add("행사 종료일은 시작일 이후여야 합니다")
            if (recruitmentEndAt before recruitmentStartAt) add("모집 종료일은 모집 시작일 이후여야 합니다")
            if (recruitmentEndAt after startAt) add("모집 종료일은 행사 시작일 이전이어야 합니다")
            if (recruitmentStartAt notBefore startAt) add("모집 시작일은 행사 시작일 이전이어야 합니다")
            if (recruitmentStartAt after endAt) add("모집 시작일은 행사 종료일 이전이어야 합니다")
            if (recruitmentEndAt after endAt) add("모집 종료일은 행사 종료일 이전이어야 합니다")
        }
    }

    private infix fun LocalDateTime?.before(other: LocalDateTime?): Boolean =
        this != null && other != null && isBefore(other)

    private infix fun LocalDateTime?.after(other: LocalDateTime?): Boolean =
        this != null && other != null && isAfter(other)

    private infix fun LocalDateTime?.notBefore(other: LocalDateTime?): Boolean =
        this != null && other != null && !isBefore(other)
}
