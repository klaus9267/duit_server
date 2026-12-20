package duit.server.domain.assistant.ui

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import org.springframework.stereotype.Component
import java.security.SecureRandom
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * 모델이 만든 위젯 JSON 을 검사해 클라이언트가 그대로 그릴 정규형으로 바꾼다.
 *
 * 받는 모양: `{"title"?, "state"?, "computed"?, "root": 노드}`. `{"children": [...]}`(세로 묶음)나 노드 하나만 줘도 된다.
 *
 * 정규형: `{"v":1, "id":"w_…", "title"?, "state":{}, "computed":{}, "root":{…}, "entities":{"job:1":{…}}}`
 * - 노드에는 [WidgetCatalog] 의 속성만 남긴다. 모르는 속성·자주 틀리는 이름은 빼거나 고치고 경고로 알린다
 * - 식은 표준 표기로 바꾼다. `visible`·`disabled`·`computed`·식으로 준 `progress.value` 는 `{{ }}` 없이, 글자 속 식은 `{{ }}` 째로
 * - 항목 노드는 `"ref": "job:1"` 만 남기고, 화면용 값은 서버가 한 번에 조회해 최상위 `entities` 에 담는다
 * - 버튼·목록 항목의 `action` 은 언제나 배열이다. 서버 동작(북마크·알림 구독)은
 *   `{"type":"server","actionId","kind","target"?,"destructive"}` 로 바뀌고, 위젯 전체가 문제없을 때만 [WidgetActionMinter] 로 만든다
 * - 입력(bind)·set 이 가리키는 state 가 없으면 알맞은 처음 값으로 만들고 경고한다
 *
 * 오류는 `root.children[2].options[0].value` 같은 경로와 고칠 방법을 담아 최대 30개 돌려준다.
 */
@Component
class WidgetValidator(private val objectMapper: ObjectMapper) {

    fun validate(spec: JsonNode, hydrator: WidgetEntityHydrator, minter: WidgetActionMinter): WidgetValidationResult =
        Validation().run(spec, hydrator, minter)

    private class Envelope(val title: JsonNode?, val state: JsonNode?, val computed: JsonNode?, val root: JsonNode)

    private class ExpressionUse(val path: String, val expr: WidgetExpr, val extraNames: Set<String>)

    private class PendingServerAction(val path: String, val spec: ServerActionSpec, val node: ObjectNode)

    private class ImagePlacement(val parent: ArrayNode?, val node: ObjectNode, val ref: EntityRef, val path: String)

    private sealed interface FallbackPiece {
        data class Template(val text: String, val prefix: String = "") : FallbackPiece
        data class Plain(val text: String) : FallbackPiece
        data class Entity(val ref: EntityRef) : FallbackPiece
    }

    /** 위젯 하나를 검사하는 동안의 상태 */
    private inner class Validation {
        private val factory: JsonNodeFactory = objectMapper.nodeFactory
        private val errors = mutableListOf<WidgetIssue>()
        private val warnings = mutableListOf<WidgetIssue>()
        private val state = LinkedHashMap<String, JsonNode>()
        private val computed = LinkedHashMap<String, WidgetExpr>()
        private val expressions = mutableListOf<ExpressionUse>()
        private val refs = LinkedHashMap<EntityRef, MutableList<String>>()
        private val serverActions = mutableListOf<PendingServerAction>()
        private val images = mutableListOf<ImagePlacement>()
        private val fallback = mutableListOf<FallbackPiece>()
        private var nodeCount = 0
        private var root: ObjectNode? = null

        fun run(raw: JsonNode, hydrator: WidgetEntityHydrator, minter: WidgetActionMinter): WidgetValidationResult {
            val spec = unwrap(raw) ?: return invalid()
            val bytes = objectMapper.writeValueAsBytes(spec).size
            if (bytes > MAX_INPUT_BYTES) {
                reject(WIDGET, "위젯 JSON 이 너무 커요 (${bytes / 1024}KB, 최대 ${MAX_INPUT_BYTES / 1024}KB) — 내용을 줄이거나 위젯을 나누세요")
                return invalid()
            }
            val envelope = envelope(spec) ?: return invalid()
            val title = title(envelope.title)
            readState(envelope.state)
            readComputed(envelope.computed)
            root = node(envelope.root, ROOT, 1, null)
            checkStateLimits()
            checkCycles()
            checkNames()
            val entities = hydrate(hydrator)
            dropImagesWithoutPicture(entities)
            val tree = root
            if (errors.isNotEmpty() || tree == null) return invalid()
            mint(minter)
            if (errors.isNotEmpty()) return invalid()
            return WidgetValidationResult.Valid(
                widget = output(title, tree, entities),
                fallbackText = fallbackText(title, entities),
                entityRefs = refs.keys.toSet(),
                warnings = warnings.toList(),
            )
        }

        private fun invalid() = WidgetValidationResult.Invalid(errors.toList(), warnings.toList())

        private fun reject(path: String, message: String) {
            if (errors.size < MAX_ERRORS) errors += WidgetIssue(path, message)
        }

        private fun warn(path: String, message: String) {
            if (warnings.size < MAX_WARNINGS) warnings += WidgetIssue(path, message)
        }

        // --- 겉모양 ---

        private fun unwrap(raw: JsonNode): ObjectNode? {
            val node = if (raw.isTextual) {
                try {
                    objectMapper.readTree(raw.asText()).also { warn(WIDGET, "위젯을 JSON 글자로 줬어요 — 객체로 바로 넘기세요") }
                } catch (e: JsonProcessingException) {
                    reject(WIDGET, "위젯 JSON 을 읽을 수 없어요: ${e.originalMessage}")
                    return null
                }
            } else {
                raw
            }
            if (node == null || !node.isObject) {
                reject(WIDGET, "위젯은 JSON 객체여야 해요 (예: {\"root\": {\"type\": \"column\", \"children\": […]}})")
                return null
            }
            return node as ObjectNode
        }

        private fun envelope(spec: ObjectNode): Envelope? {
            val rootNode = spec.get("root")
            return when {
                rootNode != null && !rootNode.isNull -> {
                    unknownEnvelopeKeys(spec, ENVELOPE_KEYS)
                    Envelope(spec.get("title"), spec.get("state"), spec.get("computed"), rootNode)
                }
                spec.get("type")?.isTextual == true -> {
                    val bare = spec.deepCopy()
                    val state = bare.remove("state")
                    val computed = bare.remove("computed")
                    Envelope(null, state, computed, bare)
                }
                spec.get("children")?.isArray == true -> {
                    unknownEnvelopeKeys(spec, ENVELOPE_KEYS + "children")
                    val column = factory.objectNode().put("type", "column")
                    column.set<JsonNode>("children", spec.get("children"))
                    Envelope(spec.get("title"), spec.get("state"), spec.get("computed"), column)
                }
                else -> {
                    reject(WIDGET, "root 가 없어요 — {\"root\": {\"type\": \"column\", \"children\": […]}} 처럼 쓰세요")
                    null
                }
            }
        }

        private fun unknownEnvelopeKeys(spec: ObjectNode, allowed: Set<String>) {
            val unknown = spec.fieldNames().asSequence().filter { it !in allowed && it !in GENERATED_KEYS }.toList()
            if (unknown.isNotEmpty()) warn(WIDGET, "모르는 최상위 키 ${quoted(unknown)} 은 뺐어요 — title, state, computed, root 만 써요")
        }

        private fun title(node: JsonNode?): String? {
            if (node == null || node.isNull) return null
            val text = scalarText(node)?.trim() ?: run {
                reject("title", "title 은 글자여야 해요")
                return null
            }
            if (text.length <= MAX_TITLE) return text.ifEmpty { null }
            warn("title", "title 을 ${MAX_TITLE}자로 줄였어요")
            return text.take(MAX_TITLE)
        }

        private fun readState(node: JsonNode?) {
            if (node == null || node.isNull) return
            if (!node.isObject) {
                reject("state", "state 는 {\"이름\": 처음 값} 객체여야 해요")
                return
            }
            node.properties().forEach { (key, value) ->
                if (validName(key, "state.$key")) state[key] = value.deepCopy<JsonNode>()
            }
        }

        private fun readComputed(node: JsonNode?) {
            if (node == null || node.isNull) return
            if (!node.isObject) {
                reject("computed", "computed 는 {\"이름\": \"식\"} 객체여야 해요")
                return
            }
            if (node.size() > MAX_COMPUTED) reject("computed", "computed 는 ${MAX_COMPUTED}개까지예요 (지금 ${node.size()}개)")
            node.properties().forEach { (key, value) ->
                val path = "computed.$key"
                when {
                    !validName(key, path) -> Unit
                    key in state -> reject(path, "'$key' 가 state 에도 있어요 — 이름을 바꾸세요")
                    else -> parseExpression(value, path)?.let { computed[key] = it }
                }
            }
        }

        private fun validName(key: String, path: String): Boolean = when {
            key in WidgetExpressions.RESERVED_NAMES -> {
                reject(path, "'$key' 는 이름으로 쓸 수 없어요")
                false
            }
            !KEY.matches(key) -> {
                reject(path, "이름 '$key' 는 영문자·숫자·_ 로 32자까지 쓰고 숫자로 시작하지 않아요")
                false
            }
            else -> true
        }

        private fun ensureState(key: String, default: JsonNode, path: String) {
            when {
                key in state -> Unit
                key in computed -> reject(path, "'$key' 는 computed 이름이라 값을 넣을 수 없어요 — 다른 이름을 쓰세요")
                else -> {
                    state[key] = default
                    warn(path, "state 에 '$key' 가 없어 처음 값 ${short(default)} 로 만들었어요 — state 에 직접 선언하세요")
                }
            }
        }

        private fun stateNode(): ObjectNode = factory.objectNode().apply { state.forEach { (key, value) -> set<JsonNode>(key, value) } }

        private fun checkStateLimits() {
            if (state.size > MAX_STATE_KEYS) reject("state", "state 는 ${MAX_STATE_KEYS}개까지예요 (지금 ${state.size}개)")
            val bytes = objectMapper.writeValueAsBytes(stateNode()).size
            if (bytes > MAX_STATE_BYTES) {
                reject("state", "state 가 너무 커요 (${bytes}바이트, 최대 ${MAX_STATE_BYTES}바이트) — 긴 데이터는 노드에 바로 쓰세요")
            }
        }

        // --- 식 ---

        private fun parseExpression(value: JsonNode, path: String, extraNames: Set<String> = emptySet()): WidgetExpr? {
            val raw = scalarText(value) ?: run {
                reject(path, "식은 글자로 써요 (예: \"score >= 3\")")
                return null
            }
            val source = if (raw.contains("{{")) raw.replace("{{", "(").replace("}}", ")") else raw
            val parsed = try {
                WidgetExpressions.parse(source.trim())
            } catch (e: ExpressionException) {
                reject(path, "식 오류: ${e.message}")
                return null
            }
            return withoutScopes(parsed, path).also { expressions += ExpressionUse(path, it, extraNames) }
        }

        private fun withoutScopes(expr: WidgetExpr, path: String): WidgetExpr {
            val (rewritten, changed) = WidgetExpressions.stripScopePrefix(expr)
            if (changed) warn(path, "'state.이름'·'computed.이름' 은 이름만 쓰세요 — 고쳐 뒀어요")
            return rewritten
        }

        private fun checkNames() {
            val known = LinkedHashSet<String>().apply {
                addAll(state.keys)
                addAll(computed.keys)
            }
            expressions.forEach { use ->
                WidgetExpressions.identifiers(use.expr)
                    .filter { it !in known && it !in use.extraNames }
                    .forEach { reject(use.path, unknownName(it, known + use.extraNames)) }
            }
        }

        private fun unknownName(name: String, known: Collection<String>): String {
            val hint = if (name in WidgetExpressions.FUNCTIONS) {
                " — 함수는 $name(...) 처럼 괄호를 붙여요"
            } else {
                suggestSimilar(known, name, 1).firstOrNull()?.let { " — 혹시 '$it'?" }.orEmpty()
            }
            val names = if (known.isEmpty()) "아직 선언한 이름이 없어요" else "있는 이름: ${known.take(20).joinToString()}"
            return "모르는 이름 '$name'$hint — state 나 computed 에 먼저 선언하세요 ($names)"
        }

        private fun checkCycles() {
            val done = HashSet<String>()
            val stack = ArrayList<String>()
            fun visit(key: String) {
                if (key in done) return
                val at = stack.indexOf(key)
                if (at >= 0) {
                    val cycle = stack.subList(at, stack.size) + key
                    reject("computed.$key", "computed 가 서로를 계산에 써서 끝나지 않아요: ${cycle.joinToString(" → ")}")
                    return
                }
                stack += key
                WidgetExpressions.identifiers(computed.getValue(key)).filter { it in computed }.forEach(::visit)
                stack.removeAt(stack.size - 1)
                done += key
            }
            computed.keys.toList().forEach(::visit)
        }

        // --- 노드 ---

        private fun node(raw: JsonNode?, path: String, depth: Int, parent: ArrayNode?): ObjectNode? {
            val input: ObjectNode = when {
                raw == null || raw.isNull || raw.isMissingNode -> {
                    reject(path, "노드가 비어 있어요")
                    return null
                }
                raw.isObject -> (raw as ObjectNode).deepCopy()
                raw.isTextual -> {
                    warn(path, "글자만 줘서 text 노드로 바꿨어요 — {\"type\": \"text\", \"value\": \"…\"} 로 쓰세요")
                    factory.objectNode().put("type", "text").put("value", raw.asText())
                }
                else -> {
                    reject(path, "노드는 {\"type\": …} 객체여야 해요 (받은 값 ${short(raw)})")
                    return null
                }
            }
            if (++nodeCount > MAX_NODES) {
                if (nodeCount == MAX_NODES + 1) reject(path, "노드가 너무 많아요 (최대 ${MAX_NODES}개) — 내용을 줄이거나 위젯을 나누세요")
                return null
            }
            if (depth > MAX_DEPTH) {
                reject(path, "너무 깊게 중첩됐어요 (최대 ${MAX_DEPTH}단계) — 구조를 평평하게 하세요")
                return null
            }
            val rawType = input.get("type")?.takeIf { it.isTextual }?.asText()?.trim()
            if (rawType.isNullOrEmpty()) {
                reject("$path.type", "type 이 필요해요 (예: \"text\", \"column\", \"button\")")
                return null
            }
            val (type, injected) = WidgetCatalog.resolveType(rawType) ?: run {
                reject("$path.type", unknownType(rawType))
                return null
            }
            if (type != rawType) warn("$path.type", "type '$rawType' 대신 '$type' 을 써요 — 고쳐 뒀어요")
            injected.forEach { (key, value) -> if (!input.has(key)) input.set<JsonNode>(key, value) }
            val spec = WidgetCatalog.NODES.getValue(type)
            renameAliases(input, spec.aliases, path)
            val out = factory.objectNode().put("type", type)
            input.get("visible")?.takeUnless { it.isNull }?.let { visible ->
                parseExpression(visible, "$path.visible")?.let { out.put("visible", WidgetExpressions.format(it)) }
            }
            val mark = fallback.size
            fill(input, spec.props, path, depth, type, out, NODE_KEYS)
            afterNode(type, out, path, parent)
            describe(type, out, mark)
            return out
        }

        private fun unknownType(raw: String): String {
            val hint = WidgetCatalog.suggestTypes(raw).takeIf { it.isNotEmpty() }
                ?.joinToString(" 또는 ", " — 혹시 ", "?") { "'$it'" }
                .orEmpty()
            return "모르는 type '$raw'$hint (쓸 수 있는 type: ${WidgetCatalog.NODES.keys.joinToString()})"
        }

        private fun renameAliases(input: ObjectNode, aliases: Map<String, String>, path: String) {
            val renamed = mutableListOf<String>()
            aliases.forEach { (alias, canonical) ->
                val value = input.get(alias)
                if (value != null && !input.has(canonical)) {
                    input.remove(alias)
                    input.set<JsonNode>(canonical, value)
                    renamed += "'$alias' → '$canonical'"
                }
            }
            if (renamed.isNotEmpty()) warn(path, "속성 이름을 고쳐 뒀어요: ${renamed.joinToString()}")
        }

        private fun fill(
            input: ObjectNode,
            specs: Map<String, PropSpec>,
            path: String,
            depth: Int,
            owner: String,
            out: ObjectNode,
            ignored: Set<String> = emptySet(),
        ) {
            val unknown = input.fieldNames().asSequence().filter { it !in specs && it !in ignored }.toList()
            if (unknown.isNotEmpty()) {
                val allowed = if (specs.isEmpty()) "받는 속성이 없어요" else "쓸 수 있는 속성: ${specs.keys.joinToString()}"
                warn(path, "모르는 속성 ${quoted(unknown)} 은 뺐어요 ($owner — $allowed)")
            }
            specs.forEach { (name, spec) ->
                val value = input.get(name)
                val propPath = "$path.$name"
                if (value == null || value.isNull || value.isMissingNode) {
                    if (spec.required) reject(propPath, "$owner 에 '$name' 값이 필요해요")
                } else {
                    prop(value, spec, propPath, depth, owner, out)?.let { out.set<JsonNode>(name, it) }
                }
            }
        }

        private fun prop(value: JsonNode, spec: PropSpec, path: String, depth: Int, owner: String, siblings: ObjectNode): JsonNode? =
            when (spec) {
                is TextSpec -> text(value, spec, path)
                is EnumSpec -> enumValue(value, spec, path)
                is IntSpec -> integer(value, spec, path)
                is NumberSpec -> number(value, spec, path)
                is BoolSpec -> bool(value, path)
                is ExpressionSpec -> parseExpression(value, path)?.let { factory.textNode(WidgetExpressions.format(it)) }
                is ChildrenSpec -> children(value, spec, path, depth)
                is ItemsSpec -> items(value, spec, path, depth, owner)
                is RefSpec -> ref(value, spec, path, owner)?.let { factory.textNode(it.key) }
                is BindSpec -> bindKey(value, path)?.let { factory.textNode(it) }
                is ActionsSpec -> actions(value, path, actionLabel(siblings))
                is ScalarSpec -> scalar(value, path)
                is JsonSpec -> value.deepCopy<JsonNode>()
                is DateSpec -> date(value, path)?.let { factory.textNode(it) }
                is LabelsSpec -> labels(value, spec, path)
                is NumbersSpec -> numbers(value, path)
                is SvgSpec -> svg(value, path)
                is ProgressSpec -> progress(value, path)
                is RowsSpec -> rows(value, path, siblings)
                is SubscriptionSpec -> subscription(value, path)
                is IdSpec -> positiveId(value, path)?.let { factory.numberNode(it) }
            }

        private fun afterNode(type: String, out: ObjectNode, path: String, parent: ArrayNode?) {
            when (type) {
                "markdown" -> out.textOf("value")?.let { value -> WidgetMarkdown.problems(value).forEach { reject("$path.value", it) } }
                "image" -> out.refOf("ref")?.let { images += ImagePlacement(parent, out, it, path) }
                "table" -> checkTable(out, path)
                "chart" -> checkChart(out, path)
                "choice" -> checkChoice(out, path)
                "toggle" -> bindDefault(out, path, factory.booleanNode(false))
                "slider" -> checkSlider(out, path)
                "number_input" -> checkNumberInput(out, path)
                "text_input" -> bindDefault(out, path, factory.textNode(""))
                "checklist" -> {
                    out.get("items")?.let { duplicates(it, "id", "$path.items", "항목 id") }
                    bindDefault(out, path, factory.arrayNode())
                }
                "quiz" -> checkQuiz(out, path)
                "accordion" -> checkAccordion(out, path)
            }
        }

        /** 위젯을 그리지 못하는 곳에 보일 글 조각을 문서 순서대로 모은다. 자식보다 먼저 올 제목은 [mark] 자리에 넣는다 */
        private fun describe(type: String, out: ObjectNode, mark: Int) {
            fun plainPiece(text: String?) = text?.let { fallback += FallbackPiece.Plain(it) }
            fun templatePiece(text: String?, prefix: String = "") = text?.let { fallback += FallbackPiece.Template(it, prefix) }
            fun labeledPiece(item: JsonNode) = templatePiece(item.textOf("value"), item.textOf("label")?.let { "$it: " }.orEmpty())
            when (type) {
                "card", "section" -> out.textOf("title")?.let { fallback.add(mark, FallbackPiece.Plain(it)) }
                "text", "markdown" -> templatePiece(out.textOf("value"))
                "callout" -> {
                    plainPiece(out.textOf("title"))
                    templatePiece(out.textOf("text"))
                }
                "stat" -> labeledPiece(out)
                "stat_grid", "key_value" -> out.get("items")?.forEach(::labeledPiece)
                "list" -> out.get("items")?.forEach { templatePiece(it.textOf("title"), "• ") }
                "timeline" -> out.get("items")?.forEach { templatePiece(it.textOf("title"), it.textOf("date")?.let { date -> "$date " }.orEmpty()) }
                "table", "chart" -> plainPiece(out.textOf("caption"))
                "svg" -> plainPiece(out.textOf("alt"))
                "quiz" -> {
                    plainPiece(out.textOf("title"))
                    out.get("questions")?.forEachIndexed { index, question -> plainPiece(question.textOf("prompt")?.let { "Q${index + 1}. $it" }) }
                }
                "event_card", "job_card", "company_card", "volunteer_card" -> out.refOf("ref")?.let { fallback += FallbackPiece.Entity(it) }
                "entity_list" -> {
                    plainPiece(out.textOf("title"))
                    out.get("items")?.forEach { item -> item.refOf("ref")?.let { fallback += FallbackPiece.Entity(it) } }
                }
            }
        }

        private fun bindDefault(out: ObjectNode, path: String, default: JsonNode) {
            out.textOf("bind")?.let { ensureState(it, default, "$path.bind") }
        }

        private fun checkTable(out: ObjectNode, path: String) {
            val seen = HashSet<String>()
            out.get("columns")?.forEachIndexed { index, column ->
                val key = column.textOf("key") ?: return@forEachIndexed
                when {
                    key == TARGET_KEY -> reject("$path.columns[$index].key", "'$TARGET_KEY' 는 행의 항목 참조 자리라 열 key 로 못 써요")
                    !seen.add(key) -> reject("$path.columns[$index].key", "열 key '$key' 가 겹쳐요")
                }
            }
            val rows = out.get("rows")
            out.get("highlightRow")?.asInt()?.let { row ->
                if (rows != null && row >= rows.size()) reject("$path.highlightRow", "highlightRow 는 0~${rows.size() - 1} 사이여야 해요 (받은 값 $row)")
            }
        }

        private fun checkChart(out: ObjectNode, path: String) {
            val labels = out.get("labels") ?: return
            val series = out.get("series") ?: return
            series.forEachIndexed { index, item ->
                val values = item.get("values") ?: return@forEachIndexed
                if (values.size() != labels.size()) {
                    reject("$path.series[$index].values", "값이 ${values.size()}개인데 labels 는 ${labels.size()}개예요 — 개수를 맞추세요 (빈 칸은 null)")
                }
            }
            val kind = out.textOf("kind")
            if (kind == "pie" || kind == "donut") {
                if (series.size() != 1) reject("$path.series", "$kind 차트는 series 가 1개여야 해요 (지금 ${series.size()}개)")
                series.forEachIndexed { index, item ->
                    item.get("values")?.forEachIndexed { at, value ->
                        if (value.isNumber && value.asDouble() < 0) reject("$path.series[$index].values[$at]", "$kind 차트 값은 음수일 수 없어요")
                    }
                }
            }
        }

        private fun checkChoice(out: ObjectNode, path: String) {
            out.get("options")?.let { duplicates(it, "value", "$path.options", "선택지 value") }
            val multiple = out.get("multiple")?.asBoolean() == true
            bindDefault(out, path, if (multiple) factory.arrayNode() else factory.nullNode())
        }

        private fun checkSlider(out: ObjectNode, path: String) {
            val min = out.get("min")?.asDouble()
            val max = out.get("max")?.asDouble()
            if (min != null && max != null && min >= max) reject("$path.max", "max(${fmt(max)}) 는 min(${fmt(min)}) 보다 커야 해요")
            checkStep(out, path)
            bindDefault(out, path, numberNode(min ?: 0.0))
        }

        private fun checkNumberInput(out: ObjectNode, path: String) {
            val min = out.get("min")?.asDouble()
            val max = out.get("max")?.asDouble()
            if (min != null && max != null && min > max) reject("$path.max", "max(${fmt(max)}) 는 min(${fmt(min)}) 보다 작을 수 없어요")
            checkStep(out, path)
            bindDefault(out, path, numberNode(min ?: 0.0))
        }

        private fun checkStep(out: ObjectNode, path: String) {
            out.get("step")?.asDouble()?.let { if (it <= 0) reject("$path.step", "step 은 0보다 커야 해요") }
        }

        private fun checkQuiz(out: ObjectNode, path: String) {
            val questions = out.get("questions") ?: return
            duplicates(questions, "id", "$path.questions", "문제 id")
            questions.forEachIndexed { index, question ->
                val questionPath = "$path.questions[$index]"
                val choices = question.get("choices") ?: return@forEachIndexed
                duplicates(choices, "value", "$questionPath.choices", "보기 value")
                val answer = question.get("answer") ?: return@forEachIndexed
                val values = choices.mapNotNull { it.get("value") }
                if (values.any { sameValue(it, answer) }) return@forEachIndexed
                val answerText = scalarText(answer)
                val matched = choices.firstOrNull { choice ->
                    answerText != null && (answerText == scalarText(choice.get("value")) || answerText == choice.textOf("label"))
                }
                if (matched != null) {
                    (question as ObjectNode).set<JsonNode>("answer", matched.get("value").deepCopy<JsonNode>())
                    warn("$questionPath.answer", "answer 를 보기 value ${short(matched.get("value"))} 로 맞췄어요 — 보기의 value 를 그대로 쓰세요")
                } else {
                    reject("$questionPath.answer", "answer 는 choices 의 value 중 하나여야 해요 (${values.joinToString { short(it) }})")
                }
            }
        }

        private fun checkAccordion(out: ObjectNode, path: String) {
            val expanded = out.get("expanded")?.asInt() ?: return
            val size = out.get("items")?.size() ?: return
            if (expanded >= size) reject("$path.expanded", "expanded 는 0~${size - 1} 사이 칸 번호예요 (받은 값 $expanded)")
        }

        private fun duplicates(array: JsonNode, field: String, path: String, what: String) {
            val seen = mutableListOf<JsonNode>()
            array.forEachIndexed { index, item ->
                val value = item.get(field) ?: return@forEachIndexed
                if (seen.any { sameValue(it, value) }) {
                    reject("$path[$index].$field", "$what ${short(value)} 가 겹쳐요 — 서로 다르게 쓰세요")
                } else {
                    seen.add(value)
                }
            }
        }

        private fun sameValue(a: JsonNode, b: JsonNode): Boolean =
            WidgetExpressions.valueEquals(WidgetExpressions.fromJson(a), WidgetExpressions.fromJson(b))

        // --- 속성 값 ---

        private fun text(value: JsonNode, spec: TextSpec, path: String): JsonNode? {
            val raw = scalarText(value) ?: run {
                reject(path, "글자여야 해요 (받은 값 ${short(value)})")
                return null
            }
            if (raw.isBlank()) {
                if (spec.required) reject(path, "비어 있으면 안 돼요")
                return null
            }
            if (raw.length > spec.max) {
                reject(path, "너무 길어요 (${raw.length}자, 최대 ${spec.max}자)")
                return null
            }
            if (!WidgetExpressions.hasExpressions(raw)) return factory.textNode(raw)
            if (!spec.interpolated) {
                warn(path, "이 속성은 {{ }} 를 계산하지 않아 글자 그대로 보여요")
                return factory.textNode(raw)
            }
            val parts = try {
                WidgetExpressions.parseTemplate(raw)
            } catch (e: ExpressionException) {
                reject(path, "식 오류: ${e.message}")
                return null
            }
            val normalized = parts.map { part ->
                when (part) {
                    is TemplatePart.Text -> part
                    is TemplatePart.Expression -> {
                        val expr = withoutScopes(part.expr, path)
                        expressions += ExpressionUse(path, expr, spec.extraNames)
                        TemplatePart.Expression(part.source, expr)
                    }
                }
            }
            return factory.textNode(WidgetExpressions.formatTemplate(normalized))
        }

        private fun enumValue(value: JsonNode, spec: EnumSpec, path: String): JsonNode? {
            val raw = scalarText(value)?.trim()
            if (raw.isNullOrEmpty()) {
                reject(path, "다음 중 하나여야 해요: ${spec.values.joinToString()}")
                return null
            }
            if (raw in spec.values) return factory.textNode(raw)
            val key = WidgetCatalog.compact(raw)
            val match = spec.values.firstOrNull { WidgetCatalog.compact(it) == key } ?: spec.aliases[key]?.takeIf { it in spec.values }
            if (match != null) {
                warn(path, "'$raw' 대신 '$match' 로 바꿨어요")
                return factory.textNode(match)
            }
            val hint = suggestSimilar(spec.values, raw, 1).firstOrNull()?.let { " — 혹시 '$it'?" }.orEmpty()
            reject(path, "'$raw' 는 쓸 수 없는 값이에요$hint (쓸 수 있는 값: ${spec.values.joinToString()})")
            return null
        }

        private fun numeric(value: JsonNode, path: String): Double? {
            val number = when {
                value.isNumber -> value.asDouble()
                value.isTextual -> value.asText().trim().replace(",", "").toDoubleOrNull()
                    ?.also { warn(path, "숫자를 글자로 줘서 바꿨어요 — 따옴표 없이 쓰세요") }
                else -> null
            }
            if (number == null || !number.isFinite()) {
                reject(path, "숫자여야 해요 (받은 값 ${short(value)})")
                return null
            }
            return number
        }

        private fun integer(value: JsonNode, spec: IntSpec, path: String): JsonNode? {
            val number = numeric(value, path) ?: return null
            if (number != Math.rint(number) || number < spec.range.first || number > spec.range.last) {
                reject(path, "${spec.range.first}~${spec.range.last} 사이 정수여야 해요 (받은 값 ${fmt(number)})")
                return null
            }
            return factory.numberNode(number.toInt())
        }

        private fun number(value: JsonNode, spec: NumberSpec, path: String): JsonNode? {
            val number = numeric(value, path) ?: return null
            val range = spec.range
            if (range != null && number !in range) {
                reject(path, "${fmt(range.start)}~${fmt(range.endInclusive)} 사이여야 해요 (받은 값 ${fmt(number)})")
                return null
            }
            return numberNode(number)
        }

        private fun positiveId(value: JsonNode, path: String): Long? {
            val number = numeric(value, path) ?: return null
            if (number != Math.rint(number) || number < 1 || number > MAX_ID) {
                reject(path, "1 이상의 정수 id 여야 해요 (받은 값 ${fmt(number)})")
                return null
            }
            return number.toLong()
        }

        private fun numberNode(value: Double): JsonNode = when {
            value == Math.rint(value) && abs(value) <= Int.MAX_VALUE -> factory.numberNode(value.toInt())
            value == Math.rint(value) && abs(value) < 1e15 -> factory.numberNode(value.toLong())
            else -> factory.numberNode(value)
        }

        private fun bool(value: JsonNode, path: String): JsonNode? {
            if (value.isBoolean) return value
            val text = value.takeIf { it.isTextual }?.asText()?.trim()?.lowercase()
            if (text == "true" || text == "false") {
                warn(path, "true/false 를 글자로 줘서 바꿨어요 — 따옴표 없이 쓰세요")
                return factory.booleanNode(text == "true")
            }
            reject(path, "true 나 false 여야 해요 (받은 값 ${short(value)})")
            return null
        }

        private fun scalar(value: JsonNode, path: String): JsonNode? = when {
            value.isTextual && value.asText().length <= MAX_SCALAR -> value
            value.isTextual -> {
                reject(path, "${MAX_SCALAR}자까지예요")
                null
            }
            value.isNumber -> numberNode(value.asDouble())
            value.isBoolean -> value
            else -> {
                reject(path, "글자·숫자·true/false 중 하나여야 해요 (받은 값 ${short(value)})")
                null
            }
        }

        private fun date(value: JsonNode, path: String): String? {
            val normalized = value.takeIf { it.isTextual }?.asText()?.trim()?.let(::normalizeDate)
            if (normalized == null) reject(path, "날짜는 \"2026-03-01\" 이나 \"2026-03-01T14:00\" 처럼 써요 (받은 값 ${short(value)})")
            return normalized
        }

        private fun labels(value: JsonNode, spec: LabelsSpec, path: String): JsonNode? {
            if (!value.isArray) {
                reject(path, "글자 배열이어야 해요 (예: [\"1월\", \"2월\"])")
                return null
            }
            checkCount(value.size(), spec.count, path)
            val array = factory.arrayNode()
            value.forEachIndexed { index, item ->
                val label = scalarText(item)
                when {
                    label == null -> reject("$path[$index]", "글자여야 해요 (받은 값 ${short(item)})")
                    label.length > MAX_LABEL -> reject("$path[$index]", "${MAX_LABEL}자까지예요")
                    else -> array.add(label)
                }
            }
            return array
        }

        private fun numbers(value: JsonNode, path: String): JsonNode? {
            if (!value.isArray) {
                reject(path, "숫자 배열이어야 해요 (빈 칸은 null)")
                return null
            }
            val array = factory.arrayNode()
            var coerced = false
            value.forEachIndexed { index, item ->
                val parsed = item.takeIf { it.isTextual }?.asText()?.trim()?.replace(",", "")?.toDoubleOrNull()
                when {
                    item.isNull -> array.addNull()
                    item.isNumber && item.asDouble().isFinite() -> array.add(numberNode(item.asDouble()))
                    parsed != null && parsed.isFinite() -> {
                        coerced = true
                        array.add(numberNode(parsed))
                    }
                    else -> reject("$path[$index]", "숫자나 null 이어야 해요 (받은 값 ${short(item)})")
                }
            }
            if (coerced) warn(path, "글자로 준 숫자를 바꿨어요 — 따옴표 없이 쓰세요")
            return array
        }

        private fun progress(value: JsonNode, path: String): JsonNode? {
            val literal = when {
                value.isNumber -> value.asDouble()
                value.isTextual -> value.asText().trim().toDoubleOrNull()
                else -> null
            } ?: return parseExpression(value, path)?.let { factory.textNode(WidgetExpressions.format(it)) }
            if (value.isTextual) warn(path, "숫자를 글자로 줘서 바꿨어요 — 따옴표 없이 쓰세요")
            val ratio = if (literal > 1 && literal <= 100) {
                warn(path, "progress 값은 0~1 비율이라 ${fmt(literal)} 을 ${fmt(literal / 100)} 로 바꿨어요")
                literal / 100
            } else {
                literal
            }
            if (!ratio.isFinite() || ratio < 0 || ratio > 1) {
                reject(path, "progress 값은 0~1 사이 비율이에요 (받은 값 ${fmt(literal)})")
                return null
            }
            return numberNode(ratio)
        }

        private fun svg(value: JsonNode, path: String): JsonNode? {
            if (!value.isTextual) {
                reject(path, "SVG 는 글자로 써요")
                return null
            }
            val result = SvgSanitizer.sanitize(value.asText())
            result.errors.forEach { reject(path, it) }
            result.warnings.forEach { warn(path, it) }
            result.expressions.forEach { expressions += ExpressionUse(path, it, emptySet()) }
            return result.svg?.let { factory.textNode(it) }
        }

        private fun rows(value: JsonNode, path: String, siblings: ObjectNode): JsonNode? {
            val columns = siblings.get("columns")?.mapNotNull { it.textOf("key") } ?: return null
            if (!value.isArray) {
                reject(path, "rows 는 행 객체 배열이에요 (예: [{\"name\": \"A병원\", \"pay\": 3200}])")
                return null
            }
            checkCount(value.size(), 1..MAX_ROWS, path)
            val array = factory.arrayNode()
            var positional = false
            value.forEachIndexed { index, raw ->
                val rowPath = "$path[$index]"
                val row = factory.objectNode()
                when {
                    raw.isObject -> {
                        val unknown = raw.fieldNames().asSequence().filter { it !in columns && it != TARGET_KEY }.toList()
                        if (unknown.isNotEmpty()) warn(rowPath, "columns 에 없는 칸 ${quoted(unknown)} 은 뺐어요")
                        columns.forEach { key -> row.set<JsonNode>(key, cell(raw.get(key), "$rowPath.$key")) }
                        raw.get(TARGET_KEY)?.takeUnless { it.isNull }?.let { target ->
                            ref(target, ANY_REF, "$rowPath.$TARGET_KEY", "table")?.let { row.put(TARGET_KEY, it.key) }
                        }
                    }
                    raw.isArray -> {
                        positional = true
                        if (raw.size() > columns.size) warn(rowPath, "칸이 columns 보다 많아 뒤를 뺐어요")
                        columns.forEachIndexed { at, key -> row.set<JsonNode>(key, cell(raw.get(at), "$rowPath[$at]")) }
                    }
                    else -> {
                        reject(rowPath, "행은 {열 key: 값} 객체여야 해요 (받은 값 ${short(raw)})")
                        return@forEachIndexed
                    }
                }
                array.add(row)
            }
            if (positional) warn(path, "행을 배열로 줘서 columns 순서대로 맞췄어요 — {열 key: 값} 객체로 쓰세요")
            return array
        }

        private fun cell(value: JsonNode?, path: String): JsonNode = when {
            value == null || value.isNull || value.isMissingNode -> factory.nullNode()
            value.isTextual && value.asText().length > MAX_CELL -> {
                reject(path, "칸 글자는 ${MAX_CELL}자까지예요")
                factory.nullNode()
            }
            value.isTextual || value.isBoolean -> value
            value.isNumber -> numberNode(value.asDouble())
            value.isObject -> factory.objectNode().also { fill(value as ObjectNode, WidgetCatalog.CELL_FIELDS, path, 0, "표 칸", it) }
            else -> {
                reject(path, "칸 값은 글자·숫자·참거짓·{\"text\", \"tone\", \"bold\"} 중 하나예요")
                factory.nullNode()
            }
        }

        private fun subscription(value: JsonNode, path: String): JsonNode? {
            if (!value.isObject) {
                reject(path, "subscription 은 {\"type\": …} 객체여야 해요")
                return null
            }
            val out = factory.objectNode()
            fill(value as ObjectNode, WidgetCatalog.SUBSCRIPTION_FIELDS, path, 0, "subscription", out)
            return out.takeIf { it.has("type") }
        }

        private fun children(value: JsonNode, spec: ChildrenSpec, path: String, depth: Int): JsonNode? {
            val list = asList(value, path) ?: return null
            checkCount(list.size, spec.count, path)
            val array = factory.arrayNode()
            list.forEachIndexed { index, child -> node(child, "$path[$index]", depth + 1, array)?.let { array.add(it) } }
            return array
        }

        private fun items(value: JsonNode, spec: ItemsSpec, path: String, depth: Int, owner: String): JsonNode? {
            val list = asList(value, path) ?: return null
            checkCount(list.size, spec.count, path)
            val usedIds = list.mapNotNull { item -> item.get("id")?.let { scalarText(it) } }.toMutableSet()
            var nextId = 0
            var generated = false
            val array = factory.arrayNode()
            list.forEachIndexed { index, raw ->
                val itemPath = "$path[$index]"
                val item = when {
                    raw.isObject -> (raw as ObjectNode).deepCopy()
                    raw.isValueNode && !raw.isNull && spec.shorthand.isNotEmpty() ->
                        factory.objectNode().also { node -> spec.shorthand.forEach { node.set<JsonNode>(it, raw) } }
                    else -> {
                        reject(itemPath, "항목은 객체여야 해요 (쓸 수 있는 속성: ${spec.fields.keys.joinToString()})")
                        return@forEachIndexed
                    }
                }
                renameAliases(item, spec.aliases, itemPath)
                spec.autoIdPrefix?.let { prefix ->
                    if (scalarText(item.get("id")).isNullOrBlank()) {
                        var candidate: String
                        do {
                            candidate = "$prefix${++nextId}"
                        } while (candidate in usedIds)
                        usedIds += candidate
                        item.put("id", candidate)
                        generated = true
                    }
                }
                val out = factory.objectNode()
                fill(item, spec.fields, itemPath, depth, owner, out)
                array.add(out)
            }
            if (generated) warn(path, "id 가 없는 항목에 ${spec.autoIdPrefix}1, ${spec.autoIdPrefix}2 … 를 붙였어요")
            return array
        }

        private fun asList(value: JsonNode, path: String): List<JsonNode>? = when {
            value.isArray -> value.toList()
            value.isObject -> {
                warn(path, "배열이어야 해서 [ ] 로 감쌌어요")
                listOf(value)
            }
            else -> {
                reject(path, "배열이어야 해요 (받은 값 ${short(value)})")
                null
            }
        }

        private fun checkCount(size: Int, range: IntRange, path: String) {
            when {
                size < range.first -> reject(path, "${range.first}개 이상 있어야 해요 (지금 ${size}개)")
                size > range.last -> reject(path, "${range.last}개까지예요 (지금 ${size}개)")
            }
        }

        // --- 항목 참조 ---

        private fun ref(value: JsonNode, spec: RefSpec, path: String, owner: String): EntityRef? {
            val parsed = parseRef(value, spec, path) ?: return null
            if (parsed.kind !in spec.kinds) {
                reject(path, kindMismatch(parsed, spec, owner))
                return null
            }
            refs.getOrPut(parsed) { mutableListOf() } += path
            return parsed
        }

        private fun parseRef(value: JsonNode, spec: RefSpec, path: String): EntityRef? {
            val text = when {
                value.isTextual -> value.asText().trim()
                value.isIntegralNumber -> value.asText()
                value.isObject -> {
                    val kind = (value.get("kind") ?: value.get("type"))?.takeIf { it.isTextual }?.asText()
                    val id = value.get("id")?.takeIf { it.isIntegralNumber || it.isTextual }?.asText()
                    if (kind != null && id != null) "$kind:$id" else null
                }
                else -> null
            }
            if (text != null) {
                EntityRef.parse(text)?.let { ref ->
                    if (!value.isTextual) warn(path, "항목 참조는 '${ref.key}' 처럼 글자로 써요")
                    return ref
                }
                looseRef(text)?.let { ref ->
                    warn(path, "항목 참조는 '${ref.key}' 처럼 '종류:id' 로 써요 — 고쳐 뒀어요")
                    return ref
                }
                val single = spec.kinds.singleOrNull()
                val id = text.takeIf { DIGITS.matches(it) }?.toLongOrNull()?.takeIf { it > 0 }
                if (single != null && id != null) {
                    return EntityRef(single, id).also { warn(path, "항목 참조는 '${it.key}' 처럼 종류를 붙여 써요 — 고쳐 뒀어요") }
                }
            }
            val kinds = EntityKind.entries.joinToString { it.code }
            reject(path, "항목 참조는 'job:123' 처럼 '종류:id' 로 써요 (종류: $kinds, 받은 값 ${short(value)}) — 검색 결과의 id 를 쓰세요")
            return null
        }

        private fun kindMismatch(ref: EntityRef, spec: RefSpec, owner: String): String {
            val expected = spec.kinds.joinToString { it.code }
            return when {
                owner.endsWith("_card") -> "$owner 에는 $expected:id 만 넣어요 — ${ref.key} 는 ${ref.kind.code}_card 로 보여 주세요"
                owner == "image" -> "image 는 행사(event:id) 사진만 보여 줘요 (받은 값 ${ref.key}) — 다른 항목은 카드 노드를 쓰세요"
                else -> "여기에는 $expected 항목만 쓸 수 있어요 (받은 값 ${ref.key})"
            }
        }

        private fun bindKey(value: JsonNode, path: String): String? {
            val key = scalarText(value)?.trim()?.removeSurrounding("{{", "}}")?.trim()?.removePrefix("state.")
            if (key == null || !KEY.matches(key) || key in WidgetExpressions.RESERVED_NAMES) {
                reject(path, "state 이름을 써요 (영문자·숫자·_ 32자까지, 예: \"answer\") — 받은 값 ${short(value)}")
                return null
            }
            return key
        }

        private fun hydrate(hydrator: WidgetEntityHydrator): Map<EntityRef, ObjectNode> {
            if (refs.isEmpty()) return emptyMap()
            if (refs.size > MAX_REFS) {
                reject(WIDGET, "항목 참조가 너무 많아요 (${refs.size}개, 최대 ${MAX_REFS}개) — 위젯을 나누세요")
                return emptyMap()
            }
            val found = hydrator.hydrate(refs.keys.toSet())
            refs.forEach { (ref, paths) ->
                if (found[ref] == null) paths.forEach { reject(it, "없는 항목 ${ref.key} — 검색 결과의 id 를 쓰세요") }
            }
            return found
        }

        private fun dropImagesWithoutPicture(entities: Map<EntityRef, ObjectNode>) {
            images.forEach { image ->
                val data = entities[image.ref] ?: return@forEach
                if (!data.textOf("imageUrl").isNullOrBlank()) return@forEach
                warn(image.path, "${image.ref.key} 에 이미지가 없어 image 노드를 뺐어요")
                val parent = image.parent
                if (parent == null) {
                    root = factory.objectNode().put("type", "event_card").put("ref", image.ref.key)
                } else {
                    (0 until parent.size()).firstOrNull { parent.get(it) === image.node }?.let { parent.remove(it) }
                }
            }
        }

        // --- 동작 ---

        private fun actionLabel(siblings: ObjectNode): String =
            (siblings.textOf("label") ?: siblings.textOf("title"))
                ?.let { EXPRESSION_SEGMENT.replace(it, " ").replace(WHITESPACE, " ").trim() }
                .orEmpty()

        private fun actions(value: JsonNode, path: String, label: String): JsonNode? {
            val list = when {
                value.isArray -> value.toList()
                value.isObject -> listOf(value)
                else -> {
                    reject(path, "동작은 {\"type\": …} 객체나 그 배열이에요")
                    return null
                }
            }
            if (list.isEmpty() || list.size > MAX_ACTIONS) {
                reject(path, "동작은 1~${MAX_ACTIONS}개예요 (지금 ${list.size}개)")
                return null
            }
            val array = factory.arrayNode()
            list.forEachIndexed { index, raw ->
                action(raw, if (value.isArray) "$path[$index]" else path, label)?.let { array.add(it) }
            }
            return array
        }

        private fun action(raw: JsonNode, path: String, label: String): ObjectNode? {
            if (!raw.isObject) {
                reject(path, "동작은 {\"type\": …} 객체여야 해요")
                return null
            }
            val input = (raw as ObjectNode).deepCopy()
            val actionTypes = WidgetCatalog.ACTIONS.keys.joinToString()
            val rawType = scalarText(input.get("type"))?.trim()
            if (rawType.isNullOrEmpty()) {
                reject("$path.type", "동작 type 이 필요해요 (쓸 수 있는 동작: $actionTypes)")
                return null
            }
            val (type, injected) = WidgetCatalog.resolveAction(rawType) ?: run {
                val hint = WidgetCatalog.suggestActions(rawType).takeIf { it.isNotEmpty() }
                    ?.joinToString(" 또는 ", " — 혹시 ", "?") { "'$it'" }
                    .orEmpty()
                reject("$path.type", "모르는 동작 '$rawType'$hint (쓸 수 있는 동작: $actionTypes)")
                return null
            }
            if (type != rawType) warn("$path.type", "동작 '$rawType' 대신 '$type' 을 써요 — 고쳐 뒀어요")
            injected.forEach { (key, node) -> if (!input.has(key)) input.set<JsonNode>(key, node) }
            renameAliases(input, WidgetCatalog.ACTION_FIELD_ALIASES[type].orEmpty(), path)
            val out = factory.objectNode().put("type", type)
            fill(input, WidgetCatalog.ACTIONS.getValue(type), path, 0, "동작 $type", out, TYPE_KEY)
            return when (type) {
                "set" -> finishSet(out, path)
                "open" -> finishOpen(input, out, path)
                "bookmark", "subscribe", "unsubscribe" -> serverAction(type, out, path, label)
                else -> out
            }
        }

        private fun finishSet(out: ObjectNode, path: String): ObjectNode? {
            val key = out.textOf("key") ?: return null
            if (key in computed) {
                reject("$path.key", "'$key' 는 computed 라 set 으로 바꿀 수 없어요 — state 이름을 쓰세요")
                return null
            }
            val value = out.get("value")
            if (value != null && out.has("expr")) {
                reject(path, "set 에는 value 와 expr 중 하나만 써요")
                return null
            }
            if (value != null && value.isTextual && WHOLE_EXPRESSION.matches(value.asText())) {
                parseExpression(value, "$path.value")?.let { expr ->
                    out.remove("value")
                    out.put("expr", WidgetExpressions.format(expr))
                    warn("$path.value", "{{ }} 로 감싼 value 는 계산하지 않아요 — 계산은 expr 에 쓰세요 (고쳐 뒀어요)")
                }
            }
            if (!out.has("value") && !out.has("expr")) out.putNull("value")
            ensureState(key, defaultFor(out.get("value")), "$path.key")
            return out
        }

        private fun defaultFor(value: JsonNode?): JsonNode = when {
            value == null || value.isNull -> factory.nullNode()
            value.isBoolean -> factory.booleanNode(false)
            value.isNumber -> factory.numberNode(0)
            value.isTextual -> factory.textNode("")
            value.isArray -> factory.arrayNode()
            else -> factory.nullNode()
        }

        private fun finishOpen(input: ObjectNode, out: ObjectNode, path: String): ObjectNode? {
            val given = listOf("target", "page").count { input.get(it)?.isNull == false }
            if (given != 1) {
                reject(path, "open 에는 target(항목, 예: \"event:12\") 과 page(화면) 중 하나만 써요")
                return null
            }
            return out
        }

        private fun serverAction(type: String, out: ObjectNode, path: String, label: String): ObjectNode? {
            val (actionType, target, params) = when (type) {
                "bookmark" -> {
                    val target = out.refOf("target") ?: return null
                    val add = out.get("value")?.asBoolean() ?: true
                    Triple(if (add) ServerActionType.BOOKMARK_ADD else ServerActionType.BOOKMARK_REMOVE, target, emptyMap<String, Any?>())
                }
                "subscribe" -> {
                    val subscription = out.get("subscription") ?: return null
                    Triple(ServerActionType.SUBSCRIBE, null, subscription.properties().associate { (key, value) -> key to plain(value) })
                }
                else -> {
                    val id = out.get("subscriptionId")?.asLong() ?: return null
                    Triple(ServerActionType.UNSUBSCRIBE, null, mapOf<String, Any?>("subscriptionId" to id))
                }
            }
            val kind = SERVER_KINDS.getValue(actionType)
            val node = factory.objectNode().put("type", "server")
            node.putNull("actionId")
            node.put("kind", kind)
            target?.let { node.put("target", it.key) }
            node.put("destructive", actionType == ServerActionType.BOOKMARK_REMOVE || actionType == ServerActionType.UNSUBSCRIBE)
            val spec = ServerActionSpec(actionType, target, params, label.ifBlank { DEFAULT_LABELS.getValue(kind) })
            serverActions += PendingServerAction(path, spec, node)
            return node
        }

        private fun mint(minter: WidgetActionMinter) {
            serverActions.forEach { action ->
                try {
                    action.node.put("actionId", minter.mint(action.spec))
                } catch (e: IllegalArgumentException) {
                    reject(action.path, e.message?.takeIf { it.isNotBlank() } ?: "이 동작은 만들 수 없어요")
                }
            }
        }

        // --- 결과 ---

        private fun output(title: String?, tree: ObjectNode, entities: Map<EntityRef, ObjectNode>): ObjectNode {
            val widget = factory.objectNode()
            widget.put("v", VERSION)
            widget.put("id", newWidgetId())
            title?.let { widget.put("title", it) }
            widget.set<JsonNode>("state", stateNode())
            widget.set<JsonNode>("computed", factory.objectNode().apply {
                computed.forEach { (key, expr) -> put(key, WidgetExpressions.format(expr)) }
            })
            widget.set<JsonNode>("root", tree)
            widget.set<JsonNode>("entities", factory.objectNode().apply {
                refs.keys.forEach { ref -> entities[ref]?.let { set<JsonNode>(ref.key, it.deepCopy()) } }
            })
            return widget
        }

        private fun fallbackText(title: String?, entities: Map<EntityRef, ObjectNode>): String {
            val env = initialEnvironment()
            val lines = mutableListOf<String>()
            fun add(line: String?) {
                line?.trim()?.takeIf { it.isNotEmpty() && it !in lines }?.let { lines += it }
            }
            add(title)
            fallback.forEach { piece ->
                add(
                    when (piece) {
                        is FallbackPiece.Template -> piece.prefix + WidgetExpressions.interpolate(piece.text, env)
                        is FallbackPiece.Plain -> piece.text
                        is FallbackPiece.Entity -> entities[piece.ref]?.let { it.textOf("title") ?: it.textOf("name") }
                    }
                )
            }
            val text = lines.joinToString("\n")
            return if (text.length <= MAX_FALLBACK) text else text.take(MAX_FALLBACK - 1) + "…"
        }

        /** state 처음 값과, 그걸로 계산한 computed (의존 순서대로) */
        private fun initialEnvironment(): Map<String, Any?> {
            val env = LinkedHashMap<String, Any?>()
            state.forEach { (key, value) -> env[key] = WidgetExpressions.fromJson(value) }
            val pending = LinkedHashSet(computed.keys)
            while (pending.isNotEmpty()) {
                val ready = pending.filter { key ->
                    WidgetExpressions.identifiers(computed.getValue(key)).all { it !in computed || it in env }
                }
                if (ready.isEmpty()) break
                ready.forEach { key ->
                    env[key] = try {
                        WidgetExpressions.evaluate(computed.getValue(key), env)
                    } catch (e: ExpressionException) {
                        null
                    }
                    pending -= key
                }
            }
            return env
        }

        private fun short(value: JsonNode?): String {
            val text = value?.let { objectMapper.writeValueAsString(it) } ?: "null"
            return if (text.length <= 40) text else text.take(39) + "…"
        }
    }

    companion object {
        const val VERSION = 1
        const val MAX_INPUT_BYTES = 64 * 1024
        const val MAX_NODES = 400
        const val MAX_DEPTH = 14
        const val MAX_ERRORS = 30
        const val MAX_WARNINGS = 30
        const val MAX_REFS = 40
        const val MAX_STATE_KEYS = 50
        const val MAX_STATE_BYTES = 4 * 1024
        const val MAX_COMPUTED = 30
        const val MAX_TITLE = 80
        const val MAX_FALLBACK = 1000

        private const val MAX_ACTIONS = 3
        private const val MAX_ROWS = 30
        private const val MAX_CELL = 500
        private const val MAX_LABEL = 100
        private const val MAX_SCALAR = 200
        private const val MAX_ID = 9.0E15
        private const val WIDGET = "widget"
        private const val ROOT = "root"
        private const val TARGET_KEY = "_target"
        private const val ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789"

        private val KEY = Regex("""^[a-zA-Z_][a-zA-Z0-9_]{0,31}$""")
        private val LOOSE_REF = Regex("""^([a-zA-Z]+)\s*[/#_\-.=]\s*(\d{1,18})$""")
        private val DIGITS = Regex("""^\d{1,18}$""")
        private val DOTTED_DATE = Regex("""^(\d{4})[./](\d{1,2})[./](\d{1,2})\.?$""")
        private val WHOLE_EXPRESSION = Regex("""^\s*\{\{[^{}]*}}\s*$""")
        private val EXPRESSION_SEGMENT = Regex("""\{\{.*?}}""")
        private val WHITESPACE = Regex("""\s+""")
        private val MINUTES: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
        private val NODE_KEYS = setOf("type", "visible")
        private val TYPE_KEY = setOf("type")
        private val ENVELOPE_KEYS = setOf("title", "state", "computed", "root")
        private val GENERATED_KEYS = setOf("v", "id", "entities")
        private val ANY_REF = RefSpec()
        private val SERVER_KINDS = mapOf(
            ServerActionType.BOOKMARK_ADD to "bookmark",
            ServerActionType.BOOKMARK_REMOVE to "unbookmark",
            ServerActionType.SUBSCRIBE to "subscribe",
            ServerActionType.UNSUBSCRIBE to "unsubscribe",
        )
        private val DEFAULT_LABELS = mapOf(
            "bookmark" to "북마크",
            "unbookmark" to "북마크 해제",
            "subscribe" to "새 글 알림 받기",
            "unsubscribe" to "알림 끄기",
        )
        private val random = SecureRandom()

        private fun newWidgetId(): String = "w_" + (1..12).map { ID_CHARS[random.nextInt(ID_CHARS.length)] }.joinToString("")

        private fun scalarText(value: JsonNode?): String? = when {
            value == null -> null
            value.isTextual -> value.asText()
            value.isNumber -> WidgetExpressions.formatNumber(value.asDouble())
            value.isBoolean -> value.asBoolean().toString()
            else -> null
        }

        private fun plain(value: JsonNode): Any? = when {
            value.isIntegralNumber -> value.asLong()
            value.isNumber -> value.asDouble()
            value.isBoolean -> value.asBoolean()
            value.isNull -> null
            else -> value.asText()
        }

        private fun looseRef(text: String): EntityRef? {
            val match = LOOSE_REF.matchEntire(text) ?: return null
            val kind = EntityKind.fromCode(match.groupValues[1]) ?: EntityKind.fromCode(match.groupValues[1].removeSuffix("s")) ?: return null
            return match.groupValues[2].toLongOrNull()?.takeIf { it > 0 }?.let { EntityRef(kind, it) }
        }

        private fun normalizeDate(text: String): String? {
            DOTTED_DATE.matchEntire(text)?.let { match ->
                val (year, month, day) = match.destructured
                return try {
                    LocalDate.of(year.toInt(), month.toInt(), day.toInt()).toString()
                } catch (e: DateTimeException) {
                    null
                }
            }
            val candidate = text.replace(' ', 'T')
            return attempt { LocalDate.parse(text).toString() }
                ?: attempt { LocalDateTime.parse(candidate).format(MINUTES) }
                ?: attempt { OffsetDateTime.parse(candidate).atZoneSameInstant(WidgetExpressions.ZONE).toLocalDateTime().format(MINUTES) }
        }

        private fun attempt(block: () -> String): String? = try {
            block()
        } catch (e: DateTimeException) {
            null
        }

        private fun quoted(names: List<String>): String = names.joinToString { "'$it'" }

        private fun fmt(value: Double): String = WidgetExpressions.formatNumber(value)

        private fun JsonNode.textOf(field: String): String? = get(field)?.takeIf { it.isTextual }?.asText()

        private fun JsonNode.refOf(field: String): EntityRef? = EntityRef.parse(textOf(field))
    }
}
