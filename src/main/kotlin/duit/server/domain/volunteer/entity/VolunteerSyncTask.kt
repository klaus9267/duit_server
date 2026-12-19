package duit.server.domain.volunteer.entity

import java.time.Duration

/**
 * 봉사 수집 작업. 스케줄러가 10분마다 돌며 [interval] 이 지난 작업을 순서대로 실행한다 (VolunteerSyncScheduler).
 * 실행 기록이 DB 에 있어 재배포로 서버가 바뀌어도 주기가 이어진다.
 *
 * 외부 호출 예산 (개발 계정 기준, 운영 계정은 배포 후 신청):
 *  - 1365 목록: 1시간마다 10쪽 → 하루 240회 / 1,000회
 *  - 1365 상세: 관련 분류의 새 공고와 주 1회 갱신만, 하루 900회에서 멈춘다
 *  - VMS 목록: 6시간마다 지역 16곳 → 하루 64회 남짓 / 10,000회
 *  - VMS 센터: 주 1회 약 15쪽
 *  - VMS 상세는 API 가 아니라 공개 모집글 페이지라 1초에 한 건씩만 읽는다
 */
enum class VolunteerSyncTask(val interval: Duration) {
    /** DU-IT 봉사 행사를 카드로 옮긴다 (DB 만 읽는다) */
    DUIT_EVENTS(Duration.ofMinutes(10)),
    V1365_LIST(Duration.ofHours(1)),
    V1365_DETAIL(Duration.ofMinutes(50)),
    VMS_CENTERS(Duration.ofDays(7)),
    VMS_LIST(Duration.ofHours(6)),
    VMS_CLOSED(Duration.ofDays(1)),
    VMS_DETAIL(Duration.ofMinutes(50)),

    /** 날짜가 지난 공고의 상태를 바꾼다 (DB 만) */
    STATUS(Duration.ofMinutes(10)),

    /** 새로 열린 카드를 구독자에게 알린다 (DB 만) */
    NOTIFY(Duration.ofMinutes(10));
}
