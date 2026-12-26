package duit.server.domain.assistant.dto

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.assistant.entity.AssistantFeedback
import duit.server.domain.assistant.entity.AssistantMemoryCategory
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

@Schema(description = "AI 비서에게 보내는 메시지. 응답은 text/event-stream 이다 (이벤트 형식은 rules/assistant.md)")
data class AssistantMessageRequest(
    @field:Schema(
        description = "클라이언트가 만든 메시지 ID (영문·숫자·-_:. 64자 이하). 같은 ID 로 다시 보내면 새로 묻지 않고 그 답에 다시 붙는다",
        example = "a3f1c2e0-6f1b-4c1e-9d3a-1b2c3d4e5f60",
    )
    val clientMessageId: String? = null,

    @field:Schema(description = "질문 (2,000자 이하)", example = "서울 대학병원 신규 간호사 공고 마감 순으로 보여줘")
    val text: String? = null,

    @field:Schema(description = "보던 화면 (HOME, JOB_DETAIL 등 AssistantScreen). 모르는 값은 OTHER", example = "JOB_DETAIL")
    val screen: String? = null,

    @field:Schema(description = "보던 화면의 항목 (event:1, job:2, company:3, volunteer:4)", example = "job:123")
    val ref: String? = null,
)

@Schema(description = "위젯에 넣은 값. 위젯 하나의 값을 통째로 보낸다 (형식은 rules/assistant.md \"위젯 입력\")")
data class AssistantWidgetInputsRequest(
    @field:Schema(description = "{\"state\":{이름:값}, \"quizzes\":{노드 경로:{answers:{문제 id:고른 값}, index, finished}}}. 32KB 까지")
    val inputs: JsonNode? = null,

    @field:Schema(
        description = "보낸 기기 (앱이 실행마다 만든 임의 ID, 영문·숫자·-_ 64자 이하). 실시간 알림에 실려 보낸 기기가 자기 것을 알아본다",
        example = "d-3f1c2e0a9b",
    )
    val deviceId: String? = null,
)

@Schema(description = "답 평가. feedback 을 비우면 평가를 지운다")
data class AssistantFeedbackRequest(
    @field:Schema(description = "UP(좋아요) / DOWN(아쉬워요)", example = "DOWN")
    val feedback: AssistantFeedback? = null,

    @field:Size(max = 300, message = "이유는 300자 이하여야 합니다")
    @field:Schema(description = "아쉬운 이유 (선택)", example = "마감된 공고가 섞여 있어요")
    val reason: String? = null,
)

@Schema(description = "기억 추가")
data class AssistantMemoryCreateRequest(
    @field:NotNull(message = "category 는 필수입니다")
    @field:Schema(description = "분류", example = "PREFERENCE")
    val category: AssistantMemoryCategory?,

    @field:NotBlank(message = "내용을 입력해 주세요")
    @field:Size(max = 300, message = "기억은 300자 이하여야 합니다")
    @field:Schema(description = "기억할 내용", example = "서울·경기 대학병원 위주로 찾고 있어요")
    val content: String?,
)

@Schema(description = "기억 수정. 보낸 값만 바꾼다")
data class AssistantMemoryUpdateRequest(
    @field:Schema(description = "분류", example = "GOAL")
    val category: AssistantMemoryCategory? = null,

    @field:Size(max = 300, message = "기억은 300자 이하여야 합니다")
    @field:Schema(description = "내용", example = "2027년 2월 국시 합격")
    val content: String? = null,
)

@Schema(description = "기억 기능 켜기·끄기")
data class AssistantMemorySettingsRequest(
    @field:NotNull(message = "enabled 는 필수입니다")
    @field:Schema(description = "끄면 비서가 기억을 쓰지도 새로 저장하지도 않는다 (저장된 기억은 남는다)", example = "true")
    val enabled: Boolean?,
)

@Schema(description = "근무표 읽기 켜기·끄기")
data class AssistantDutyAccessRequest(
    @field:NotNull(message = "allowed 는 필수입니다")
    @field:Schema(description = "끄면 비서가 근무표를 바로 읽지 못하고, 근무표를 보고 한 지난 답도 다시 보지 못한다", example = "true")
    val allowed: Boolean?,
)

@Schema(description = "AI 비서 운영 스위치 (관리자)")
data class AssistantControlRequest(
    @field:NotNull(message = "paused 는 필수입니다")
    @field:Schema(description = "true 면 모든 사용자의 질문을 받지 않는다", example = "false")
    val paused: Boolean?,

    @field:Size(max = 200, message = "안내 문구는 200자 이하여야 합니다")
    @field:Schema(description = "멈춘 동안 사용자에게 보일 말 (비우면 기본 문구)", example = "AI 비서를 더 좋게 고치고 있어요. 오후 3시에 다시 만나요!")
    val pauseMessage: String? = null,

    @field:Schema(description = "공급자 거절로 잠시 닫힌 것도 푼다", example = "true")
    val clearProviderBlock: Boolean = false,
)
