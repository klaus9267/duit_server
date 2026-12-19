package duit.server.domain.volunteer.entity

enum class VolunteerLocationPrecision {
    /** 공고에 적힌 좌표 */
    EXACT,

    /** 공고에 좌표가 없어 같은 시군구 공고 좌표의 평균을 쓴다 (거리순 정렬용 근삿값) */
    DISTRICT,
}
