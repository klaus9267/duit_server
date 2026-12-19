package duit.server.domain.volunteer.service

import duit.server.domain.event.entity.EventStatus
import duit.server.domain.eventtype.entity.EventType
import duit.server.domain.event.repository.EventRepository
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * DU-IT 봉사 행사(서퍼가 올리거나 관리자가 승인한 행사)를 봉사 피드 카드로 옮긴다.
 *  - 새 행사: 같은 봉사의 1365·VMS 카드가 있으면 그 카드의 대표가 되고, 없으면 카드를 만든다
 *  - 봉사가 아니게 됐거나 승인 대기로 돌아간 행사: 카드에서 뗀다 (공고가 없는 카드는 마감이 되어 피드에서 빠진다)
 *  - 행사 카드는 매번 다시 계산한다 (행사 상태는 행사 스케줄러가 바꾼다)
 */
@Component
class VolunteerEventProjector(
    private val eventRepository: EventRepository,
    private val programRepository: VolunteerProgramRepository,
    private val matcher: VolunteerProgramMatcher,
    private val organizations: VolunteerOrganizations,
    private val aggregator: VolunteerProgramAggregator,
) {
    @Transactional
    fun project(now: LocalDateTime): ProjectionResult {
        val events = eventRepository.findAllByEventTypeAndStatusNot(EventType.VOLUNTEER, EventStatus.PENDING)
        val eventIds = events.mapNotNullTo(mutableSetOf()) { it.id }
        val attached = programRepository.findAllWithEvent()
        val detached = attached.filter { it.event!!.id !in eventIds || !isVolunteer(it) }
        detached.forEach(VolunteerProgram::detachEvent)

        val attachedEventIds = attached.filterNot(detached::contains).mapTo(mutableSetOf()) { it.event!!.id }
        val created = events.filter { it.id !in attachedEventIds }.map { event ->
            matcher.programForEvent(event)?.apply { attachEvent(event) }
                ?: programRepository.save(
                    VolunteerProgram(
                        organization = organizations.resolve(event.hosts.firstOrNull()?.name ?: DUIT_ORGANIZATION),
                        event = event,
                        title = event.title.take(TITLE_LENGTH),
                        category = VolunteerCategory.OTHER,
                        status = VolunteerStatus.CLOSED,
                        firstPostedAt = event.createdAt,
                        lastPostedAt = event.createdAt,
                    )
                )
        }
        aggregator.refresh((attached + created).map { it.id!! }, now)
        return ProjectionResult(events = events.size, attached = created.size, detached = detached.size)
    }

    private fun isVolunteer(program: VolunteerProgram): Boolean =
        program.event!!.let { it.eventType == EventType.VOLUNTEER && it.status != EventStatus.PENDING }

    companion object {
        private const val DUIT_ORGANIZATION = "DU-IT"
        private const val TITLE_LENGTH = 300
    }
}

data class ProjectionResult(val events: Int, val attached: Int, val detached: Int)
