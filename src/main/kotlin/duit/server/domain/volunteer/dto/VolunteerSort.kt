package duit.server.domain.volunteer.dto

enum class VolunteerSort {
    /** 마감 임박순 (마감일을 모르는 카드는 맨 뒤) */
    DEADLINE,

    /** 최근 등록순 (새 회차가 올라오면 앞으로 온다) */
    LATEST,

    /** 가까운 순 (latitude, longitude 필요. 좌표를 모르는 카드는 빠진다) */
    DISTANCE,
}
