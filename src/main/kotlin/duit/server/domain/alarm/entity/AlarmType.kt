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
    VOLUNTEER_RECRUITMENT_END,           // 북마크한 봉사 모집 마감 (며칠 전·당일)
    VOLUNTEER_RECRUITMENT_START,         // 북마크한 봉사 모집이 시작되거나 다시 열림

    // 북마크한 채용공고. 행사는 RECRUITMENT_END·START, 봉사는 VOLUNTEER_RECRUITMENT_END·START 로 알린다
    JOB_RECRUITMENT_END,            // 접수 마감 (며칠 전·당일)
    JOB_RECRUITMENT_START,          // 접수 시작

    // 북마크한 공고의 내용이 바뀜. 무엇이 바뀌었는지는 Alarm.title·body 에 남긴다
    JOB_CHANGED,                    // 채용공고의 마감이나 지원 자격
    EVENT_CHANGED,                  // 행사의 모집 마감일

    // 지원 일정에 넣은 채용공고. 누르면 Alarm.link 의 지원 일정이 열린다
    JOB_DOCUMENT_RESULT,            // 오늘 서류 발표
    JOB_INTERVIEW,                  // 내일 면접
    JOB_FINAL_RESULT,               // 오늘 최종 발표
    JOB_APPLICATION_CHANGED,        // 공고에 발표·면접 날짜가 새로 나오거나 바뀜

    // 친구 (글 알람)
    FRIEND_REQUEST,                 // 친구 요청을 받음
    FRIEND_ADDED,                   // 상대가 받아 주어 친구가 됨
    MEETUP_INVITED,                 // 친구가 그날 볼지 물어봄
    MEETUP_SETTLED,                 // 친구가 나와 만나기로 적음
    MEETUP_CANCELLED,               // 친구가 약속을 취소함
    MEETUP_ANSWERED,                // 물어본 친구가 답함
    USER_REPORT_RESULT,             // 내가 신고한 것을 확인함

    // 병동 (글 알람)
    WARD_JOIN_REQUEST,              // 내가 맡은 병동에 누가 들어오고 싶어 함
    WARD_JOINED,                    // 확인을 기다리던 병동에 들어감
    WARD_ROSTER,                    // 근무표가 올라오거나 내 근무가 바뀜
    WARD_OWNER,                     // 병동을 맡게 됨

    // 근무에 맞춘 알람 (글 알람)
    WAKE_HELP_REQUEST,              // 알람에 답이 없으면 깨워 달라는 부탁을 받음
    WAKE_HELP_ACCEPTED,             // 부탁한 사람이 깨워 주기로 함
    WAKE_HELP_ENDED,                // 깨워 주기로 한 사람이 그만둠
    WAKE_NO_ANSWER,                 // 깨워 주기로 한 사람이 알람에 답이 없음
    WAKE_ANSWERED,                  // 답이 없던 사람이 일어남
    WAKE_ALARM_UNCONFIRMED,         // 바뀐 근무를 폰이 몰라 내일 알람이 틀릴 수 있음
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

/** 북마크한 공고의 내용이 바뀐 알람 */
val CHANGE_ALARM_TYPES: Set<AlarmType> = setOf(AlarmType.JOB_CHANGED, AlarmType.EVENT_CHANGED)

/*
 * 알림함 API 가 앱에 주는 종류. 앱은 모르는 종류를 받으면 업데이트 안내를 띄우므로, 이미 배포된 앱이 아는 종류만 적어 둔다.
 * 새 종류는 아래 집합에 더하지 않는다. includeAll=true 를 보낸 앱은 종류를 거르지 않고 모두 받는다
 */

/** 첫 알림함(V1)이 아는 종류: 행사 */
val V1_INBOX_ALARM_TYPES: Set<AlarmType> = setOf(
    AlarmType.EVENT_START,
    AlarmType.RECRUITMENT_START,
    AlarmType.RECRUITMENT_END,
    AlarmType.EVENT_SUBSCRIPTION_KEYWORD,
    AlarmType.EVENT_SUBSCRIPTION_HOST,
    AlarmType.EVENT_SUBSCRIPTION_TYPE,
)

/** V2 알림함이 기본으로 주는 종류: 행사와 채용 구독 */
val V2_INBOX_ALARM_TYPES: Set<AlarmType> = V1_INBOX_ALARM_TYPES + setOf(
    AlarmType.JOB_SUBSCRIPTION_KEYWORD,
    AlarmType.JOB_SUBSCRIPTION_COMPANY,
)

/** 봉사 화면이 있는 앱(includeVolunteer=true)에 주는 종류 */
val V2_VOLUNTEER_INBOX_ALARM_TYPES: Set<AlarmType> = V2_INBOX_ALARM_TYPES + setOf(
    AlarmType.VOLUNTEER_SUBSCRIPTION_ORGANIZATION,
    AlarmType.VOLUNTEER_SUBSCRIPTION_KEYWORD,
    AlarmType.VOLUNTEER_SUBSCRIPTION_REGION,
    AlarmType.VOLUNTEER_RECRUITMENT_END,
    AlarmType.VOLUNTEER_RECRUITMENT_START,
)
