package duit.server.domain.eventtype.entity

/**
 * 유형 목록이 앱에 박혀 있는 옛 앱(1.7 이전)과 옛 운영 도구가 아는 행사 유형 11개. 이미 배포된 앱이 아는 값이라 바뀌지 않는다.
 *
 * 응답의 `eventType` 은 언제나 이 중 하나다. 관리자가 만든 새 유형은 [EventType.legacyCode] 로 이 중 하나에 대응해
 * 옛 앱에서 오류나 기타 없이 가까운 유형으로 보인다. 실제 유형은 `eventTypeCode` 로 따로 준다
 */
enum class LegacyEventType {
    CONFERENCE,
    SEMINAR,
    WEBINAR,
    WORKSHOP,
    CONTEST,
    CONTINUING_EDUCATION,
    EDUCATION,
    VOLUNTEER,
    TRAINING,
    SUPPORTERS,
    ETC;

    companion object {
        private val codes: Set<String> = entries.mapTo(HashSet()) { it.name }

        fun contains(code: String): Boolean = code in codes
    }
}
