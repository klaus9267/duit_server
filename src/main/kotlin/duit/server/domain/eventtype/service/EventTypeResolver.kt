package duit.server.domain.eventtype.service

import duit.server.domain.eventtype.entity.EventType
import duit.server.domain.eventtype.entity.LegacyEventType
import org.springframework.stereotype.Component
import java.util.Locale

/**
 * 요청에 담긴 행사 유형을 실제 유형 코드로 바꾼다.
 *
 * 요청에는 두 가지 값이 올 수 있다.
 * - `eventTypeCode`·`typeCodes`: 새 클라이언트가 `GET /api/v1/event-types` 에서 받은 코드. 있으면 이것을 쓴다
 * - `eventType`·`types`(`type`): 유형 11개가 박혀 있는 옛 클라이언트의 값. 옛 앱이 보는 대로 해석한다
 */
@Component
class EventTypeResolver(
    private val catalog: EventTypeCatalog,
) {

    /** 새 행사의 유형 */
    fun forNewEvent(eventTypeCode: String?, legacyEventType: String?): String {
        normalize(eventTypeCode)?.let { return requireExisting(it) }
        val legacy = normalize(legacyEventType) ?: throw IllegalArgumentException(REQUIRED_MESSAGE)
        if (legacy in catalog.snapshotContaining(listOf(legacy))) return legacy
        // 관리자가 지운 기본 유형을 옛 앱이 보내도 제보가 막히지 않게 기타로 받는다
        if (LegacyEventType.contains(legacy)) return EventType.ETC
        throw IllegalArgumentException("없는 행사 유형입니다: $legacy")
    }

    /**
     * 행사 수정 뒤의 유형.
     * - `eventTypeCode` 가 오면 그 유형으로 바꾼다
     * - 옛 클라이언트의 `eventType` 만 오면, 지금 유형이 관리자가 추가한 유형일 때 기본 유형 값으로는 바꾸지 않는다.
     *   옛 클라이언트는 새 유형을 나타낼 수 없어서 받은 대체 유형을 돌려보낼 뿐이고, 그 값은 대체 유형이 바뀌기 전의 것일 수도 있다
     *   (인턴십 행사가 옛 앱의 수정으로 연수가 되지 않게). 새 유형 행사의 유형은 `eventTypeCode` 로 바꾼다
     * - 지금 유형이 기본 유형이면 옛 값대로 바꾼다 (새 행사와 같은 규칙)
     */
    fun forUpdate(currentCode: String, eventTypeCode: String?, legacyEventType: String?): String {
        normalize(eventTypeCode)?.let { return requireExisting(it) }
        val legacy = normalize(legacyEventType) ?: throw IllegalArgumentException(REQUIRED_MESSAGE)
        if (legacy == currentCode) return currentCode
        if (!LegacyEventType.contains(currentCode) && LegacyEventType.contains(legacy)) return currentCode
        return forNewEvent(null, legacy)
    }

    /** 구독할 유형. 구독은 바로 그 유형의 새 행사에 울린다 */
    fun forSubscription(eventTypeCode: String?, legacyEventType: String?): String {
        val code = normalize(eventTypeCode) ?: normalize(legacyEventType)
            ?: throw IllegalArgumentException("EVENT_TYPE 구독에는 eventTypeCode 가 필요합니다")
        return requireExisting(code)
    }

    /**
     * 목록 필터. null 이면 거르지 않는다. 빈 집합이면 맞는 행사가 없다 (지워진 유형만 고른 경우 등).
     * 모르는 코드는 오류 없이 건너뛴다: 옛 앱이 지워진 유형을 골라도 목록이 열려야 한다
     */
    fun filter(legacyTypes: Collection<String>?, typeCodes: Collection<String>?): Set<String>? {
        val legacy = legacyTypes.orEmpty().mapNotNullTo(LinkedHashSet(), ::normalize)
        val exact = typeCodes.orEmpty().mapNotNullTo(LinkedHashSet(), ::normalize)
        if (legacy.isEmpty() && exact.isEmpty()) return null

        val snapshot = catalog.snapshotContaining(exact)
        return (snapshot.matchingLegacyFilter(legacy) + snapshot.existing(exact)).toSortedSet()
    }

    private fun requireExisting(code: String): String {
        if (code !in catalog.snapshotContaining(listOf(code))) throw IllegalArgumentException("없는 행사 유형입니다: $code")
        return code
    }

    private fun normalize(code: String?): String? = code?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    companion object {
        const val REQUIRED_MESSAGE = "행사 종류는 필수입니다"
    }
}
