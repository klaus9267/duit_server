package duit.server.domain.assistant.ui

import com.fasterxml.jackson.databind.node.ObjectNode

/**
 * AI 비서 위젯이 가리킬 수 있는 듀잇 데이터. 위젯은 `"job:123"` 처럼 참조만 쓰고, 화면에 보일 값(제목·마감일·북마크 여부)은
 * 서버가 DB 에서 채운다 — 모델이 제목이나 날짜를 지어내도 화면에는 실제 값이 나간다.
 */
enum class EntityKind(val code: String) {
    EVENT("event"),
    JOB("job"),
    COMPANY("company"),
    VOLUNTEER("volunteer");

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun fromCode(code: String): EntityKind? = byCode[code.trim().lowercase()]
    }
}

data class EntityRef(val kind: EntityKind, val id: Long) {
    val key: String get() = "${kind.code}:$id"

    override fun toString(): String = key

    companion object {
        private val PATTERN = Regex("""^\s*([a-zA-Z]+)\s*:\s*(\d{1,18})\s*$""")

        /** `"job:123"` → [EntityRef]. 형식이 틀리거나 모르는 종류면 null */
        fun parse(raw: String?): EntityRef? {
            val match = raw?.let(PATTERN::matchEntire) ?: return null
            val kind = EntityKind.fromCode(match.groupValues[1]) ?: return null
            val id = match.groupValues[2].toLongOrNull()?.takeIf { it > 0 } ?: return null
            return EntityRef(kind, id)
        }
    }
}

/**
 * 위젯이 가리킨 엔티티를 화면용 값으로 채운다. 호출한 사용자의 북마크 여부도 담는다 (구현이 사용자 범위에 묶여 있다).
 * 없는(또는 보여 줄 수 없는) 엔티티는 결과 맵에서 빠진다 — 검증기가 그 참조를 오류로 돌려준다.
 */
fun interface WidgetEntityHydrator {
    fun hydrate(refs: Set<EntityRef>): Map<EntityRef, ObjectNode>
}

/**
 * 위젯 버튼의 서버 동작(북마크·알림 구독 등)을 실행할 수 있는 일회성 동작 ID 로 바꾼다.
 * 모델은 동작을 "제안"만 하고, 실제 실행은 사용자가 버튼을 눌렀을 때 서버가 ID 로 찾아 그 사용자 권한으로 한다.
 * 동작이 성립하지 않으면(없는 공고, 남의 구독 등) [IllegalArgumentException] 을 던진다 — 검증기가 오류로 바꾼다.
 */
fun interface WidgetActionMinter {
    fun mint(action: ServerActionSpec): String
}

enum class ServerActionType {
    /** target 북마크 켜기 */
    BOOKMARK_ADD,

    /** target 북마크 끄기 */
    BOOKMARK_REMOVE,

    /** 새 글 알림 구독 만들기 (params: SubscriptionCreateRequest 와 같은 키) */
    SUBSCRIBE,

    /** 알림 구독 끊기 (params.subscriptionIds) */
    UNSUBSCRIBE,

    /** 비서가 근무표를 읽어도 된다. 모델은 만들 수 없고 get_my_duties 가 물을 때만 만든다 */
    DUTY_ACCESS_ALLOW,

    /** 읽지 말라고 했다 */
    DUTY_ACCESS_DECLINE;

    /** 누르면 멈춰 둔 질문에 이어서 답할 수 있다 */
    val resendsQuestion: Boolean get() = this == DUTY_ACCESS_ALLOW
}

data class ServerActionSpec(
    val type: ServerActionType,
    val target: EntityRef? = null,
    val params: Map<String, Any?> = emptyMap(),
    /** 버튼에 보일 문구 (감사 기록·확인 문구에 쓴다) */
    val label: String,
)

data class WidgetIssue(val path: String, val message: String) {
    override fun toString(): String = "$path: $message"
}

sealed interface WidgetValidationResult {
    val warnings: List<WidgetIssue>

    /**
     * @property widget 정규화한 위젯 (`v`, `id`, `state`, `computed`, `root`). 클라이언트에 그대로 보낸다
     * @property fallbackText 위젯을 그리지 못하는 클라이언트·알림 미리보기에 쓸 글
     * @property entityRefs 위젯이 가리킨 엔티티 (클라이언트 캐시 갱신·분석용)
     */
    data class Valid(
        val widget: ObjectNode,
        val fallbackText: String,
        val entityRefs: Set<EntityRef>,
        override val warnings: List<WidgetIssue> = emptyList(),
    ) : WidgetValidationResult

    /** 모델에게 그대로 돌려줘 고치게 한다. 경로는 `root.children[2].bind` 처럼 쓴다 */
    data class Invalid(
        val errors: List<WidgetIssue>,
        override val warnings: List<WidgetIssue> = emptyList(),
    ) : WidgetValidationResult
}
