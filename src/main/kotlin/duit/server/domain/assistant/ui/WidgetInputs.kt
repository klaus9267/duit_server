package duit.server.domain.assistant.ui

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.guard.AssistantInputSanitizer

/**
 * 사용자가 답 위젯에 넣은 값 (assistant_widget_inputs.inputs_json). 클라이언트 계약은 rules/assistant.md "위젯 입력".
 *
 * ```
 * {"state": {"volume": 1000, "tags": ["a", "b"]},
 *  "quizzes": {"root.0": {"answers": {"q1": "O", "q2": 3}, "index": 1, "finished": false}}}
 * ```
 * - state: 위젯 state 의 이름과 지금 값. 값은 글·수·참거짓·null, 또는 그것들의 목록.
 * - quizzes: 퀴즈 노드의 경로별로 고른 답(문제 id → 고른 선택지 value)과 진행. 경로는 앱이 노드를 그리는 길과 같다:
 *   `root`, 자식은 `.번호`, 탭은 `.t번호`, 접는 목록은 `.i번호` (예: `root.1.t0.2`).
 */
object WidgetInputs {
    /** 저장하는 JSON 의 최대 크기 (UTF-8) */
    const val MAX_BYTES = 32 * 1024

    private const val MAX_TEXT = 4_000
    private const val MAX_LIST = 60
    private const val MAX_LIST_TEXT = 500
    private const val MAX_QUIZZES = 10
    private const val MAX_ANSWERS = 30
    private const val MAX_QUESTION_ID = 40
    private const val MAX_QUIZ_INDEX = 100
    private val KEY = Regex("^[a-zA-Z_][a-zA-Z0-9_]{0,31}$")
    private val PATH = Regex("^root(\\.(\\d{1,3}|t\\d{1,2}|i\\d{1,2})){0,${WidgetValidator.MAX_DEPTH}}$")

    /**
     * 받은 값을 확인해 저장할 모양으로 다듬는다. 모르는 최상위 키는 뺀다 (더 새 앱이 더 보내도 받는다).
     * @throws IllegalArgumentException 모양이 틀렸거나 너무 크다
     */
    fun normalize(raw: JsonNode?, mapper: ObjectMapper): ObjectNode {
        require(raw != null && raw.isObject) { "inputs 는 객체여야 합니다" }
        val out = mapper.createObjectNode()
        raw.get("state")?.takeUnless { it.isNull }?.let { state ->
            require(state.isObject) { "inputs.state 는 객체여야 합니다" }
            require(state.size() <= WidgetValidator.MAX_STATE_KEYS) { "inputs.state 는 ${WidgetValidator.MAX_STATE_KEYS}개까지입니다" }
            val target = out.putObject("state")
            state.properties().forEach { (key, value) ->
                require(KEY.matches(key)) { "inputs.state 의 이름이 올바르지 않습니다: ${key.take(40)}" }
                target.set<JsonNode>(key, stateValue(value, mapper, "inputs.state.$key"))
            }
        }
        raw.get("quizzes")?.takeUnless { it.isNull }?.let { quizzes ->
            require(quizzes.isObject) { "inputs.quizzes 는 객체여야 합니다" }
            require(quizzes.size() <= MAX_QUIZZES) { "inputs.quizzes 는 ${MAX_QUIZZES}개까지입니다" }
            val target = out.putObject("quizzes")
            quizzes.properties().forEach { (path, progress) ->
                require(path.length <= 120 && PATH.matches(path)) { "퀴즈 경로가 올바르지 않습니다: ${path.take(40)}" }
                target.set<JsonNode>(path, quizProgress(progress, mapper, "inputs.quizzes.$path"))
            }
        }
        return out
    }

    private fun stateValue(value: JsonNode, mapper: ObjectMapper, path: String): JsonNode = when {
        value.isArray -> {
            require(value.size() <= MAX_LIST) { "$path 는 ${MAX_LIST}개까지입니다" }
            mapper.createArrayNode().apply { value.forEach { add(scalar(it, MAX_LIST_TEXT, path)) } }
        }
        else -> scalar(value, MAX_TEXT, path)
    }

    private fun scalar(value: JsonNode, maxText: Int, path: String): JsonNode {
        require(value.isNull || value.isTextual || value.isNumber || value.isBoolean) { "$path 는 글·수·참거짓·null 이어야 합니다" }
        require(!value.isTextual || value.asText().length <= maxText) { "$path 가 너무 깁니다 (${maxText}자까지)" }
        require(!value.isNumber || value.asDouble().isFinite()) { "$path 의 수가 올바르지 않습니다" }
        return value
    }

    private fun quizProgress(raw: JsonNode, mapper: ObjectMapper, path: String): ObjectNode {
        require(raw.isObject) { "$path 는 객체여야 합니다" }
        val out = mapper.createObjectNode()
        val answers = out.putObject("answers")
        raw.get("answers")?.takeUnless { it.isNull }?.let { given ->
            require(given.isObject) { "$path.answers 는 객체여야 합니다" }
            require(given.size() <= MAX_ANSWERS) { "$path.answers 는 ${MAX_ANSWERS}개까지입니다" }
            given.properties().forEach { (id, value) ->
                require(id.isNotBlank() && id.length <= MAX_QUESTION_ID) { "$path.answers 의 문제 id 가 올바르지 않습니다" }
                answers.set<JsonNode>(id, scalar(value, MAX_LIST_TEXT, "$path.answers"))
            }
        }
        val index = raw.get("index")
        require(index == null || index.isNull || (index.canConvertToInt() && index.isIntegralNumber && index.asInt() in 0..MAX_QUIZ_INDEX)) {
            "$path.index 는 0~${MAX_QUIZ_INDEX} 사이의 정수여야 합니다"
        }
        out.put("index", index?.takeIf { it.isIntegralNumber }?.asInt() ?: 0)
        val finished = raw.get("finished")
        require(finished == null || finished.isNull || finished.isBoolean) { "$path.finished 는 참거짓이어야 합니다" }
        out.put("finished", finished?.asBoolean() ?: false)
        return out
    }

    // ---------- 비서에게 알릴 글 ----------

    /**
     * 위젯에 넣은 값을 비서가 읽을 글로 (다음 질문 앞의 [위젯 입력] 한 항목). 말할 것이 없으면 null.
     *
     * 입력칸은 이름·단위·선택지 이름으로, 퀴즈는 푼 수·맞힌 수와 틀린 문제(고른 답·정답)로, 계산 결과는 화면의 stat·key_value 처럼 쓴다.
     * 위젯에 없는 이름·문제는 건너뛴다. [maxChars] 를 넘으면 뒤를 자른다.
     */
    fun describe(widget: JsonNode, inputs: JsonNode, question: String?, maxChars: Int): String? {
        val root = widget.get("root") ?: return null
        val state = inputs.get("state")?.takeIf { it.isObject }
        val quizzes = inputs.get("quizzes")?.takeIf { it.isObject }
        val nodes = Nodes(root)
        val lines = mutableListOf<String>()

        quizzes?.properties()?.forEach { (path, progress) ->
            val quiz = nodes.at(path)?.takeIf { it.path("type").asText() == "quiz" } ?: nodes.quizzes.singleOrNull()
            if (quiz != null) describeQuiz(quiz, progress, lines)
        }

        val values = state?.properties()?.associate { (key, value) -> key to WidgetExpressions.fromJson(value) }.orEmpty()
        val inputLines = nodes.inputs.mapNotNull { node ->
            val key = node.path("bind").asText()
            if (key.isEmpty() || !values.containsKey(key)) null else describeInput(node, values[key])
        }
        if (inputLines.isNotEmpty()) lines += "입력: " + inputLines.joinToString(" · ")

        if (inputLines.isNotEmpty()) {
            results(widget, nodes, values).takeIf { it.isNotEmpty() }?.let { lines += "화면의 결과: " + it.joinToString(" · ") }
        }
        if (lines.isEmpty()) return null

        val title = clean(
            widget.path("title").asText().ifBlank { root.path("title").asText() }.ifBlank { nodes.quizzes.firstOrNull()?.path("title")?.asText().orEmpty() },
            60,
        )
        val header = buildString {
            append("- ")
            append(if (title.isNotEmpty()) "「$title」 위젯" else "위젯")
            question?.let { clean(it, 40) }?.takeIf(String::isNotEmpty)?.let { append(" (질문 \"").append(it).append("\"의 답)") }
        }
        val text = (listOf(header) + lines.map { "  $it" }).joinToString("\n")
        return if (text.length <= maxChars) text else text.take(maxChars - 1).trimEnd() + "…"
    }

    private fun describeQuiz(quiz: JsonNode, progress: JsonNode, lines: MutableList<String>) {
        val questions = quiz.path("questions").filter { it.isObject }
        val answers = progress.path("answers")
        if (questions.isEmpty() || !answers.isObject || answers.isEmpty) return
        val answered = questions.filter { answers.has(it.path("id").asText()) }
        if (answered.isEmpty()) return
        val right = answered.filter { WidgetExpressions.valueEquals(answers.get(it.path("id").asText()), it.get("answer")) }
            .map { it.path("id").asText() }.toSet()
        val finished = progress.path("finished").asBoolean(false)
        val title = clean(quiz.path("title").asText(), 40)
        lines += buildString {
            append("퀴즈")
            if (title.isNotEmpty()) append(" 「").append(title).append("」")
            append(": ").append(questions.size).append("문제 중 ").append(answered.size).append("문제 풂, ")
            append(right.size).append("문제 맞힘")
            append(if (finished) " (다 풂)" else " (푸는 중)")
        }
        questions.forEachIndexed { index, question ->
            val id = question.path("id").asText()
            if (!answers.has(id) || id in right) return@forEachIndexed
            val chosen = answers.get(id)
            lines += buildString {
                append("틀림 ").append(index + 1).append("번 「").append(clean(question.path("prompt").asText(), 80)).append("」 ")
                append("고른 답: ").append(choiceLabel(question.path("choices"), chosen))
                append(", 정답: ").append(choiceLabel(question.path("choices"), question.get("answer")))
            }
        }
        val rightNumbers = questions.withIndex().filter { it.value.path("id").asText() in right }.map { it.index + 1 }
        if (rightNumbers.isNotEmpty()) lines += "맞힘 " + rightNumbers.joinToString(", ") + "번"
    }

    private fun choiceLabel(choices: JsonNode, value: JsonNode?): String {
        val label = choices.firstOrNull { WidgetExpressions.valueEquals(it.get("value"), value) }?.path("label")?.asText()
        return clean(label ?: WidgetExpressions.stringify(WidgetExpressions.fromJson(value)), 60).ifEmpty { "-" }
    }

    private fun describeInput(node: JsonNode, value: Any?): String {
        val type = node.path("type").asText()
        val label = clean(node.path("label").asText(), 40).ifEmpty { UNLABELED[type] ?: node.path("bind").asText() }
        val unit = clean(node.path("unit").asText(), 20)
        val shown = when (type) {
            "toggle" -> if (WidgetExpressions.truthy(value)) "켬" else "끔"
            "choice" -> {
                val picked = (value as? List<*>) ?: listOfNotNull(value)
                if (picked.isEmpty()) "고르지 않음"
                else picked.joinToString(", ") { pick ->
                    clean(
                        node.path("options").firstOrNull { WidgetExpressions.valueEquals(it.get("value"), pick) }?.path("label")?.asText()
                            ?: WidgetExpressions.stringify(pick),
                        40,
                    )
                }
            }
            "checklist" -> {
                val items = node.path("items").filter { it.isObject }
                val checked = ((value as? List<*>) ?: listOfNotNull(value)).map { WidgetExpressions.stringify(it) }.toSet()
                val labels = items.filter { it.path("id").asText() in checked }.map { clean(it.path("label").asText(), 30) }
                "${labels.size}/${items.size} 체크" + if (labels.isEmpty()) "" else " (" + labels.joinToString(", ") + ")"
            }
            "text_input" -> clean(WidgetExpressions.stringify(value), 300).let { if (it.isEmpty()) "비어 있음" else "\"$it\"" }
            else -> WidgetExpressions.stringify(value).ifEmpty { "비어 있음" }.let { if (unit.isEmpty() || it == "비어 있음") it else "$it $unit" }
        }
        return "$label $shown"
    }

    /** 사용자가 보는 결과 (stat·stat_grid·key_value 중 식이 든 것)를 지금 값으로 */
    private fun results(widget: JsonNode, nodes: Nodes, values: Map<String, Any?>): List<String> {
        val env = LinkedHashMap<String, Any?>()
        widget.path("state").properties().forEach { (key, value) -> env[key] = WidgetExpressions.fromJson(value) }
        env.putAll(values)
        widget.path("computed").properties().forEach { (key, source) ->
            env[key] = runCatching { WidgetExpressions.evaluate(WidgetExpressions.parse(source.asText()), env) }.getOrNull()
        }
        val out = mutableListOf<String>()
        fun add(label: JsonNode?, value: JsonNode?) {
            val template = value?.takeIf { it.isTextual }?.asText() ?: return
            if (!WidgetExpressions.hasExpressions(template) || out.size >= MAX_RESULTS) return
            val shown = clean(runCatching { WidgetExpressions.interpolate(template, env) }.getOrNull().orEmpty(), 60)
            if (shown.isEmpty()) return
            val name = clean(label?.asText().orEmpty(), 40)
            out += if (name.isEmpty()) shown else "$name $shown"
        }
        nodes.all.forEach { node ->
            when (node.path("type").asText()) {
                "stat" -> add(node.get("label"), node.get("value"))
                "stat_grid", "key_value" -> node.path("items").forEach { add(it.get("label"), it.get("value")) }
            }
        }
        return out
    }

    /** 비서에게 보일 글: 줄바꿈·형식 토큰을 빼고 [max] 자로 자른다 */
    private fun clean(text: String, max: Int): String {
        val flat = AssistantInputSanitizer.sanitize(text).replace(WHITESPACE, " ").trim()
        return if (flat.length <= max) flat else flat.take(max - 1).trimEnd() + "…"
    }

    private const val MAX_RESULTS = 8

    /** 이름 없는 입력칸을 부를 말 */
    private val UNLABELED = mapOf("checklist" to "체크리스트", "choice" to "선택", "slider" to "값")
    private val WHITESPACE = Regex("\\s+")

    /** 위젯 노드를 앱과 같은 경로로 찾는다 */
    private class Nodes(private val root: JsonNode) {
        val all: List<JsonNode> = buildList { walk(root, 0, this) }
        val inputs: List<JsonNode> = all.filter { it.path("type").asText() in INPUT_TYPES && it.path("bind").isTextual }
        val quizzes: List<JsonNode> = all.filter { it.path("type").asText() == "quiz" }

        fun at(path: String): JsonNode? {
            val segments = path.split('.')
            if (segments.firstOrNull() != "root") return null
            var node: JsonNode = root
            for (segment in segments.drop(1)) {
                node = when {
                    segment.startsWith("t") -> node.path("tabs").path(segment.drop(1).toIntOrNull() ?: return null)
                    segment.startsWith("i") -> node.path("items").path(segment.drop(1).toIntOrNull() ?: return null)
                    else -> node.path("children").path(segment.toIntOrNull() ?: return null)
                }
                if (node.isMissingNode || !node.isObject) return null
            }
            return node
        }

        private fun walk(node: JsonNode, depth: Int, out: MutableList<JsonNode>) {
            if (!node.isObject || depth > WidgetValidator.MAX_DEPTH) return
            out.add(node)
            children(node).forEach { walk(it, depth + 1, out) }
        }

        private fun children(node: JsonNode): List<JsonNode> = when (node.path("type").asText()) {
            "tabs" -> node.path("tabs").flatMap { tab -> (tab.path("children") as? ArrayNode)?.toList().orEmpty() }
            "accordion" -> node.path("items").flatMap { item -> (item.path("children") as? ArrayNode)?.toList().orEmpty() }
            else -> (node.path("children") as? ArrayNode)?.toList().orEmpty()
        }

        companion object {
            val INPUT_TYPES = setOf("choice", "toggle", "slider", "number_input", "text_input", "checklist")
        }
    }
}
