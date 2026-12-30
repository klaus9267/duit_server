package duit.server.domain.alarm.dto

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.eventtype.service.EventTypeSnapshot
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

/**
 * 알람 응답 V2 — 이벤트/채용 알람 모두 폴리모픽 [AlarmTargetResponse] 로 노출.
 *
 * 기존 [AlarmResponse] (V1, 이벤트 전용) 는 후방 호환을 위해 유지.
 */
@Schema(description = "알람 응답 V2 — 폴리모픽 target 지원")
data class AlarmResponseV2(
    @field:Schema(description = "알람 ID", example = "42")
    val id: Long,

    @field:Schema(description = "알람 사유", example = "EVENT_SUBSCRIPTION_HOST")
    val type: AlarmType,

    @field:Schema(
        description = "대상 (target). 글만 있는 알람은 null 이고, includeAll=true 로 요청했을 때만 그런 알람을 준다",
        nullable = true,
    )
    val target: AlarmTargetResponse?,

    @field:Schema(
        description = "알림함에 보여 줄 제목. 앱이 모르는 type 이면 title·body 를 그대로 보여 준다 (앞으로 더하는 종류는 항상 title 을 채운다). " +
            "예전부터 있던 종류는 null 일 수 있고, 그때는 type 과 target 으로 문구를 만든다",
        example = "가람대학교병원 채용 마감 3일 전",
        nullable = true,
    )
    val title: String?,

    @field:Schema(description = "알림함에 보여 줄 내용", example = "2027년 상반기 신규간호사 채용 · 12월 30일까지", nullable = true)
    val body: String?,

    @field:Schema(
        description = "눌렀을 때 앱에서 열 곳. 있으면 target 이 있어도 이곳을 연다 (지원 일정, 친구, 병동)",
        example = "/job-applications/42",
        nullable = true,
    )
    val link: String?,

    @field:Schema(description = "읽음 여부", example = "false")
    val isRead: Boolean,

    @field:Schema(
        description = "알림을 울린 구독 대상 이름 — 키워드, 주최명, 회사명, 행사 유형명. 북마크 알람과 이 필드 도입 전 알람은 null",
        example = "간호사",
        nullable = true,
    )
    val subscriptionLabel: String?,

    @field:Schema(description = "생성 시각")
    val createdAt: LocalDateTime,
) {
    companion object {
        fun from(alarm: Alarm, types: EventTypeSnapshot): AlarmResponseV2 = AlarmResponseV2(
            id = alarm.id!!,
            type = alarm.type,
            target = AlarmTargetResponseFactory.from(alarm, types),
            title = alarm.title,
            body = alarm.body,
            link = alarm.link,
            isRead = alarm.isRead,
            subscriptionLabel = alarm.subscriptionLabel,
            createdAt = alarm.createdAt,
        )
    }
}
