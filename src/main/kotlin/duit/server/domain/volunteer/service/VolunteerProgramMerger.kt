package duit.server.domain.volunteer.service

import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.repository.VolunteerBookmarkRepository
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import jakarta.persistence.EntityManager
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/**
 * 카드 둘을 하나로 합친다 (관리자 합치기, 상세를 읽고 다시 찾은 짝). 호출한 트랜잭션 안에서 쓴다.
 * [VolunteerProgram] source 의 공고·DU-IT 행사·북마크를 target 으로 옮기고 source 를 지운다. 지운 카드를 가리키던 알람은 함께 지워진다.
 * 북마크 일괄 수정이 영속성 컨텍스트를 비우므로, 부른 쪽은 이 뒤로 카드·공고를 다시 읽는다.
 */
@Component
class VolunteerProgramMerger(
    private val programRepository: VolunteerProgramRepository,
    private val postingRepository: VolunteerPostingRepository,
    private val bookmarkRepository: VolunteerBookmarkRepository,
    private val organizations: VolunteerOrganizations,
    private val aggregator: VolunteerProgramAggregator,
    private val entityManager: EntityManager,
) {
    fun merge(source: VolunteerProgram, target: VolunteerProgram, now: LocalDateTime = LocalDateTime.now()) {
        require(source.id != target.id) { "같은 카드끼리는 합칠 수 없습니다" }
        check(source.event == null || target.event == null) { "두 카드 모두 DU-IT 행사가 있어 합칠 수 없습니다" }
        val sourceId = source.id!!
        val targetId = target.id!!
        val organizationIds = listOf(source.organization.id!!, target.organization.id!!)

        source.event?.let { event ->
            source.detachEvent()
            entityManager.flush()
            target.attachEvent(event)
        }
        // 이미 알린 봉사를 합친 카드로 다시 알리지 않는다
        source.alertedAt?.takeIf { target.alertedAt == null }?.let(target::markAlerted)
        postingRepository.findAllByProgramIdIn(listOf(sourceId)).forEach { it.moveTo(target) }
        entityManager.flush()

        bookmarkRepository.deleteAllByIdInBatch(bookmarkRepository.findOverlappingIds(sourceId, targetId))
        bookmarkRepository.moveAll(source, target)
        programRepository.deleteById(sourceId)
        entityManager.flush()

        aggregator.refresh(listOf(targetId), now)
        organizations.refreshCounts(organizationIds.distinct())
    }
}
