package duit.server.domain.deadline.service

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.deadline.dto.AppliedPosting
import duit.server.domain.deadline.dto.BookmarkedDeadline
import duit.server.domain.deadline.dto.DeadlineTarget
import duit.server.domain.deadline.dto.isDeadlinePassed
import duit.server.domain.deadline.entity.DeadlineAlarmPreference
import duit.server.domain.job.entity.SelectionDay
import duit.server.domain.job.entity.SelectionSchedule
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@DisplayName("DeadlineAlarmRules - 마감 알림을 언제 보낼지")
class DeadlineAlarmRulesTest {

    private val closingDay = LocalDate.of(2027, 1, 10)

    private fun bookmark(
        closesAt: LocalDateTime? = null,
        opensAt: LocalDateTime? = null,
        daysBefore: Set<Int> = DeadlineAlarmPreference.DAYS_BEFORE.toSet(),
        hour: Int = 9,
        applicationStart: Boolean = true,
        bookmarkedAt: LocalDateTime? = closingDay.minusDays(30).atTime(10, 0),
        userId: Long = 1L,
        target: DeadlineTarget = DeadlineTarget(AlarmTargetType.JOB_POSTING, 10L),
        original: DeadlineTarget = target,
        priority: Int = 0,
    ) = BookmarkedDeadline(
        userId = userId,
        target = target,
        original = original,
        priority = priority,
        closesAt = closesAt,
        opensAt = opensAt,
        bookmarkedAt = bookmarkedAt,
        preference = DeadlineAlarmPreference(daysBefore, hour, applicationStart, postingChanged = true),
    )

    private fun closingAlarms(vararg bookmarks: BookmarkedDeadline) = DeadlineAlarmRules.plan(bookmarks.toList(), emptyList())

    private fun openingAlarms(vararg bookmarks: BookmarkedDeadline) = DeadlineAlarmRules.plan(emptyList(), bookmarks.toList())

    @Nested
    @DisplayName("마감 며칠 전")
    inner class Closing {

        @ParameterizedTest(name = "{0}일 전, {1}시, 마감 시각 {2}")
        @CsvSource(
            "7, 9, 00:00", "7, 12, 00:00", "7, 20, 00:00", "7, 9, 09:30", "7, 12, 18:00", "7, 20, 06:00",
            "3, 9, 00:00", "3, 12, 00:00", "3, 20, 00:00", "3, 9, 09:30", "3, 12, 18:00", "3, 20, 06:00",
            "1, 9, 00:00", "1, 12, 00:00", "1, 20, 00:00", "1, 9, 09:30", "1, 12, 18:00", "1, 20, 06:00",
        )
        fun `하루 넘게 남았으면 마감 시각과 상관없이 고른 시각에 알린다`(daysBefore: Int, hour: Int, closingTime: LocalTime) {
            val alarm = closingAlarms(bookmark(closesAt = closingDay.atTime(closingTime), daysBefore = setOf(daysBefore), hour = hour)).single()

            assertThat(alarm.at).isEqualTo(closingDay.minusDays(daysBefore.toLong()).atTime(hour, 0))
            assertThat(alarm.daysBefore).isEqualTo(daysBefore)
            assertThat(alarm.kind).isEqualTo(DeadlineAlarmKind.DEADLINE)
        }

        @ParameterizedTest(name = "마감 {0}, {1}시 알림 → {2}")
        @CsvSource(
            // 0시는 날짜만 아는 마감이라 그날 하루 종일로 본다
            "00:00, 9, true", "00:00, 12, true", "00:00, 20, true",
            // 마감 시각과 같은 시이거나 더 늦은 알림은 소용이 없다
            "08:59, 9, false", "09:00, 9, false", "09:30, 9, false", "09:59, 9, false", "10:00, 9, true", "18:00, 9, true",
            "09:30, 12, false", "12:00, 12, false", "12:59, 12, false", "13:00, 12, true",
            "18:00, 20, false", "20:30, 20, false", "21:00, 20, true", "23:59, 20, true",
            "00:01, 9, false",
        )
        fun `마감 당일은 고른 시각에 한 시간 이상 남아 있을 때만 알린다`(closingTime: LocalTime, hour: Int, expected: Boolean) {
            val alarms = closingAlarms(bookmark(closesAt = closingDay.atTime(closingTime), daysBefore = setOf(0), hour = hour))

            assertThat(alarms.map { it.at }).isEqualTo(if (expected) listOf(closingDay.atTime(hour, 0)) else emptyList<LocalDateTime>())
        }

        @Test
        fun `고른 날마다 한 번씩 알리고, 하나도 고르지 않았으면 알리지 않는다`() {
            val closesAt = closingDay.atStartOfDay()

            assertThat(closingAlarms(bookmark(closesAt = closesAt, daysBefore = setOf(7, 1), hour = 20)).map { it.at })
                .containsExactlyInAnyOrder(closingDay.minusDays(7).atTime(20, 0), closingDay.minusDays(1).atTime(20, 0))
            assertThat(closingAlarms(bookmark(closesAt = closesAt, daysBefore = emptySet()))).isEmpty()
        }

        @Test
        fun `기본값은 3일 전과 하루 전 아침 9시다`() {
            val alarms = closingAlarms(bookmark(closesAt = closingDay.atTime(18, 0)).copy(preference = DeadlineAlarmPreference.DEFAULT))

            assertThat(alarms.map { it.at })
                .containsExactlyInAnyOrder(closingDay.minusDays(3).atTime(9, 0), closingDay.minusDays(1).atTime(9, 0))
        }

        @Test
        fun `마감을 모르면 알리지 않는다`() {
            assertThat(closingAlarms(bookmark(closesAt = null))).isEmpty()
        }
    }

    @Nested
    @DisplayName("접수 시작")
    inner class Opening {

        @ParameterizedTest(name = "{0} 에 열면 그날 9시")
        @CsvSource("00:00", "06:00", "09:00", "14:00", "23:00")
        fun `고른 시각과 상관없이 여는 날 아침 9시에 알린다`(openingTime: LocalTime) {
            val alarm = openingAlarms(bookmark(opensAt = closingDay.atTime(openingTime), hour = 20, daysBefore = emptySet())).single()

            assertThat(alarm.at).isEqualTo(closingDay.atTime(9, 0))
            assertThat(alarm.kind).isEqualTo(DeadlineAlarmKind.APPLICATION_START)
            assertThat(alarm.daysBefore).isNull()
        }

        @Test
        fun `이미 연 뒤에 북마크했으면 알리지 않는다`() {
            val opensAt = closingDay.atTime(6, 0)

            assertThat(openingAlarms(bookmark(opensAt = opensAt, bookmarkedAt = closingDay.atTime(5, 59)))).hasSize(1)
            assertThat(openingAlarms(bookmark(opensAt = opensAt, bookmarkedAt = closingDay.atTime(6, 0)))).isEmpty()
            assertThat(openingAlarms(bookmark(opensAt = opensAt, bookmarkedAt = closingDay.atTime(8, 0)))).isEmpty()
            // 날짜만 알면 그날 0시에 열었다고 본다
            assertThat(openingAlarms(bookmark(opensAt = closingDay.atStartOfDay(), bookmarkedAt = closingDay.atTime(0, 1)))).isEmpty()
        }

        @Test
        fun `북마크한 때를 남기지 않은 예전 북마크는 알린다`() {
            assertThat(openingAlarms(bookmark(opensAt = closingDay.atTime(6, 0), bookmarkedAt = null))).hasSize(1)
        }

        @Test
        fun `접수 시작 알림을 껐거나 여는 날을 모르면 알리지 않는다`() {
            assertThat(openingAlarms(bookmark(opensAt = closingDay.atTime(14, 0), applicationStart = false))).isEmpty()
            assertThat(openingAlarms(bookmark(opensAt = null))).isEmpty()
        }
    }

    @Nested
    @DisplayName("같은 공고를 여러 출처에서 북마크")
    inner class Copies {

        private val work24 = DeadlineTarget(AlarmTargetType.JOB_POSTING, 10L)
        private val alio = DeadlineTarget(AlarmTargetType.JOB_POSTING, 20L)
        private val hospital = DeadlineTarget(AlarmTargetType.JOB_POSTING, 5L)

        @Test
        fun `우선 출처의 날짜로 한 번만 알린다`() {
            val alarms = closingAlarms(
                bookmark(target = hospital, original = work24, priority = 2, closesAt = closingDay.plusDays(2).atStartOfDay(), daysBefore = setOf(3)),
                bookmark(target = work24, priority = 0, closesAt = closingDay.atStartOfDay(), daysBefore = setOf(3)),
                bookmark(target = alio, original = work24, priority = 1, closesAt = closingDay.plusDays(1).atStartOfDay(), daysBefore = setOf(3)),
            )

            assertThat(alarms.map { it.target to it.at }).containsExactly(work24 to closingDay.minusDays(3).atTime(9, 0))
        }

        @Test
        fun `우선 출처를 북마크하지 않았으면 남은 것 가운데 앞선 출처로 알린다`() {
            val alarms = closingAlarms(
                bookmark(target = hospital, original = work24, priority = 2, closesAt = closingDay.atStartOfDay(), daysBefore = setOf(1)),
                bookmark(target = alio, original = work24, priority = 1, closesAt = closingDay.atStartOfDay(), daysBefore = setOf(1)),
            )

            assertThat(alarms.map { it.target }).containsExactly(alio)
        }

        @Test
        fun `봉사 카드와 그 행사를 둘 다 북마크했으면 행사로 알린다`() {
            val event = DeadlineTarget(AlarmTargetType.EVENT, 7L)
            val card = DeadlineTarget(AlarmTargetType.VOLUNTEER_PROGRAM, 3L)
            val bookmarks = arrayOf(
                bookmark(target = card, original = event, priority = 1, closesAt = closingDay.atTime(18, 0), opensAt = closingDay.minusDays(9).atTime(10, 0), daysBefore = setOf(1)),
                bookmark(target = event, priority = 0, closesAt = closingDay.atTime(18, 0), opensAt = closingDay.minusDays(9).atTime(10, 0), daysBefore = setOf(1)),
            )

            assertThat(closingAlarms(*bookmarks).map { it.type }).containsExactly(AlarmType.RECRUITMENT_END)
            assertThat(openingAlarms(*bookmarks).map { it.type }).containsExactly(AlarmType.RECRUITMENT_START)
        }

        @Test
        fun `다른 사람의 북마크와 다른 공고는 묶지 않는다`() {
            val alarms = closingAlarms(
                bookmark(userId = 1L, target = work24, closesAt = closingDay.atStartOfDay(), daysBefore = setOf(1)),
                bookmark(userId = 2L, target = alio, original = work24, priority = 1, closesAt = closingDay.atStartOfDay(), daysBefore = setOf(1)),
                bookmark(userId = 1L, target = hospital, closesAt = closingDay.atStartOfDay(), daysBefore = setOf(1)),
            )

            assertThat(alarms.map { it.userId to it.target })
                .containsExactlyInAnyOrder(1L to work24, 2L to alio, 1L to hospital)
        }
    }

    @Nested
    @DisplayName("지원한 곳")
    inner class Applied {

        private val document = closingDay.plusDays(4)
        private val interview = closingDay.plusDays(9)
        private val final = closingDay.plusDays(20)

        private fun alarms(schedule: SelectionSchedule) = DeadlineAlarmRules.plan(listOf(AppliedPosting(1L, 10L, schedule)))

        @Test
        fun `발표는 그날 아침 9시, 면접은 전날 저녁 8시에 알린다`() {
            val alarms = alarms(SelectionSchedule(document, interview, interviewUntil = null, final))

            assertThat(alarms.map { it.type to it.at }).containsExactly(
                AlarmType.JOB_DOCUMENT_RESULT to document.atTime(9, 0),
                AlarmType.JOB_INTERVIEW to interview.minusDays(1).atTime(20, 0),
                AlarmType.JOB_FINAL_RESULT to final.atTime(9, 0),
            )
            assertThat(alarms).allSatisfy {
                assertThat(it.userId).isEqualTo(1L)
                assertThat(it.target).isEqualTo(DeadlineTarget(AlarmTargetType.JOB_POSTING, 10L))
            }
        }

        @Test
        fun `면접이 며칠에 걸치면 첫날 전날에 한 번 알린다`() {
            val alarm = alarms(SelectionSchedule(interviewOn = interview, interviewUntil = interview.plusDays(2))).single()

            assertThat(alarm.at).isEqualTo(interview.minusDays(1).atTime(20, 0))
            assertThat(alarm.day).isEqualTo(SelectionDay(interview, interview.plusDays(2)))
        }

        @Test
        fun `모르는 날은 알리지 않는다`() {
            assertThat(alarms(SelectionSchedule())).isEmpty()
        }
    }

    @ParameterizedTest(name = "{0} {1} → {2}")
    @CsvSource(
        "DEADLINE, EVENT, RECRUITMENT_END",
        "DEADLINE, JOB_POSTING, JOB_RECRUITMENT_END",
        "DEADLINE, VOLUNTEER_PROGRAM, VOLUNTEER_RECRUITMENT_END",
        "APPLICATION_START, EVENT, RECRUITMENT_START",
        "APPLICATION_START, JOB_POSTING, JOB_RECRUITMENT_START",
        "APPLICATION_START, VOLUNTEER_PROGRAM, VOLUNTEER_RECRUITMENT_START",
    )
    fun `대상마다 알람 종류가 다르다`(kind: DeadlineAlarmKind, target: AlarmTargetType, expected: AlarmType) {
        assertThat(kind.alarmTypeOf(target)).isEqualTo(expected)
    }

    @ParameterizedTest(name = "마감 {0}, 지금 {1} → 지남 = {2}")
    @CsvSource(
        "2027-01-10T18:00, 2027-01-10T17:59, false",
        "2027-01-10T18:00, 2027-01-10T18:00, true",
        "2027-01-10T00:00, 2027-01-10T23:59, false",
        "2027-01-10T00:00, 2027-01-11T00:00, true",
    )
    fun `날짜만 아는 마감은 그날이 끝나야 지난 것이다`(closesAt: LocalDateTime, now: LocalDateTime, expected: Boolean) {
        assertThat(closesAt.isDeadlinePassed(now)).isEqualTo(expected)
    }
}
