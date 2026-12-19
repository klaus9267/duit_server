package duit.server.domain.eventtype.service

import duit.server.domain.eventtype.entity.EventType
import java.security.MessageDigest

/** 행사 유형 한 개의 읽기 전용 값. 엔티티와 달리 요청 사이에 나눠 써도 된다 */
data class EventTypeInfo(
    val code: String,
    val name: String,
    val description: String,
    val displayOrder: Int,
    val legacyCode: String,
) {
    companion object {
        fun from(type: EventType) = EventTypeInfo(
            code = type.code,
            name = type.name,
            description = type.description,
            displayOrder = type.displayOrder,
            legacyCode = type.legacyCode,
        )
    }
}

/**
 * 한 시점의 행사 유형 목록 ([EventTypeCatalog] 가 메모리에 둔다). 만든 뒤 바뀌지 않아 여러 요청이 함께 읽는다.
 *
 * 목록에 없는 코드(다른 서버가 방금 만든 유형을 아직 못 읽은 경우)는 오류 대신 기타처럼 다룬다.
 * 그런 코드를 응답에 쓰기 전에는 [EventTypeCatalog.snapshotContaining] 이 목록을 한 번 다시 읽는다
 */
class EventTypeSnapshot(types: List<EventTypeInfo>) {

    /** 보여 줄 순서 */
    val types: List<EventTypeInfo> = types.sortedWith(compareBy({ it.displayOrder }, { it.code }))

    private val byCode: Map<String, EventTypeInfo> = this.types.associateBy { it.code }

    /** 목록 내용의 해시. `GET /api/v1/event-types` 의 ETag 다 */
    val etag: String = "\"${digest(this.types)}\""

    fun find(code: String): EventTypeInfo? = byCode[code]

    operator fun contains(code: String): Boolean = code in byCode

    fun containsAll(codes: Collection<String>): Boolean = codes.all { it in byCode }

    fun nameOf(code: String): String = byCode[code]?.name ?: byCode[EventType.ETC]?.name ?: FALLBACK_NAME

    /** 옛 클라이언트에 보낼 유형: 기본 유형은 그대로, 새 유형은 관리자가 정한 대체 유형 */
    fun legacyCodeOf(code: String): String = byCode[code]?.legacyCode ?: EventType.defaultLegacyCode(code)

    /**
     * 옛 클라이언트의 유형 필터(`types`)를 실제 유형 코드로 바꾼다: 코드나 대체 유형이 필터에 든 유형.
     * 옛 앱에서 "연수" 로 보이는 새 유형(대체 유형 TRAINING)은 옛 앱의 연수 필터에도 나온다
     */
    fun matchingLegacyFilter(legacyCodes: Collection<String>): Set<String> {
        if (legacyCodes.isEmpty()) return emptySet()
        val wanted = legacyCodes.toSet()
        return types.asSequence().filter { it.code in wanted || it.legacyCode in wanted }.mapTo(LinkedHashSet()) { it.code }
    }

    /** 새 클라이언트의 유형 필터(`typeCodes`): 목록에 있는 코드만 */
    fun existing(codes: Collection<String>): Set<String> = codes.filterTo(LinkedHashSet()) { it in byCode }

    companion object {
        private const val FALLBACK_NAME = "기타"

        private fun digest(types: List<EventTypeInfo>): String {
            val sha256 = MessageDigest.getInstance("SHA-256")
            types.forEach { type ->
                listOf(type.code, type.name, type.description, type.displayOrder.toString(), type.legacyCode).forEach {
                    sha256.update(it.toByteArray(Charsets.UTF_8))
                    sha256.update(0)
                }
                sha256.update(1)
            }
            return sha256.digest().joinToString("") { "%02x".format(it) }.take(32)
        }
    }
}
