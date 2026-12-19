package duit.server.domain.alarm.entity

enum class AlarmType {
    // 북마크 기반 — 기존
    EVENT_START,                    // 북마크한 행사 시작
    RECRUITMENT_START,              // 모집 시작
    RECRUITMENT_END,                // 모집 종료

    // 구독 기반 — 신규 (Phase 4/5 에서 발송 로직 추가)
    EVENT_SUBSCRIPTION_KEYWORD,     // 키워드 매칭 행사 등록
    EVENT_SUBSCRIPTION_HOST,        // 구독 주최의 행사 등록
    EVENT_SUBSCRIPTION_TYPE,        // 구독 행사 유형의 행사 등록
    JOB_SUBSCRIPTION_KEYWORD,       // 키워드 매칭 채용공고 등록
    JOB_SUBSCRIPTION_COMPANY,       // 구독 회사의 채용공고 등록

    // 봉사 피드 (volunteerProgram 알람)
    VOLUNTEER_SUBSCRIPTION_ORGANIZATION, // 구독 기관의 봉사 모집 시작
    VOLUNTEER_SUBSCRIPTION_KEYWORD,      // 키워드 매칭 봉사 모집 시작
    VOLUNTEER_SUBSCRIPTION_REGION,       // 구독 지역의 간호·의료 봉사 모집 시작
    VOLUNTEER_RECRUITMENT_END,           // 북마크한 봉사 모집 마감 하루 전
    VOLUNTEER_RECRUITMENT_START,         // 북마크한 봉사 모집이 다시 열림
}

/** 구독이 만든 알람 (북마크 알람 제외) */
val SUBSCRIPTION_ALARM_TYPES: Set<AlarmType> = setOf(
    AlarmType.EVENT_SUBSCRIPTION_KEYWORD,
    AlarmType.EVENT_SUBSCRIPTION_HOST,
    AlarmType.EVENT_SUBSCRIPTION_TYPE,
    AlarmType.JOB_SUBSCRIPTION_KEYWORD,
    AlarmType.JOB_SUBSCRIPTION_COMPANY,
    AlarmType.VOLUNTEER_SUBSCRIPTION_ORGANIZATION,
    AlarmType.VOLUNTEER_SUBSCRIPTION_KEYWORD,
    AlarmType.VOLUNTEER_SUBSCRIPTION_REGION,
)

val EVENT_SUBSCRIPTION_ALARM_TYPES: Set<AlarmType> = SUBSCRIPTION_ALARM_TYPES.filterTo(mutableSetOf()) { it.name.startsWith("EVENT_") }
val JOB_SUBSCRIPTION_ALARM_TYPES: Set<AlarmType> = SUBSCRIPTION_ALARM_TYPES.filterTo(mutableSetOf()) { it.name.startsWith("JOB_") }
val VOLUNTEER_SUBSCRIPTION_ALARM_TYPES: Set<AlarmType> = SUBSCRIPTION_ALARM_TYPES.filterTo(mutableSetOf()) { it.name.startsWith("VOLUNTEER_") }

/** 봉사 카드 알람 (구독 + 북마크) */
val VOLUNTEER_ALARM_TYPES: Set<AlarmType> = AlarmType.entries.filterTo(mutableSetOf()) { it.name.startsWith("VOLUNTEER_") }
