package duit.server.domain.event.dto

import duit.server.domain.event.entity.EventType
import jakarta.validation.Validation
import jakarta.validation.Validator
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("행사 일정 검증 (@ValidDateRange)")
class DateRangeValidatorTest {

    private val validator: Validator = Validation.buildDefaultValidatorFactory().validator
    private val base = LocalDateTime.of(2026, 12, 1, 10, 0)

    private fun createRequest(
        startAt: LocalDateTime? = null,
        endAt: LocalDateTime? = null,
        recruitmentStartAt: LocalDateTime? = null,
        recruitmentEndAt: LocalDateTime? = null,
    ) = EventCreateRequest(
        title = "간호 공모전",
        startAt = startAt,
        endAt = endAt,
        recruitmentStartAt = recruitmentStartAt,
        recruitmentEndAt = recruitmentEndAt,
        uri = "https://example.com/contest",
        eventType = EventType.CONTEST,
        hostName = "대한간호협회",
    )

    private fun updateRequest(
        startAt: LocalDateTime? = null,
        endAt: LocalDateTime? = null,
        recruitmentStartAt: LocalDateTime? = null,
        recruitmentEndAt: LocalDateTime? = null,
    ) = EventUpdateRequest(
        title = "간호 공모전",
        startAt = startAt,
        endAt = endAt,
        recruitmentStartAt = recruitmentStartAt,
        recruitmentEndAt = recruitmentEndAt,
        uri = "https://example.com/contest",
        eventType = EventType.CONTEST,
        hostName = "대한간호협회",
    )

    private fun errorsOf(request: Any): Set<String> = validator.validate(request).map { it.message }.toSet()

    @Nested
    @DisplayName("행사 기간이 없는 행사")
    inner class NoEventPeriod {

        @Test
        fun `모집 마감만 있으면 통과한다`() {
            assertThat(errorsOf(createRequest(recruitmentEndAt = base))).isEmpty()
        }

        @Test
        fun `모집 시작과 마감이 있으면 통과한다`() {
            assertThat(errorsOf(createRequest(recruitmentStartAt = base.minusDays(10), recruitmentEndAt = base))).isEmpty()
        }

        @Test
        fun `모집 마감이 없으면 거절한다`() {
            assertThat(errorsOf(createRequest(recruitmentStartAt = base)))
                .containsExactly("행사 기간이 없으면 모집 마감일은 필수입니다")
            assertThat(errorsOf(createRequest())).containsExactly("행사 기간이 없으면 모집 마감일은 필수입니다")
        }

        @Test
        fun `행사 종료일만 있으면 거절한다`() {
            assertThat(errorsOf(createRequest(endAt = base.plusDays(3), recruitmentEndAt = base)))
                .containsExactly("행사 종료일만 입력할 수 없습니다. 행사 시작일을 함께 입력해 주세요")
        }

        @Test
        fun `모집 마감이 모집 시작보다 이르면 거절한다`() {
            assertThat(errorsOf(createRequest(recruitmentStartAt = base, recruitmentEndAt = base.minusDays(1))))
                .containsExactly("모집 종료일은 모집 시작일 이후여야 합니다")
        }

        @Test
        fun `수정 요청도 같은 규칙을 따른다`() {
            assertThat(errorsOf(updateRequest(recruitmentEndAt = base))).isEmpty()
            assertThat(errorsOf(updateRequest(recruitmentStartAt = base)))
                .containsExactly("행사 기간이 없으면 모집 마감일은 필수입니다")
        }
    }

    @Nested
    @DisplayName("행사 기간이 있는 행사 (기존 규칙)")
    inner class WithEventPeriod {

        @Test
        fun `행사 시작일만 있어도 통과한다`() {
            assertThat(errorsOf(createRequest(startAt = base))).isEmpty()
        }

        @Test
        fun `모집이 행사 전에 끝나면 통과한다`() {
            val request = createRequest(
                startAt = base,
                endAt = base.plusDays(1),
                recruitmentStartAt = base.minusDays(10),
                recruitmentEndAt = base,
            )
            assertThat(errorsOf(request)).isEmpty()
        }

        @Test
        fun `날짜 순서가 틀리면 규칙마다 거절 사유를 모두 돌려준다`() {
            assertThat(errorsOf(createRequest(startAt = base, endAt = base.minusDays(1))))
                .containsExactly("행사 종료일은 시작일 이후여야 합니다")
            assertThat(errorsOf(createRequest(startAt = base, recruitmentEndAt = base.plusMinutes(1))))
                .containsExactly("모집 종료일은 행사 시작일 이전이어야 합니다")
            assertThat(errorsOf(createRequest(startAt = base, recruitmentStartAt = base)))
                .containsExactly("모집 시작일은 행사 시작일 이전이어야 합니다")
            assertThat(errorsOf(updateRequest(startAt = base, endAt = base.plusDays(1), recruitmentStartAt = base.plusDays(2))))
                .containsExactlyInAnyOrder("모집 시작일은 행사 시작일 이전이어야 합니다", "모집 시작일은 행사 종료일 이전이어야 합니다")
            assertThat(errorsOf(updateRequest(startAt = base, endAt = base.plusDays(1), recruitmentEndAt = base.plusDays(2))))
                .containsExactlyInAnyOrder("모집 종료일은 행사 시작일 이전이어야 합니다", "모집 종료일은 행사 종료일 이전이어야 합니다")
        }
    }
}
