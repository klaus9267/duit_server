package duit.server.domain.volunteer.entity

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("봉사 수집 작업의 다음 실행 때")
class VolunteerSyncStateTest {
    private val startedAt = LocalDateTime.of(2026, 12, 20, 3, 18)

    private fun ran(task: VolunteerSyncTask, succeeded: Boolean) = VolunteerSyncState(task).apply {
        start(startedAt)
        if (succeeded) succeed(startedAt.plusMinutes(1)) else fail(startedAt.plusMinutes(1), "upstream down")
    }

    @Test
    fun `처음이면 바로 돈다`() {
        assertThat(VolunteerSyncState(VolunteerSyncTask.VMS_LIST).isDue(startedAt)).isTrue()
    }

    @Test
    fun `성공하면 주기만큼 기다린다`() {
        val state = ran(VolunteerSyncTask.VMS_LIST, succeeded = true)

        assertThat(state.isDue(startedAt.plusMinutes(30))).isFalse()
        assertThat(state.isDue(startedAt.plusHours(6).minusMinutes(1))).isTrue()
    }

    @Test
    fun `실패하면 30분 뒤 다시 돈다`() {
        val state = ran(VolunteerSyncTask.VMS_CENTERS, succeeded = false)

        assertThat(state.lastRunFailed).isTrue()
        assertThat(state.isDue(startedAt.plusMinutes(20))).isFalse()
        assertThat(state.isDue(startedAt.plusMinutes(29))).isTrue()
    }

    @Test
    fun `주기가 30분보다 짧으면 실패해도 주기대로`() {
        val state = ran(VolunteerSyncTask.STATUS, succeeded = false)

        assertThat(state.isDue(startedAt.plusMinutes(9))).isTrue()
    }

    @Test
    fun `실패 뒤 성공하면 다시 주기대로`() {
        val state = ran(VolunteerSyncTask.VMS_LIST, succeeded = false).apply {
            start(startedAt.plusMinutes(30))
            succeed(startedAt.plusMinutes(31))
        }

        assertThat(state.lastRunFailed).isFalse()
        assertThat(state.isDue(startedAt.plusMinutes(90))).isFalse()
    }
}
