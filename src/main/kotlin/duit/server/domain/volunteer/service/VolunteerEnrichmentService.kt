package duit.server.domain.volunteer.service

import duit.server.domain.volunteer.dto.admin.VolunteerEnrichmentBatchRequest
import duit.server.domain.volunteer.dto.admin.VolunteerEnrichmentBatchResponse
import duit.server.domain.volunteer.dto.admin.VolunteerEnrichmentTask
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.repository.VolunteerEnrichmentRepository
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * AI 정리(요약, 자격 판단)를 서퍼 워커와 주고받는다. 서버는 AI 를 부르지 않는다.
 *
 * 캐시가 잘 맞게:
 *  - 같은 본문은 한 번만 정리한다: 키([duit.server.domain.volunteer.entity.VolunteerPosting.contentKey])가
 *    회차마다 바뀌는 날짜·시각을 지운 본문이라, 매주 올라오는 같은 봉사는 처음 한 번만 대기열에 오른다.
 *  - 프롬프트를 바꾸면(promptVersion) 그 버전의 결과가 없는 본문이 다시 대기열에 오른다.
 *  - 피드 기본 분류(간호 역량·의료 현장·건강 캠페인)만 정리한다.
 */
@Service
@Transactional(readOnly = true)
class VolunteerEnrichmentService(
    private val postingRepository: VolunteerPostingRepository,
    private val enrichmentRepository: VolunteerEnrichmentRepository,
    private val aggregator: VolunteerProgramAggregator,
) {
    /** 정리를 기다리는 본문. 최근 공고부터 */
    fun pending(promptVersion: String, limit: Int): List<VolunteerEnrichmentTask> {
        require(promptVersion.isNotBlank() && promptVersion.length <= PROMPT_VERSION_LENGTH) { "promptVersion 이 올바르지 않습니다" }
        require(limit in 1..MAX_LIMIT) { "limit 는 1~$MAX_LIMIT 사이여야 합니다" }
        return postingRepository.findAwaitingEnrichment(promptVersion, VolunteerCategory.DEFAULT_FEED, PageRequest.of(0, limit * OVERFETCH))
            .distinctBy { it.contentKey }
            .take(limit)
            .map(VolunteerEnrichmentTask::from)
    }

    /** 정리 결과를 넣고(같은 본문이면 바꾸고) 그 본문을 쓰는 카드를 다시 계산한다 */
    @Transactional
    fun save(request: VolunteerEnrichmentBatchRequest, now: LocalDateTime = LocalDateTime.now()): VolunteerEnrichmentBatchResponse {
        val items = request.items.associateBy { it.contentKey }
        val programIds = postingRepository.findProgramIdsByContentKeys(items.keys)
        val known = postingRepository.findContentKeysIn(items.keys).toSet()
        val existing = enrichmentRepository.findAllByContentKeyIn(known).associateBy { it.contentKey }
        val saved = items.filterKeys(known::contains).values.map { item ->
            existing[item.contentKey]?.apply { replace(item.toEntity()) } ?: enrichmentRepository.save(item.toEntity())
        }
        aggregator.refresh(programIds, now)
        return VolunteerEnrichmentBatchResponse(
            saved = saved.size,
            unknownContentKeys = (items.keys - known).sorted(),
            refreshedPrograms = programIds.size,
        )
    }

    /** 어떤 공고도 쓰지 않는 지 [olderThan] 이 지난 정리를 지운다 (본문이 바뀌어 키가 바뀌었다) */
    @Transactional
    fun deleteOrphans(olderThan: LocalDateTime): Int = enrichmentRepository.deleteOrphans(olderThan)

    companion object {
        const val MAX_LIMIT = 100
        private const val PROMPT_VERSION_LENGTH = 40
        /** 같은 본문의 회차가 여럿이라 겹치는 만큼 더 읽는다 */
        private const val OVERFETCH = 3
    }
}
