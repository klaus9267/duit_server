package duit.server.domain.eventtype.service

import duit.server.application.security.ServiceClient
import duit.server.domain.event.repository.EventRepository
import duit.server.domain.event.service.EventCacheEvictService
import duit.server.domain.eventtype.dto.EventTypeAdminResponse
import duit.server.domain.eventtype.dto.EventTypeCreateRequest
import duit.server.domain.eventtype.dto.EventTypeOrderRequest
import duit.server.domain.eventtype.dto.EventTypeUpdateRequest
import duit.server.domain.eventtype.entity.EventType
import duit.server.domain.eventtype.repository.EventTypeRepository
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

/**
 * 행사 유형 관리 (관리자·운영 도구 API 키).
 *
 * 바꾸는 요청은 모두 유형 행 전체를 잠그고(FOR UPDATE) 한 줄로 처리한다. 순서와 이름 중복을 목록 전체로 따지기 때문이다.
 * 이 트랜잭션들은 [EventTypeCatalog] 를 읽지 않고, 커밋된 뒤에 목록을 버린다. 이름·대체 유형이 바뀌면 행사 응답 캐시도 비운다
 * (행사 응답에 유형 이름과 옛 앱용 유형이 들어 있다)
 */
@Service
@Transactional(readOnly = true)
class EventTypeService(
    private val eventTypeRepository: EventTypeRepository,
    private val eventRepository: EventRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val catalog: EventTypeCatalog,
    private val eventCacheEvictService: EventCacheEvictService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun getEventTypes(): List<EventTypeAdminResponse> {
        val types = eventTypeRepository.findAllOrdered()
        val eventCounts = eventRepository.countGroupByEventType().associate { it.code to it.count }
        val subscriptionCounts = subscriptionRepository.countGroupByEventType(SubscriptionType.EVENT_TYPE).associate { it.code to it.count }
        return types.map { EventTypeAdminResponse.from(it, eventCounts[it.code] ?: 0L, subscriptionCounts[it.code] ?: 0L) }
    }

    /** 새 유형은 기타 바로 앞에 놓는다 */
    @Transactional
    fun create(request: EventTypeCreateRequest): EventTypeAdminResponse {
        val types = eventTypeRepository.findAllOrderedForUpdate()
        check(types.none { it.code == request.code }) { "이미 있는 유형 코드입니다: ${request.code}" }
        val name = requireUniqueName(types, request.name, exceptCode = null)

        val created = EventType(
            code = request.code,
            name = name,
            description = requireText(request.description, "유형 설명"),
            displayOrder = 0,
            legacyCode = request.legacyCode ?: EventType.defaultLegacyCode(request.code),
        )
        val ordered = types.toMutableList()
        val etcIndex = ordered.indexOfFirst { it.code == EventType.ETC }
        ordered.add(if (etcIndex >= 0) etcIndex else ordered.size, created)
        renumber(ordered)
        eventTypeRepository.save(created)

        afterCommit(eventResponsesChanged = false)
        log.info("행사 유형 추가: code={}, legacyCode={}, by={}", created.code, created.legacyCode, actor())
        return EventTypeAdminResponse.from(created, eventCount = 0L, subscriptionCount = 0L)
    }

    @Transactional
    fun update(code: String, request: EventTypeUpdateRequest): EventTypeAdminResponse {
        require(request.name != null || request.description != null || request.legacyCode != null) { "바꿀 값이 없습니다" }
        val types = eventTypeRepository.findAllOrderedForUpdate()
        val type = types.find { it.code == code } ?: throw EntityNotFoundException("행사 유형을 찾을 수 없습니다: $code")

        val nameBefore = type.name
        val legacyCodeBefore = type.legacyCode
        request.name?.let { type.name = requireUniqueName(types, it, exceptCode = code) }
        request.description?.let { type.description = requireText(it, "유형 설명") }
        request.legacyCode?.let { type.changeLegacyCode(it) }

        // 응답의 updatedAt 을 채우려고 지금 반영한다 (@LastModifiedDate 는 flush 때 찍힌다)
        eventTypeRepository.flush()

        afterCommit(eventResponsesChanged = type.name != nameBefore || type.legacyCode != legacyCodeBefore)
        log.info("행사 유형 수정: code={}, name 변경={}, legacyCode={}→{}, by={}", code, type.name != nameBefore, legacyCodeBefore, type.legacyCode, actor())
        return EventTypeAdminResponse.from(
            type,
            eventCount = eventRepository.countByEventType(code),
            subscriptionCount = subscriptionRepository.countByTypeAndEventType(SubscriptionType.EVENT_TYPE, code),
        )
    }

    @Transactional
    fun reorder(request: EventTypeOrderRequest): List<EventTypeAdminResponse> {
        val types = eventTypeRepository.findAllOrderedForUpdate()
        val byCode = types.associateBy { it.code }
        check(request.codes.size == types.size && request.codes.toSet() == byCode.keys) {
            "유형 목록이 바뀌었습니다. 목록을 새로 불러온 뒤 다시 정렬해 주세요"
        }
        renumber(request.codes.map { byCode.getValue(it) })
        eventTypeRepository.flush()

        afterCommit(eventResponsesChanged = false)
        log.info("행사 유형 순서 변경: {}, by={}", request.codes, actor())
        return getEventTypes()
    }

    /** 행사가 없는 유형만 지운다. 그 유형의 구독은 함께 지운다 (구독한 사람은 앱의 구독 목록에서 그 항목이 사라진다) */
    @Transactional
    fun delete(code: String) {
        val types = eventTypeRepository.findAllOrderedForUpdate()
        val type = types.find { it.code == code } ?: throw EntityNotFoundException("행사 유형을 찾을 수 없습니다: $code")
        check(code != EventType.ETC) { "기타 유형은 다른 유형의 대체 유형이라 지울 수 없습니다" }
        val eventCount = eventRepository.countByEventType(code)
        check(eventCount == 0L) { "이 유형의 행사가 ${eventCount}개 있어 지울 수 없습니다. 행사들의 유형을 먼저 바꿔 주세요" }

        val deletedSubscriptions = subscriptionRepository.deleteAllByTypeAndEventType(SubscriptionType.EVENT_TYPE, code)
        eventTypeRepository.delete(type)
        renumber(types.filter { it !== type })
        eventTypeRepository.flush()

        afterCommit(eventResponsesChanged = false)
        log.info("행사 유형 삭제: code={}, 함께 지운 구독={}, by={}", code, deletedSubscriptions, actor())
    }

    private fun requireUniqueName(types: List<EventType>, name: String, exceptCode: String?): String {
        val trimmed = requireText(name, "유형 이름")
        check(types.none { it.code != exceptCode && it.name.equals(trimmed, ignoreCase = true) }) { "이미 있는 유형 이름입니다: $trimmed" }
        return trimmed
    }

    private fun requireText(value: String, label: String): String =
        value.trim().also { require(it.isNotEmpty()) { "${label}은 비워 둘 수 없습니다" } }

    /** 10, 20, 30 … 사이에 끼워 넣기 쉽게 10씩 띄운다 */
    private fun renumber(ordered: List<EventType>) {
        ordered.forEachIndexed { index, type ->
            val order = (index + 1) * ORDER_STEP
            if (type.displayOrder != order) type.displayOrder = order
        }
    }

    private fun afterCommit(eventResponsesChanged: Boolean) {
        catalog.invalidateAfterCommit()
        if (!eventResponsesChanged) return
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() {
                // 커밋은 이미 끝났다. 캐시를 못 비워도 TTL(3~5분) 안에 새 이름으로 바뀐다
                runCatching { eventCacheEvictService.evictAll() }
                    .onFailure { log.warn("행사 유형 변경 뒤 행사 캐시를 비우지 못했습니다", it) }
            }
        })
    }

    private fun actor(): String = when (val principal = SecurityContextHolder.getContext().authentication?.principal) {
        is ServiceClient -> "service:${principal.name}"
        is Long -> "admin:$principal"
        else -> "unknown"
    }

    companion object {
        private const val ORDER_STEP = 10
    }
}
