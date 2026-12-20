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
import org.springframework.beans.factory.annotation.Value
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.scheduling.TaskScheduler
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Duration
import java.time.Instant

/**
 * 행사 유형 관리 (관리자·운영 도구 API 키).
 *
 * 바꾸는 요청은 모두 유형 행 전체를 잠그고(FOR UPDATE) 한 줄로 처리한다. 순서와 이름 중복을 목록 전체로 따지기 때문이다.
 * 이 트랜잭션들은 [EventTypeCatalog] 를 읽지 않고, 커밋된 뒤에 목록을 버린다. 이름·대체 유형이 바뀌면 행사 응답 캐시도 비운다
 * (행사 응답에 유형 이름과 옛 앱용 유형이 들어 있다). 바꾸기 전 목록으로 만든 응답이 비운 직후 다시 캐시에 들어갈 수 있고
 * 다른 서버의 목록은 TTL 안에 따라오므로, 목록 TTL 이 지난 뒤 한 번 더 비운다
 *
 * 이름·설명은 [EventTypeTexts] 로 다듬어 저장하고, 이름은 공백·대소문자·악센트를 무시하고 겹치지 않게 한다
 */
@Service
@Transactional(readOnly = true)
class EventTypeService(
    private val eventTypeRepository: EventTypeRepository,
    private val eventRepository: EventRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val catalog: EventTypeCatalog,
    private val eventCacheEvictService: EventCacheEvictService,
    private val taskScheduler: TaskScheduler,
    /** 두 번째 캐시 비우기까지의 시간. 0 이면 하지 않는다 (테스트: 늦게 돌아 다른 테스트의 캐시를 비우지 않게) */
    @Value("\${duit.event-types.second-eviction-delay:PT35S}")
    private val secondEvictionDelay: Duration = DEFAULT_SECOND_EVICTION_DELAY,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun getEventTypes(): List<EventTypeAdminResponse> {
        val types = eventTypeRepository.findAllOrdered()
        val eventCounts = eventRepository.countGroupByEventType().associate { it.code to it.count }
        val subscriptionCounts = subscriptionRepository.countGroupByEventType(SubscriptionType.EVENT_TYPE).associate { it.code to it.count }
        return types.map {
            EventTypeAdminResponse.from(it, eventCounts[it.code] ?: 0L, subscriptionCounts[it.code] ?: 0L, legacyFor(types, it.code) != null)
        }
    }

    /** 새 유형은 기타 바로 앞에 놓는다 */
    @Transactional
    fun create(request: EventTypeCreateRequest): EventTypeAdminResponse {
        val types = eventTypeRepository.findAllOrderedForUpdate()
        check(types.none { it.code == request.code }) { "이미 있는 유형 코드입니다: ${request.code}" }
        val name = requireUniqueName(types, request.name, exceptCode = null)
        val legacyCode = EventType.requireLegacyCode(request.code, request.legacyCode ?: EventType.defaultLegacyCode(request.code))
        if (legacyCode != request.code) requireExistingLegacyCode(types, legacyCode)

        val created = EventType(
            code = request.code,
            name = name,
            description = EventTypeTexts.description(request.description),
            displayOrder = 0,
            legacyCode = legacyCode,
        )
        val ordered = types.toMutableList()
        val etcIndex = ordered.indexOfFirst { it.code == EventType.ETC }
        ordered.add(if (etcIndex >= 0) etcIndex else ordered.size, created)
        renumber(ordered)
        eventTypeRepository.save(created)
        flushNamed(name)

        afterCommit(eventResponsesChanged = false)
        log.info("행사 유형 추가: code={}, legacyCode={}, by={}", created.code, created.legacyCode, actor())
        return EventTypeAdminResponse.from(created, eventCount = 0L, subscriptionCount = 0L, usedAsLegacyCode = false)
    }

    @Transactional
    fun update(code: String, request: EventTypeUpdateRequest): EventTypeAdminResponse {
        require(request.name != null || request.description != null || request.legacyCode != null) { "바꿀 값이 없습니다" }
        val types = eventTypeRepository.findAllOrderedForUpdate()
        val type = types.find { it.code == code } ?: throw EntityNotFoundException("행사 유형을 찾을 수 없습니다: $code")

        val nameBefore = type.name
        val legacyCodeBefore = type.legacyCode
        request.name?.let { type.name = requireUniqueName(types, it, exceptCode = code) }
        request.description?.let { type.description = EventTypeTexts.description(it) }
        request.legacyCode?.let {
            // 기본 유형이 아닌 값은 400, 지워진 기본 유형은 409
            EventType.requireLegacyCode(code, it)
            if (it != code) requireExistingLegacyCode(types, it)
            type.changeLegacyCode(it)
        }

        // 응답의 updatedAt 을 채우려고 지금 반영한다 (@LastModifiedDate 는 flush 때 찍힌다)
        flushNamed(type.name)

        afterCommit(eventResponsesChanged = type.name != nameBefore || type.legacyCode != legacyCodeBefore)
        log.info("행사 유형 수정: code={}, name 변경={}, legacyCode={}→{}, by={}", code, type.name != nameBefore, legacyCodeBefore, type.legacyCode, actor())
        return EventTypeAdminResponse.from(
            type,
            eventCount = eventRepository.countByEventType(code),
            subscriptionCount = subscriptionRepository.countByTypeAndEventType(SubscriptionType.EVENT_TYPE, code),
            usedAsLegacyCode = legacyFor(types, code) != null,
        )
    }

    @Transactional
    fun reorder(request: EventTypeOrderRequest): List<EventTypeAdminResponse> {
        require(request.codes.toSet().size == request.codes.size) { "같은 유형 코드가 두 번 들어 있습니다" }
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

    /**
     * 행사가 없는 유형만 지운다. 그 유형의 구독은 함께 지운다 (구독한 사람은 앱의 구독 목록에서 그 항목이 사라진다).
     * 다른 유형이 옛 앱에서 이 유형으로 보이면 지우지 않는다: 대체 유형은 늘 있는 유형을 가리킨다
     */
    @Transactional
    fun delete(code: String) {
        val types = eventTypeRepository.findAllOrderedForUpdate()
        val type = types.find { it.code == code } ?: throw EntityNotFoundException("행사 유형을 찾을 수 없습니다: $code")
        check(code != EventType.ETC) { "기타 유형은 다른 유형의 대체 유형이라 지울 수 없습니다" }
        legacyFor(types, code)?.let { dependent ->
            throw IllegalStateException("${dependent.name} 유형이 옛 앱에서 이 유형으로 보여 지울 수 없습니다. 그 유형의 대체 유형을 먼저 바꿔 주세요")
        }
        val eventCount = eventRepository.countByEventType(code)
        check(eventCount == 0L) { "이 유형의 행사가 ${eventCount}개 있어 지울 수 없습니다. 행사들의 유형을 먼저 바꿔 주세요" }

        val deletedSubscriptions = subscriptionRepository.deleteAllByTypeAndEventType(SubscriptionType.EVENT_TYPE, code)
        eventTypeRepository.delete(type)
        renumber(types.filter { it !== type })
        eventTypeRepository.flush()

        afterCommit(eventResponsesChanged = false)
        log.info("행사 유형 삭제: code={}, 함께 지운 구독={}, by={}", code, deletedSubscriptions, actor())
    }

    /** 옛 앱에서 [code] 로 보이는 다른 유형 */
    private fun legacyFor(types: List<EventType>, code: String): EventType? =
        types.find { it.code != code && it.legacyCode == code }

    /** 대체 유형은 지금 있는 기본 유형이어야 한다 (지운 기본 유형을 가리키면 옛 앱 구독이 그 유형을 다시 만들 수 없다) */
    private fun requireExistingLegacyCode(types: List<EventType>, legacyCode: String) {
        check(types.any { it.code == legacyCode }) { "옛 앱에서 보일 유형으로 고른 $legacyCode 유형이 지워져 없습니다. 다른 유형을 골라 주세요" }
    }

    private fun requireUniqueName(types: List<EventType>, rawName: String, exceptCode: String?): String {
        val name = EventTypeTexts.name(rawName)
        val key = EventTypeTexts.nameKey(name)
        val taken = types.find { it.code != exceptCode && EventTypeTexts.nameKey(it.name) == key }
        check(taken == null) { "이미 있는 유형 이름과 겹칩니다: ${taken!!.name}" }
        return name
    }

    /** 이름 유니크 키는 위의 검사가 먼저 막는다. 그래도 DB 가 겹친다고 하면(대조 규칙 차이) 같은 409 로 알린다 */
    private fun flushNamed(name: String) {
        try {
            eventTypeRepository.flush()
        } catch (e: DataIntegrityViolationException) {
            if (e.mostSpecificCause.message?.contains(NAME_UNIQUE_KEY) == true) throw IllegalStateException("이미 있는 유형 이름과 겹칩니다: $name", e)
            throw e
        }
    }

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
                evictEventCaches()
                if (secondEvictionDelay.isZero || secondEvictionDelay.isNegative) return
                runCatching { taskScheduler.schedule(::evictEventCaches, Instant.now().plus(secondEvictionDelay)) }
                    .onFailure { log.warn("행사 캐시를 한 번 더 비우는 일을 예약하지 못했습니다", it) }
            }
        })
    }

    /** 커밋은 이미 끝났다. 캐시를 못 비워도 TTL(3~5분) 안에 새 이름으로 바뀐다 */
    private fun evictEventCaches() {
        runCatching { eventCacheEvictService.evictAll() }
            .onFailure { log.warn("행사 유형 변경 뒤 행사 캐시를 비우지 못했습니다", it) }
    }

    private fun actor(): String = when (val principal = SecurityContextHolder.getContext().authentication?.principal) {
        is ServiceClient -> "service:${principal.name}"
        is Long -> "admin:$principal"
        else -> "unknown"
    }

    companion object {
        private const val ORDER_STEP = 10
        private const val NAME_UNIQUE_KEY = "uk_event_types_name"

        /** 다른 서버의 유형 목록이 따라오는 시간(TTL 30초)이 지난 뒤. 설정 기본값(PT35S)과 같다 */
        internal val DEFAULT_SECOND_EVICTION_DELAY: Duration = Duration.ofNanos(EventTypeCatalog.TTL_NANOS).plusSeconds(5)
    }
}
