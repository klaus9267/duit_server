package duit.server.domain.assistant.dto

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.assistant.ui.EntityRef

/** 질문할 때 사용자가 보던 앱 화면. 모델에게는 "[보던 화면: 채용 공고 상세 job:123]" 처럼 전한다 */
enum class AssistantScreen(val label: String) {
    HOME("홈"),
    EVENTS("행사 목록"),
    EVENT_DETAIL("행사 상세"),
    JOBS("채용 공고 목록"),
    JOB_DETAIL("채용 공고 상세"),
    COMPANIES("병원·기관 목록"),
    COMPANY_DETAIL("병원·기관 상세"),
    VOLUNTEERS("봉사 목록"),
    VOLUNTEER_DETAIL("봉사 상세"),
    BOOKMARKS("북마크"),
    CALENDAR("캘린더"),
    NOTIFICATIONS("알림함"),
    ALERTS("알림 구독"),
    MY_PAGE("마이페이지"),
    SETTINGS("설정"),
    ASSISTANT("AI 비서"),
    OTHER("기타"),
}

/**
 * 보던 화면과 그 화면의 항목. 자유 글을 받지 않는다 (화면 문맥으로 지시를 끼워 넣지 못하게).
 */
data class AssistantScreenContext(
    val screen: AssistantScreen,
    val ref: EntityRef? = null,
) {
    val label: String get() = screen.label + (ref?.let { " $it" } ?: "")

    fun toJson(mapper: ObjectMapper): String = mapper.writeValueAsString(
        mapper.createObjectNode().put("screen", screen.name).apply { ref?.let { put("ref", it.key) } }
    )

    companion object {
        fun of(screen: String?, ref: String?): AssistantScreenContext? {
            val parsed = screen?.trim()?.takeIf(String::isNotEmpty)?.let { raw ->
                AssistantScreen.entries.firstOrNull { it.name.equals(raw.replace('-', '_'), ignoreCase = true) } ?: AssistantScreen.OTHER
            } ?: return null
            return AssistantScreenContext(parsed, EntityRef.parse(ref))
        }

        fun fromJson(json: String?, mapper: ObjectMapper): AssistantScreenContext? {
            val node = json?.takeIf(String::isNotBlank)?.let { runCatching { mapper.readTree(it) }.getOrNull() } ?: return null
            return of(node.path("screen").asText(null), node.path("ref").asText(null))
        }
    }
}
