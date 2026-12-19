package duit.server.domain.volunteer.service

import duit.server.domain.volunteer.entity.VolunteerSyncState
import duit.server.domain.volunteer.entity.VolunteerSyncTask
import duit.server.domain.volunteer.repository.VolunteerSyncStateRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 수집 작업별 마지막 실행 기록. 작업마다 짧은 트랜잭션 */
@Component
class VolunteerSyncStates(
    private val repository: VolunteerSyncStateRepository,
) {
    @Transactional(readOnly = true)
    fun all(): Map<VolunteerSyncTask, VolunteerSyncState> = repository.findAll().associateBy { it.task }

    @Transactional(readOnly = true)
    fun due(now: LocalDateTime): List<VolunteerSyncTask> {
        val states = all()
        return VolunteerSyncTask.entries.filter { states[it]?.isDue(now) ?: true }
    }

    @Transactional
    fun start(task: VolunteerSyncTask, now: LocalDateTime) {
        stateOf(task).start(now)
    }

    @Transactional
    fun succeed(task: VolunteerSyncTask, now: LocalDateTime) {
        stateOf(task).succeed(now)
    }

    @Transactional
    fun fail(task: VolunteerSyncTask, now: LocalDateTime, error: String) {
        stateOf(task).fail(now, error)
    }

    private fun stateOf(task: VolunteerSyncTask): VolunteerSyncState =
        repository.findById(task).orElseGet { repository.save(VolunteerSyncState(task = task)) }
}
