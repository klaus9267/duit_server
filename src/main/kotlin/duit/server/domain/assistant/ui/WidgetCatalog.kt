package duit.server.domain.assistant.ui

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.BooleanNode
import com.fasterxml.jackson.databind.node.TextNode

/** 노드·동작 속성 규칙. [WidgetValidator] 가 이 규칙대로 검사하고 정리한다 */
internal sealed interface PropSpec {
    val required: Boolean
}

/** 글자. [interpolated] 면 `{{식}}` 을 계산해 보여 준다 */
internal data class TextSpec(
    override val required: Boolean = false,
    val max: Int = WidgetCatalog.MAX_TEXT,
    val interpolated: Boolean = false,
    val extraNames: Set<String> = emptySet(),
) : PropSpec

internal data class EnumSpec(
    val values: List<String>,
    override val required: Boolean = false,
    /** 자주 틀리는 값 → 바른 값 (키는 소문자·영숫자만) */
    val aliases: Map<String, String> = emptyMap(),
) : PropSpec

internal data class IntSpec(val range: IntRange, override val required: Boolean = false) : PropSpec

internal data class NumberSpec(
    override val required: Boolean = false,
    val range: ClosedFloatingPointRange<Double>? = null,
) : PropSpec

internal data class BoolSpec(override val required: Boolean = false) : PropSpec

/** `{{ }}` 없이 쓰는 식 (visible, disabled, computed) */
internal data class ExpressionSpec(override val required: Boolean = false) : PropSpec

internal data class ChildrenSpec(val count: IntRange = 1..50, override val required: Boolean = true) : PropSpec

/** 객체 목록. [shorthand] 는 글자·숫자만 준 항목을 채울 필드, [autoIdPrefix] 는 빠진 id 를 만들 때 붙일 앞말 */
internal data class ItemsSpec(
    val count: IntRange,
    val fields: Map<String, PropSpec>,
    override val required: Boolean = true,
    val aliases: Map<String, String> = emptyMap(),
    val shorthand: List<String> = emptyList(),
    val autoIdPrefix: String? = null,
) : PropSpec

internal data class RefSpec(
    val kinds: Set<EntityKind> = EntityKind.entries.toSet(),
    override val required: Boolean = false,
) : PropSpec

/** 입력이 값을 쓰는 state 이름 */
internal data class BindSpec(override val required: Boolean = true) : PropSpec

/** 동작 하나나 1~3개 배열 */
internal data class ActionsSpec(override val required: Boolean = false) : PropSpec

/** 글자·숫자·참거짓 */
internal data class ScalarSpec(override val required: Boolean = false) : PropSpec

/** 아무 JSON (set 동작의 value) */
internal data class JsonSpec(override val required: Boolean = false) : PropSpec

/** `YYYY-MM-DD` 또는 `YYYY-MM-DDTHH:mm` */
internal data class DateSpec(override val required: Boolean = false) : PropSpec

internal data class LabelsSpec(val count: IntRange, override val required: Boolean = true) : PropSpec

/** 숫자나 null 목록 (차트 값) */
internal data class NumbersSpec(override val required: Boolean = true) : PropSpec

internal data class SvgSpec(override val required: Boolean = true) : PropSpec

/** 0~1 숫자나 식 */
internal data class ProgressSpec(override val required: Boolean = true) : PropSpec

/** 표의 행 (columns 를 먼저 읽는다) */
internal data class RowsSpec(override val required: Boolean = true) : PropSpec

internal data class SubscriptionSpec(override val required: Boolean = true) : PropSpec

/** 1 이상의 정수 id */
internal data class IdSpec(override val required: Boolean = false) : PropSpec

internal class NodeSpec(
    val type: String,
    val props: Map<String, PropSpec>,
    /** 자주 틀리는 속성 이름 → 바른 이름 */
    val aliases: Map<String, String> = emptyMap(),
)

/**
 * 위젯 노드 목록. 노드 이름·속성은 클라이언트와의 계약이라 바꾸면 클라이언트도 같이 바꿔야 한다.
 * 별칭(alias)은 모델이 자주 틀리는 이름을 경고와 함께 바로잡을 뿐 출력에는 나가지 않는다.
 */
internal object WidgetCatalog {
    const val MAX_TEXT = 2000

    val TONES = listOf("default", "muted", "primary", "success", "warning", "danger", "info")
    val CALLOUT_TONES = listOf("info", "tip", "success", "warning", "danger")
    val ICONS = listOf(
        "calendar", "clock", "location", "money", "hospital", "briefcase", "school", "heart", "star", "bookmark", "bell",
        "check", "warning", "info", "search", "user", "people", "chart", "book", "sparkle", "lightning", "gift", "phone", "link",
    )
    val PAGES = listOf(
        "home", "events", "jobs", "volunteers", "bookmarks", "calendar", "notifications", "alerts", "settings", "assistant_memory",
    )

    private val TONE_ALIASES = mapOf(
        "error" to "danger", "red" to "danger", "critical" to "danger", "negative" to "danger", "destructive" to "danger",
        "green" to "success", "positive" to "success", "good" to "success", "ok" to "success",
        "yellow" to "warning", "orange" to "warning", "caution" to "warning", "warn" to "warning",
        "blue" to "primary", "accent" to "primary", "brand" to "primary", "highlight" to "primary",
        "gray" to "muted", "grey" to "muted", "secondary" to "muted", "subtle" to "muted",
        "neutral" to "default", "normal" to "default", "plain" to "default",
        "note" to "info", "notice" to "info", "tip" to "info",
    )
    private val CALLOUT_TONE_ALIASES = mapOf(
        "error" to "danger", "critical" to "danger", "danger" to "danger",
        "alert" to "warning", "caution" to "warning", "warn" to "warning",
        "note" to "info", "notice" to "info", "default" to "info", "primary" to "info", "muted" to "info", "neutral" to "info",
        "hint" to "tip", "idea" to "tip", "ok" to "success", "done" to "success", "positive" to "success",
    )
    private val SIZE_ALIASES = mapOf(
        "small" to "sm", "s" to "sm", "medium" to "md", "m" to "md", "normal" to "md", "default" to "md",
        "large" to "lg", "l" to "lg", "big" to "lg", "xl" to "lg", "xxl" to "lg",
        "xsmall" to "xs", "extrasmall" to "xs", "tiny" to "xs", "zero" to "none", "0" to "none", "no" to "none",
    )
    private val ALIGN_ALIASES = mapOf(
        "left" to "start", "top" to "start", "leading" to "start", "right" to "end", "bottom" to "end", "trailing" to "end",
        "middle" to "center", "centre" to "center", "fill" to "stretch", "full" to "stretch", "justify" to "stretch",
    )
    private val ROW_ALIGN_ALIASES = ALIGN_ALIASES + mapOf(
        "between" to "spaceBetween", "justify" to "spaceBetween", "spread" to "spaceBetween", "apart" to "spaceBetween",
    )
    private val ICON_ALIASES = mapOf(
        "time" to "clock", "schedule" to "clock", "alarm" to "bell", "map" to "location", "pin" to "location", "place" to "location",
        "won" to "money", "dollar" to "money", "salary" to "money", "pay" to "money", "cash" to "money",
        "job" to "briefcase", "work" to "briefcase", "career" to "briefcase", "education" to "school", "graduation" to "school",
        "like" to "heart", "love" to "heart", "favorite" to "star", "notification" to "bell", "ok" to "check", "done" to "check",
        "checkcircle" to "check", "alert" to "warning", "error" to "warning", "caution" to "warning", "help" to "info",
        "question" to "info", "person" to "user", "profile" to "user", "group" to "people", "users" to "people", "team" to "people",
        "graph" to "chart", "stats" to "chart", "analytics" to "chart", "docs" to "book", "study" to "book",
        "magic" to "sparkle", "ai" to "sparkle", "stars" to "sparkle", "bolt" to "lightning", "flash" to "lightning",
        "present" to "gift", "call" to "phone", "tel" to "phone", "telephone" to "phone", "url" to "link", "external" to "link",
        "medical" to "hospital", "clinic" to "hospital", "health" to "hospital", "date" to "calendar", "event" to "calendar",
    )
    private val PAGE_ALIASES = mapOf(
        "main" to "home", "event" to "events", "job" to "jobs", "recruit" to "jobs", "recruitment" to "jobs",
        "volunteer" to "volunteers", "bookmark" to "bookmarks", "saved" to "bookmarks", "favorites" to "bookmarks",
        "schedule" to "calendar", "notification" to "notifications", "inbox" to "notifications",
        "alert" to "alerts", "subscriptions" to "alerts", "keywordalerts" to "alerts",
        "setting" to "settings", "preferences" to "settings", "memory" to "assistant_memory", "memories" to "assistant_memory",
    )

    private val GAP = EnumSpec(listOf("none", "xs", "sm", "md", "lg"), aliases = SIZE_ALIASES)
    private val COLUMN_ALIGN = EnumSpec(listOf("start", "center", "end", "stretch"), aliases = ALIGN_ALIASES)
    private val ROW_ALIGN = EnumSpec(listOf("start", "center", "end", "spaceBetween"), aliases = ROW_ALIGN_ALIASES)
    private val TEXT_ALIGN = EnumSpec(listOf("start", "center", "end"), aliases = ALIGN_ALIASES)
    private val TEXT_STYLE = EnumSpec(
        listOf("title", "subtitle", "body", "caption", "label", "mono"),
        aliases = mapOf(
            "heading" to "title", "headline" to "title", "h1" to "title", "h2" to "title", "display" to "title", "large" to "title",
            "h3" to "subtitle", "h4" to "subtitle", "h5" to "subtitle", "subheading" to "subtitle", "subhead" to "subtitle",
            "paragraph" to "body", "p" to "body", "normal" to "body", "default" to "body", "regular" to "body", "text" to "body",
            "small" to "caption", "footnote" to "caption", "hint" to "caption", "meta" to "caption", "note" to "caption",
            "overline" to "label", "eyebrow" to "label", "tag" to "label", "code" to "mono", "monospace" to "mono",
        ),
    )
    private val WEIGHT = EnumSpec(
        listOf("regular", "medium", "bold"),
        aliases = mapOf(
            "normal" to "regular", "light" to "regular", "thin" to "regular", "300" to "regular", "400" to "regular",
            "semibold" to "medium", "500" to "medium", "600" to "medium",
            "700" to "bold", "800" to "bold", "900" to "bold", "bolder" to "bold", "heavy" to "bold", "strong" to "bold",
        ),
    )
    private val BUTTON_STYLE = EnumSpec(
        listOf("primary", "secondary", "ghost", "danger"),
        aliases = mapOf(
            "filled" to "primary", "solid" to "primary", "main" to "primary", "cta" to "primary", "contained" to "primary",
            "outline" to "secondary", "outlined" to "secondary", "tonal" to "secondary", "default" to "secondary", "muted" to "secondary",
            "text" to "ghost", "link" to "ghost", "plain" to "ghost", "flat" to "ghost", "tertiary" to "ghost",
            "destructive" to "danger", "warning" to "danger", "error" to "danger", "delete" to "danger",
        ),
    )
    private val CHOICE_STYLE = EnumSpec(
        listOf("radio", "chips", "buttons"),
        aliases = mapOf(
            "radios" to "radio", "list" to "radio", "chip" to "chips", "pill" to "chips", "pills" to "chips", "tags" to "chips",
            "button" to "buttons", "segmented" to "buttons", "segment" to "buttons",
        ),
    )
    private val CHART_KIND = EnumSpec(
        listOf("bar", "line", "pie", "donut"),
        required = true,
        aliases = mapOf(
            "column" to "bar", "columns" to "bar", "barchart" to "bar", "histogram" to "bar",
            "area" to "line", "linechart" to "line", "trend" to "line", "sparkline" to "line",
            "piechart" to "pie", "circle" to "pie", "doughnut" to "donut", "ring" to "donut", "donutchart" to "donut",
        ),
    )

    private val LAYOUT_ALIASES = mapOf("items" to "children", "content" to "children", "spacing" to "gap")
    private val BIND_ALIASES = mapOf(
        "key" to "bind", "stateKey" to "bind", "name" to "bind", "state" to "bind", "binding" to "bind", "model" to "bind",
    )
    private val REF_ALIASES = mapOf("entity" to "ref", "target" to "ref", "entityRef" to "ref", "id" to "ref")

    private fun props(vararg pairs: Pair<String, PropSpec>): Map<String, PropSpec> = linkedMapOf(*pairs)

    private fun node(type: String, vararg pairs: Pair<String, PropSpec>, aliases: Map<String, String> = emptyMap()) =
        NodeSpec(type, linkedMapOf(*pairs), aliases)

    private fun tone(required: Boolean = false) = EnumSpec(TONES, required, TONE_ALIASES)

    private fun icon(required: Boolean = false) = EnumSpec(ICONS, required, ICON_ALIASES)

    private fun text(required: Boolean = false, max: Int = MAX_TEXT) = TextSpec(required, max)

    private fun interpolated(required: Boolean = false, max: Int = MAX_TEXT) = TextSpec(required, max, interpolated = true)

    private val STAT_FIELDS = props(
        "label" to text(required = true, max = 100),
        "value" to interpolated(required = true, max = 100),
        "caption" to interpolated(max = 200),
        "tone" to tone(),
        "icon" to icon(),
    )
    private val STAT_ALIASES = mapOf("title" to "label", "name" to "label", "text" to "value", "description" to "caption")

    private fun card(kind: EntityKind) = node(
        "${kind.code}_card",
        "ref" to RefSpec(setOf(kind), required = true),
        "note" to text(max = 200),
        "variant" to EnumSpec(
            listOf("compact", "full"),
            aliases = mapOf("small" to "compact", "mini" to "compact", "detail" to "full", "large" to "full", "expanded" to "full"),
        ),
        aliases = REF_ALIASES,
    )

    val NODES: Map<String, NodeSpec> = listOf(
        node("column", "children" to ChildrenSpec(1..50), "gap" to GAP, "align" to COLUMN_ALIGN, aliases = LAYOUT_ALIASES),
        node("row", "children" to ChildrenSpec(1..12), "gap" to GAP, "align" to ROW_ALIGN, "wrap" to BoolSpec(), aliases = LAYOUT_ALIASES),
        node(
            "card", "children" to ChildrenSpec(), "tone" to tone(), "title" to text(max = 200), "subtitle" to text(max = 300),
            aliases = LAYOUT_ALIASES + ("header" to "title"),
        ),
        node("section", "title" to text(max = 200), "subtitle" to text(max = 300), "children" to ChildrenSpec(), aliases = LAYOUT_ALIASES),
        node("grid", "columns" to IntSpec(2..4, required = true), "children" to ChildrenSpec(), aliases = LAYOUT_ALIASES + ("cols" to "columns")),
        node(
            "tabs",
            "tabs" to ItemsSpec(
                2..6, props("label" to text(required = true, max = 40), "children" to ChildrenSpec()),
                aliases = mapOf("title" to "label", "name" to "label", "items" to "children", "content" to "children"),
            ),
            aliases = mapOf("items" to "tabs"),
        ),
        node(
            "accordion",
            "items" to ItemsSpec(
                1..20, props("title" to text(required = true, max = 200), "children" to ChildrenSpec()),
                aliases = mapOf("label" to "title", "content" to "children", "items" to "children"),
            ),
            "expanded" to IntSpec(0..19),
            aliases = mapOf("sections" to "items", "panels" to "items"),
        ),
        node("divider"),
        node("spacer", "size" to EnumSpec(listOf("xs", "sm", "md", "lg"), aliases = SIZE_ALIASES)),
        node(
            "text", "value" to interpolated(required = true), "style" to TEXT_STYLE, "tone" to tone(), "weight" to WEIGHT,
            "align" to TEXT_ALIGN, "maxLines" to IntSpec(1..20),
            aliases = mapOf("text" to "value", "content" to "value", "variant" to "style", "color" to "tone"),
        ),
        node(
            "markdown", "value" to interpolated(required = true, max = 6000),
            aliases = mapOf("text" to "value", "content" to "value", "md" to "value", "markdown" to "value", "body" to "value"),
        ),
        node("badge", "label" to interpolated(required = true, max = 60), "tone" to tone(), aliases = mapOf("text" to "label", "value" to "label", "color" to "tone")),
        node("icon", "name" to icon(required = true), "tone" to tone(), "size" to EnumSpec(listOf("sm", "md", "lg"), aliases = SIZE_ALIASES), aliases = mapOf("icon" to "name", "color" to "tone")),
        node("image", "ref" to RefSpec(setOf(EntityKind.EVENT), required = true), aliases = REF_ALIASES),
        node(
            "key_value",
            "items" to ItemsSpec(
                1..30, props("label" to text(required = true, max = 100), "value" to interpolated(required = true, max = 500), "tone" to tone()),
                aliases = mapOf("key" to "label", "name" to "label", "title" to "label", "text" to "value"),
            ),
            aliases = mapOf("rows" to "items", "pairs" to "items", "fields" to "items"),
        ),
        node(
            "list",
            "items" to ItemsSpec(
                1..50,
                props(
                    "title" to interpolated(required = true, max = 300),
                    "subtitle" to interpolated(max = 500),
                    "trailing" to interpolated(max = 100),
                    "icon" to icon(),
                    "target" to RefSpec(),
                    "action" to ActionsSpec(),
                ),
                aliases = mapOf("label" to "title", "text" to "title", "description" to "subtitle", "value" to "trailing", "ref" to "target", "actions" to "action"),
                shorthand = listOf("title"),
            ),
            "ordered" to BoolSpec(),
        ),
        node(
            "table",
            "columns" to ItemsSpec(
                1..8, props("key" to text(required = true, max = 40), "label" to text(required = true, max = 100), "align" to TEXT_ALIGN),
                aliases = mapOf("title" to "label", "name" to "label", "header" to "label", "id" to "key", "field" to "key"),
                shorthand = listOf("key", "label"),
            ),
            "rows" to RowsSpec(),
            "caption" to text(max = 300),
            "highlightRow" to IntSpec(0..29),
            aliases = mapOf("data" to "rows", "headers" to "columns", "title" to "caption"),
        ),
        NodeSpec("stat", STAT_FIELDS, STAT_ALIASES),
        node("stat_grid", "items" to ItemsSpec(1..8, STAT_FIELDS, aliases = STAT_ALIASES), aliases = mapOf("stats" to "items", "metrics" to "items")),
        node("progress", "value" to ProgressSpec(), "label" to interpolated(max = 200), "tone" to tone(), aliases = mapOf("percent" to "value", "ratio" to "value")),
        node(
            "timeline",
            "items" to ItemsSpec(
                1..30,
                props(
                    "date" to DateSpec(required = true),
                    "title" to interpolated(required = true, max = 300),
                    "subtitle" to interpolated(max = 500),
                    "tone" to tone(),
                    "target" to RefSpec(),
                ),
                aliases = mapOf("at" to "date", "time" to "date", "label" to "title", "text" to "title", "description" to "subtitle", "ref" to "target"),
            ),
            aliases = mapOf("events" to "items", "steps" to "items"),
        ),
        node(
            "callout", "tone" to EnumSpec(CALLOUT_TONES, required = true, aliases = CALLOUT_TONE_ALIASES), "title" to text(max = 200),
            "text" to interpolated(required = true),
            aliases = mapOf("value" to "text", "content" to "text", "body" to "text", "message" to "text", "variant" to "tone", "kind" to "tone"),
        ),
        node(
            "chart",
            "kind" to CHART_KIND,
            "labels" to LabelsSpec(1..60),
            "series" to ItemsSpec(1..6, props("name" to text(required = true, max = 60), "values" to NumbersSpec()), aliases = mapOf("label" to "name", "data" to "values")),
            "unit" to text(max = 20),
            "stacked" to BoolSpec(),
            "height" to IntSpec(120..400),
            "caption" to text(max = 300),
            aliases = mapOf("chartType" to "kind", "variant" to "kind", "datasets" to "series", "categories" to "labels"),
        ),
        node(
            "countdown", "to" to DateSpec(required = true), "label" to text(max = 100), "endedText" to text(max = 100),
            aliases = mapOf("date" to "to", "until" to "to", "target" to "to", "deadline" to "to"),
        ),
        node(
            "svg", "svg" to SvgSpec(), "alt" to text(required = true, max = 300), "height" to IntSpec(60..600),
            aliases = mapOf("content" to "svg", "code" to "svg", "markup" to "svg", "source" to "svg", "description" to "alt", "title" to "alt"),
        ),
        card(EntityKind.EVENT),
        card(EntityKind.JOB),
        card(EntityKind.COMPANY),
        card(EntityKind.VOLUNTEER),
        node(
            "entity_list",
            "items" to ItemsSpec(
                1..20, props("ref" to RefSpec(required = true), "note" to text(max = 200)),
                aliases = REF_ALIASES, shorthand = listOf("ref"),
            ),
            "layout" to EnumSpec(
                listOf("list", "carousel"),
                aliases = mapOf("vertical" to "list", "column" to "list", "stack" to "list", "horizontal" to "carousel", "slider" to "carousel", "scroll" to "carousel", "row" to "carousel", "cards" to "carousel"),
            ),
            "title" to text(max = 100),
            aliases = mapOf("refs" to "items", "entities" to "items", "cards" to "items"),
        ),
        node(
            "choice",
            "bind" to BindSpec(),
            "options" to ItemsSpec(
                2..12, props("label" to text(required = true, max = 100), "value" to ScalarSpec(required = true)),
                aliases = mapOf("text" to "label", "name" to "label", "title" to "label"),
                shorthand = listOf("label", "value"),
            ),
            "multiple" to BoolSpec(),
            "style" to CHOICE_STYLE,
            "label" to text(max = 200),
            aliases = BIND_ALIASES + mapOf("choices" to "options", "items" to "options", "question" to "label", "title" to "label"),
        ),
        node("toggle", "bind" to BindSpec(), "label" to text(required = true, max = 200), aliases = BIND_ALIASES + ("title" to "label")),
        node(
            "slider", "bind" to BindSpec(), "min" to NumberSpec(required = true), "max" to NumberSpec(required = true), "step" to NumberSpec(),
            "label" to text(max = 200), "unit" to text(max = 20),
            aliases = BIND_ALIASES + ("title" to "label"),
        ),
        node(
            "number_input", "bind" to BindSpec(), "label" to text(required = true, max = 200), "min" to NumberSpec(), "max" to NumberSpec(),
            "step" to NumberSpec(), "unit" to text(max = 20),
            aliases = BIND_ALIASES + ("title" to "label"),
        ),
        node(
            "text_input", "bind" to BindSpec(), "label" to text(required = true, max = 200), "placeholder" to text(max = 200),
            "multiline" to BoolSpec(), "maxLength" to IntSpec(1..2000),
            aliases = BIND_ALIASES + ("title" to "label"),
        ),
        node(
            "checklist",
            "bind" to BindSpec(),
            "items" to ItemsSpec(
                1..30, props("id" to text(required = true, max = 40), "label" to text(required = true, max = 200), "description" to text(max = 500)),
                aliases = mapOf("text" to "label", "title" to "label"),
                shorthand = listOf("label"),
                autoIdPrefix = "c",
            ),
            aliases = BIND_ALIASES + ("tasks" to "items"),
        ),
        node(
            "quiz",
            "questions" to ItemsSpec(
                1..30,
                props(
                    "id" to text(required = true, max = 40),
                    "prompt" to text(required = true, max = 1000),
                    "choices" to ItemsSpec(
                        2..6, props("label" to text(required = true, max = 200), "value" to ScalarSpec(required = true)),
                        aliases = mapOf("text" to "label"),
                        shorthand = listOf("label", "value"),
                    ),
                    "answer" to ScalarSpec(required = true),
                    "explanation" to text(max = 1000),
                    "ref" to RefSpec(),
                ),
                aliases = mapOf(
                    "question" to "prompt", "text" to "prompt", "title" to "prompt", "options" to "choices",
                    "correct" to "answer", "correctAnswer" to "answer", "explain" to "explanation", "target" to "ref",
                ),
                autoIdPrefix = "q",
            ),
            "title" to text(max = 100),
            "reviewPrompt" to TextSpec(max = 500, interpolated = true, extraNames = setOf("wrong")),
            "passRatio" to NumberSpec(range = 0.0..1.0),
            aliases = mapOf("items" to "questions"),
        ),
        node(
            "button",
            "label" to interpolated(required = true, max = 80),
            "action" to ActionsSpec(required = true),
            "style" to BUTTON_STYLE,
            "icon" to icon(),
            "disabled" to ExpressionSpec(),
            "fullWidth" to BoolSpec(),
            aliases = mapOf(
                "text" to "label", "title" to "label", "actions" to "action", "onPress" to "action", "onClick" to "action",
                "onTap" to "action", "variant" to "style",
            ),
        ),
    ).associateBy { it.type }

    private val COMPACT_TYPES: Map<String, String> = NODES.keys.associateBy(::compact)

    /** 자주 틀리는 type → (바른 type, 비어 있으면 채울 속성) */
    private val TYPE_ALIASES: Map<String, Pair<String, Map<String, JsonNode>>> = buildMap {
        fun alias(type: String, vararg names: String, inject: Map<String, JsonNode> = emptyMap()) =
            names.forEach { put(compact(it), type to inject) }

        fun styleOf(value: String): Map<String, JsonNode> = mapOf("style" to TextNode.valueOf(value))
        fun toneOf(value: String): Map<String, JsonNode> = mapOf("tone" to TextNode.valueOf(value))
        fun kindOf(value: String): Map<String, JsonNode> = mapOf("kind" to TextNode.valueOf(value))

        alias("text", "heading", "header", "title", "h1", "h2", "headline", inject = styleOf("title"))
        alias("text", "subtitle", "subheading", "h3", "h4", inject = styleOf("subtitle"))
        alias("text", "caption", "footnote", inject = styleOf("caption"))
        alias("text", "label", inject = styleOf("label"))
        alias("text", "paragraph", "p", "body", "plain_text", "span")
        alias("markdown", "md", "rich_text")
        alias("column", "vstack", "stack", "container", "box", "view", "vbox", "layout", "group", "col")
        alias("row", "hstack", "hbox", "inline", "flex")
        alias("divider", "hr", "separator", "line")
        alias("spacer", "space", "gap")
        alias("badge", "chip", "tag", "pill", "label_badge")
        alias("image", "img", "picture", "photo", "event_image", "poster")
        alias("key_value", "kv", "key_values", "properties", "definition_list", "info_list", "details", "detail_list")
        alias("list", "list_view", "bullets", "bullet_list", "item_list")
        alias("table", "data_table", "comparison_table", "compare_table", "comparison")
        alias("stat", "metric", "kpi", "statistic", "number_card")
        alias("stat_grid", "stats", "metrics", "kpis", "stat_row", "stats_grid", "stat_list")
        alias("progress", "progress_bar", "meter", "gauge")
        alias("timeline", "steps", "schedule", "agenda")
        alias("callout", "note", "info", inject = toneOf("info"))
        alias("callout", "tip", "hint", inject = toneOf("tip"))
        alias("callout", "alert", "warning", "caution", inject = toneOf("warning"))
        alias("callout", "error", "danger", inject = toneOf("danger"))
        alias("callout", "success", inject = toneOf("success"))
        alias("callout", "notice", "banner", "admonition", "info_box")
        alias("chart", "bar_chart", "column_chart", "histogram", inject = kindOf("bar"))
        alias("chart", "line_chart", "area_chart", "trend", inject = kindOf("line"))
        alias("chart", "pie_chart", "pie", inject = kindOf("pie"))
        alias("chart", "donut_chart", "doughnut_chart", "donut", "doughnut", inject = kindOf("donut"))
        alias("chart", "graph", "plot")
        alias("countdown", "timer", "count_down", "dday", "d_day", "deadline")
        alias("svg", "svg_image", "diagram", "drawing", "illustration", "vector")
        alias("event_card", "event", "event_detail")
        alias("job_card", "job", "job_posting", "jobs_card", "recruit_card", "recruitment_card", "posting_card")
        alias("company_card", "company", "hospital", "hospital_card", "employer_card")
        alias("volunteer_card", "volunteer", "volunteer_detail")
        alias("entity_list", "entities", "entity_carousel", "cards", "card_list", "entity_cards", "results")
        alias("choice", "select", "dropdown", "radio", "radio_group", "segmented", "options", "multiple_choice", "single_choice", "picker")
        alias("toggle", "switch", "checkbox")
        alias("slider", "range", "range_slider")
        alias("number_input", "number", "numeric_input", "stepper", "number_field")
        alias("text_input", "input", "textfield", "text_field", "text_box")
        alias("text_input", "textarea", "text_area", inject = mapOf("multiline" to BooleanNode.TRUE))
        alias("checklist", "todo", "todo_list", "checkbox_list", "check_list", "checkboxes")
        alias("quiz", "ox_quiz", "quiz_widget", "test", "exam", "flashcards", "questions")
        alias("button", "link_button", "cta", "action_button", "action")
        alias("accordion", "collapse", "collapsible", "faq", "expander", "expandable")
        alias("tabs", "tab", "tab_view", "tabview", "segments")
    }

    /** 모델이 쓴 type → (바른 type, 비어 있으면 채울 속성). 모르면 null */
    fun resolveType(raw: String): Pair<String, Map<String, JsonNode>>? {
        if (raw in NODES) return raw to emptyMap()
        val key = compact(raw)
        return COMPACT_TYPES[key]?.let { it to emptyMap() } ?: TYPE_ALIASES[key]
    }

    fun suggestTypes(raw: String): List<String> {
        val key = compact(raw)
        val candidates = COMPACT_TYPES + TYPE_ALIASES.mapValues { it.value.first }
        return suggestSimilar(candidates.keys, key, 6).mapNotNull { candidates[it] }.distinct().take(3)
    }

    val ACTIONS: Map<String, Map<String, PropSpec>> = linkedMapOf(
        "set" to props("key" to BindSpec(), "value" to JsonSpec(), "expr" to ExpressionSpec()),
        "reset" to props(),
        "send" to props("text" to interpolated(required = true, max = 500)),
        "open" to props("target" to RefSpec(), "page" to EnumSpec(PAGES, aliases = PAGE_ALIASES)),
        "open_source" to props("target" to RefSpec(required = true)),
        "add_to_calendar" to props("target" to RefSpec(setOf(EntityKind.EVENT, EntityKind.JOB), required = true)),
        "copy" to props("text" to interpolated(required = true, max = 4000)),
        "bookmark" to props("target" to RefSpec(required = true), "value" to BoolSpec()),
        "subscribe" to props("subscription" to SubscriptionSpec()),
        "unsubscribe" to props("subscriptionId" to IdSpec(required = true)),
    )

    /** 동작마다 자주 틀리는 필드 이름 → 바른 이름 */
    val ACTION_FIELD_ALIASES: Map<String, Map<String, String>> = mapOf(
        "set" to mapOf(
            "name" to "key", "bind" to "key", "stateKey" to "key", "state" to "key", "field" to "key", "variable" to "key",
            "to" to "value", "newValue" to "value", "expression" to "expr", "formula" to "expr",
        ),
        "send" to mapOf("message" to "text", "prompt" to "text", "content" to "text", "value" to "text", "query" to "text"),
        "open" to mapOf("ref" to "target", "entity" to "target", "entityRef" to "target", "screen" to "page", "route" to "page", "tab" to "page"),
        "open_source" to mapOf("ref" to "target", "entity" to "target"),
        "add_to_calendar" to mapOf("ref" to "target", "entity" to "target"),
        "copy" to mapOf("value" to "text", "content" to "text"),
        "bookmark" to mapOf("ref" to "target", "entity" to "target", "add" to "value", "on" to "value", "enabled" to "value"),
        "subscribe" to mapOf("filter" to "subscription", "params" to "subscription", "alert" to "subscription", "criteria" to "subscription"),
        "unsubscribe" to mapOf("id" to "subscriptionId", "alertId" to "subscriptionId"),
    )

    private val ACTION_ALIASES: Map<String, Pair<String, Map<String, JsonNode>>> = buildMap {
        fun alias(type: String, vararg names: String, inject: Map<String, JsonNode> = emptyMap()) =
            names.forEach { put(compact(it), type to inject) }

        alias("open", "navigate", "link", "open_page", "goto", "go", "view", "detail", "open_entity", "open_detail", "show")
        alias("send", "message", "prompt", "ask", "chat", "send_message", "reply", "follow_up", "followup", "query")
        alias("bookmark", "bookmark_add", "add_bookmark", "save", "favorite")
        alias("bookmark", "unbookmark", "bookmark_remove", "remove_bookmark", "unsave", "unfavorite", inject = mapOf("value" to BooleanNode.FALSE))
        alias("add_to_calendar", "calendar", "add_calendar", "save_to_calendar", "schedule")
        alias("copy", "clipboard", "copy_text", "copy_to_clipboard")
        alias("set", "set_state", "update", "assign", "set_value", "update_state")
        alias("reset", "reset_state", "restart", "retry", "clear", "reset_all")
        alias("open_source", "source", "original", "open_original", "open_url", "website", "open_link", "external")
        alias("subscribe", "subscribe_alert", "add_alert", "alert", "notify", "follow", "create_alert")
        alias("unsubscribe", "unsubscribe_alert", "remove_alert", "unfollow", "mute", "delete_alert")
    }

    private val COMPACT_ACTIONS: Map<String, String> = ACTIONS.keys.associateBy(::compact)

    fun resolveAction(raw: String): Pair<String, Map<String, JsonNode>>? {
        if (raw in ACTIONS) return raw to emptyMap()
        val key = compact(raw)
        return COMPACT_ACTIONS[key]?.let { it to emptyMap() } ?: ACTION_ALIASES[key]
    }

    fun suggestActions(raw: String): List<String> {
        val candidates = COMPACT_ACTIONS + ACTION_ALIASES.mapValues { it.value.first }
        return suggestSimilar(candidates.keys, compact(raw), 6).mapNotNull { candidates[it] }.distinct().take(3)
    }

    val CELL_FIELDS: Map<String, PropSpec> = props(
        "text" to text(required = true, max = 500),
        "tone" to tone(),
        "bold" to BoolSpec(),
    )

    val SUBSCRIPTION_FIELDS: Map<String, PropSpec> = props(
        "type" to text(required = true, max = 40),
        "keyword" to text(max = 100),
        "hostId" to IdSpec(),
        "companyId" to IdSpec(),
        "eventTypeCode" to text(max = 40),
        "volunteerOrganizationId" to IdSpec(),
        "region" to text(max = 40),
        "sigungu" to text(max = 40),
        "eligibility" to text(max = 40),
    )

    /** 대소문자·구분자를 무시한 비교용 키 (`keyValue`, `key-value` → `keyvalue`) */
    fun compact(raw: String): String = raw.lowercase().filter { it.isLetterOrDigit() }
}

/**
 * markdown 안전 검사: 이미지·HTML 금지, 링크는 듀잇 웹 주소만.
 * 클라이언트 약속: `{{식}}` 결과는 markdown 문법으로 해석하지 않고 글자 그대로(이스케이프해) 넣는다.
 */
internal object WidgetMarkdown {
    private val EXPRESSION = Regex("""\{\{.*?}}""")
    private val IMAGE = Regex("""!\[[^\]]*]\(|<\s*img\b""", RegexOption.IGNORE_CASE)
    private val INLINE_LINK = Regex("""]\(\s*<?([^\s)>]*)""")
    private val REFERENCE = Regex("""(?m)^ {0,3}\[[^\]]+]:\s*<?(\S*?)>?(?:\s|$)""")
    private val AUTOLINK = Regex("""<([a-zA-Z][a-zA-Z0-9+.\-]{1,31}:[^\s<>]*)>""")
    private val BARE = Regex("""(?i)(?:\b[a-z][a-z0-9+.\-]{1,31}://|\bwww\.)[^\s<>()\[\]]*""")
    private val HTML = Regex("""</?[a-zA-Z][a-zA-Z0-9\-]*(?:\s[^<>]*)?/?>""")
    private val ALLOWED = Regex("""(?i)^https://(?:www\.)?dutyit\.net(?:[/?#].*)?$""")

    fun problems(markdown: String): List<String> {
        val text = EXPRESSION.replace(markdown, " ")
        val problems = linkedSetOf<String>()
        if (IMAGE.containsMatchIn(text)) problems += "markdown 에는 이미지를 넣을 수 없어요 — 행사 사진은 image 노드를 쓰세요"
        val links = INLINE_LINK.findAll(text).map { it.groupValues[1] } +
            REFERENCE.findAll(text).map { it.groupValues[1] } +
            AUTOLINK.findAll(text).map { it.groupValues[1] } +
            BARE.findAll(text).map { it.value }
        links.filterNot(::allowed).forEach {
            problems += "markdown 링크는 https://www.dutyit.net 주소만 쓸 수 있어요 (받은 링크 '${it.take(80)}') — 앱 화면은 button 의 open 동작으로 여세요"
        }
        if (HTML.containsMatchIn(AUTOLINK.replace(text, " "))) problems += "markdown 에 HTML 태그는 쓸 수 없어요"
        return problems.toList()
    }

    private fun allowed(url: String): Boolean {
        val trimmed = url.trim().trimEnd('.', ',', '!', '?', ';', ':')
        val normalized = if (trimmed.startsWith("www.", ignoreCase = true)) "https://$trimmed" else trimmed
        return ALLOWED.matches(normalized)
    }
}
