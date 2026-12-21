package duit.server.domain.assistant.ui

import com.fasterxml.jackson.databind.JsonNode
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** 위젯 표현식의 문법 트리 */
sealed interface WidgetExpr {
    val position: Int

    data class Literal(val value: Any?, override val position: Int) : WidgetExpr
    data class ListLiteral(val items: List<WidgetExpr>, override val position: Int) : WidgetExpr
    data class Identifier(val name: String, override val position: Int) : WidgetExpr
    data class Member(val target: WidgetExpr, val name: String, override val position: Int) : WidgetExpr
    data class Index(val target: WidgetExpr, val index: WidgetExpr, override val position: Int) : WidgetExpr
    data class Call(val function: String, val args: List<WidgetExpr>, override val position: Int) : WidgetExpr
    data class Unary(val operator: String, val operand: WidgetExpr, override val position: Int) : WidgetExpr
    data class Binary(
        val operator: String,
        val left: WidgetExpr,
        val right: WidgetExpr,
        override val position: Int,
    ) : WidgetExpr

    data class Conditional(
        val condition: WidgetExpr,
        val whenTrue: WidgetExpr,
        val whenFalse: WidgetExpr,
        override val position: Int,
    ) : WidgetExpr
}

/** 문법 오류나 계산 한도 초과. [position] 은 식에서 문제가 난 글자 위치 (0부터, 모르면 -1) */
class ExpressionException(message: String, val position: Int = -1) : IllegalArgumentException(message)

sealed interface TemplatePart {
    data class Text(val text: String) : TemplatePart
    data class Expression(val source: String, val expr: WidgetExpr) : TemplatePart
}

/**
 * 위젯 표현식 — 상태(state)·계산값(computed)으로 글자, 보이기 조건, 버튼 동작 값을 만드는 작은 계산식이다.
 * 서버는 검증과 대체 글(fallback) 만들기에 쓰고, 클라이언트(Flutter·웹)는 같은 문법·의미로 화면에서 계산한다.
 * 의미의 기준은 이 파일과 `src/test/resources/assistant/expression-cases.json` 이다.
 *
 * - 문법: `a ? b : c`, `||`, `&&`, `== !=`, `< <= > >=`, `+ -`, `* / %`, 단항 `! -`, `.이름`, `[식]`,
 *   숫자, 'a'·"a" 글자, true·false·null, 이름, 함수 호출, 괄호, 목록 `[a, b]`
 * - 값: 숫자(전부 실수), 글자, 참거짓, null, 목록, 객체. 정수인 숫자는 소수점 없이 보인다
 * - `+` 는 한쪽이 글자면 잇고(null 은 빈 글), 계산에 null·다른 타입이 끼면 null, 0으로 나누면 null
 * - `==` 는 값 비교(숫자 1 과 글자 '1' 은 다르다), 크기 비교는 숫자끼리·글자끼리만 (그 밖엔 false)
 * - `&&`·`||` 는 앞에서 결과가 정해지면 뒤를 계산하지 않고 참거짓을 돌려준다. 거짓으로 보는 값: false, null, 0, '', []
 * - null 의 `.이름`·`[i]` 는 null. 글자 길이는 코드 포인트 수, `%` 는 나눠지는 수의 부호를 따른다 (-7 % 3 = -1)
 * - 반올림은 십진 기준으로 0.5 를 0에서 먼 쪽으로 (round(2.5) = 3, round(-2.5) = -3, round(1.005, 2) = 1.01)
 * - 한도: 식 300자, 중첩 32단계, 계산 10,000단계, 결과 글 10,000자
 */
object WidgetExpressions {
    const val MAX_SOURCE_LENGTH = 300
    const val MAX_NESTING = 32
    const val MAX_STEPS = 10_000
    const val MAX_STRING_LENGTH = 10_000
    private const val MAX_DECIMALS = 10

    val ZONE: ZoneId = ZoneId.of("Asia/Seoul")

    /** 함수 이름 → 받는 인자 수 */
    val FUNCTIONS: Map<String, IntRange> = linkedMapOf(
        "round" to 1..2,
        "floor" to 1..1,
        "ceil" to 1..1,
        "abs" to 1..1,
        "min" to 1..Int.MAX_VALUE,
        "max" to 1..Int.MAX_VALUE,
        "clamp" to 3..3,
        "sum" to 1..1,
        "avg" to 1..1,
        "len" to 1..1,
        "str" to 1..1,
        "num" to 1..1,
        "fixed" to 1..2,
        "format" to 1..1,
        "pct" to 1..2,
        "includes" to 2..2,
        "join" to 1..2,
        "if" to 3..3,
        "daysUntil" to 1..1,
        "today" to 0..0,
    )

    /** state·computed 이름으로 쓸 수 없는 이름. state·computed 는 `state.x` 처럼 앞에 붙는 말로 본다 */
    val RESERVED_NAMES: Set<String> = setOf("true", "false", "null", "state", "computed")

    private val SCOPES = setOf("state", "computed")

    fun parse(source: String): WidgetExpr {
        if (source.isBlank()) throw ExpressionException("식이 비어 있어요", 0)
        if (source.length > MAX_SOURCE_LENGTH) {
            throw ExpressionException("식이 너무 길어요 (${source.length}자, 최대 ${MAX_SOURCE_LENGTH}자) — computed 로 나누세요", 0)
        }
        return Parser(Tokenizer(source).tokenize()).parseAll()
    }

    /** 식이 읽는 state·computed 이름 (멤버 이름·함수 이름 제외) */
    fun identifiers(expr: WidgetExpr): Set<String> = buildSet { collectIdentifiers(expr, this) }

    private fun collectIdentifiers(expr: WidgetExpr, out: MutableSet<String>) {
        when (expr) {
            is WidgetExpr.Literal -> Unit
            is WidgetExpr.Identifier -> out += expr.name
            is WidgetExpr.ListLiteral -> expr.items.forEach { collectIdentifiers(it, out) }
            is WidgetExpr.Member -> collectIdentifiers(expr.target, out)
            is WidgetExpr.Index -> {
                collectIdentifiers(expr.target, out)
                collectIdentifiers(expr.index, out)
            }
            is WidgetExpr.Call -> expr.args.forEach { collectIdentifiers(it, out) }
            is WidgetExpr.Unary -> collectIdentifiers(expr.operand, out)
            is WidgetExpr.Binary -> {
                collectIdentifiers(expr.left, out)
                collectIdentifiers(expr.right, out)
            }
            is WidgetExpr.Conditional -> {
                collectIdentifiers(expr.condition, out)
                collectIdentifiers(expr.whenTrue, out)
                collectIdentifiers(expr.whenFalse, out)
            }
        }
    }

    /** 모델이 자주 쓰는 `state.x`·`computed.x` 를 `x` 로 바꾼다. 바꾼 게 있으면 두 번째 값이 true */
    fun stripScopePrefix(expr: WidgetExpr): Pair<WidgetExpr, Boolean> {
        var changed = false
        fun rewrite(e: WidgetExpr): WidgetExpr = when (e) {
            is WidgetExpr.Member -> {
                val target = e.target
                if (target is WidgetExpr.Identifier && target.name in SCOPES) {
                    changed = true
                    WidgetExpr.Identifier(e.name, e.position)
                } else {
                    e.copy(target = rewrite(target))
                }
            }
            is WidgetExpr.Literal, is WidgetExpr.Identifier -> e
            is WidgetExpr.ListLiteral -> e.copy(items = e.items.map(::rewrite))
            is WidgetExpr.Index -> e.copy(target = rewrite(e.target), index = rewrite(e.index))
            is WidgetExpr.Call -> e.copy(args = e.args.map(::rewrite))
            is WidgetExpr.Unary -> e.copy(operand = rewrite(e.operand))
            is WidgetExpr.Binary -> e.copy(left = rewrite(e.left), right = rewrite(e.right))
            is WidgetExpr.Conditional -> e.copy(
                condition = rewrite(e.condition),
                whenTrue = rewrite(e.whenTrue),
                whenFalse = rewrite(e.whenFalse),
            )
        }
        return rewrite(expr) to changed
    }

    /** 표준 표기 (`===` → `==`, 글자는 작은따옴표, 필요한 괄호만). 클라이언트에는 이 표기만 나간다 */
    fun format(expr: WidgetExpr): String = Printer.print(expr, 0)

    /** `"점수 {{score}}점"` 을 글과 식으로 나눈다. 닫히지 않은 `{{`, 빈 `{{ }}`, 문법 오류는 [ExpressionException] */
    fun parseTemplate(template: String): List<TemplatePart> {
        val parts = mutableListOf<TemplatePart>()
        var index = 0
        while (index < template.length) {
            val open = template.indexOf("{{", index)
            if (open < 0) {
                parts += TemplatePart.Text(template.substring(index))
                break
            }
            if (open > index) parts += TemplatePart.Text(template.substring(index, open))
            val close = template.indexOf("}}", open + 2)
            if (close < 0) throw ExpressionException("'{{' 를 닫는 '}}' 가 없어요", open)
            val source = template.substring(open + 2, close).trim()
            if (source.contains("{{")) throw ExpressionException("'{{' 안에 다시 '{{' 를 쓸 수 없어요", open)
            if (source.isEmpty()) throw ExpressionException("빈 '{{ }}' 가 있어요", open)
            val expr = try {
                parse(source)
            } catch (e: ExpressionException) {
                throw ExpressionException("{{$source}} — ${e.message}", open)
            }
            parts += TemplatePart.Expression(source, expr)
            index = close + 2
        }
        return parts
    }

    fun hasExpressions(template: String): Boolean = template.contains("{{")

    fun formatTemplate(parts: List<TemplatePart>): String = parts.joinToString("") {
        when (it) {
            is TemplatePart.Text -> it.text
            is TemplatePart.Expression -> "{{" + format(it.expr) + "}}"
        }
    }

    /** 템플릿을 계산해 글로 만든다. 계산에 실패한 칸은 빈 글이 된다 (클라이언트도 같다) */
    fun interpolate(template: String, env: Map<String, Any?>, today: LocalDate = LocalDate.now(ZONE)): String {
        val parts = try {
            parseTemplate(template)
        } catch (_: ExpressionException) {
            return template
        }
        return interpolate(parts, env, today)
    }

    fun interpolate(parts: List<TemplatePart>, env: Map<String, Any?>, today: LocalDate = LocalDate.now(ZONE)): String =
        parts.joinToString("") { part ->
            when (part) {
                is TemplatePart.Text -> part.text
                is TemplatePart.Expression -> try {
                    stringify(evaluate(part.expr, env, today))
                } catch (_: ExpressionException) {
                    ""
                }
            }
        }

    fun evaluate(expr: WidgetExpr, env: Map<String, Any?>, today: LocalDate = LocalDate.now(ZONE)): Any? =
        Evaluator(env, today).eval(expr)

    /** 화면에 보일 글. null 은 빈 글, 정수인 숫자는 소수점 없이, 목록은 ", " 로 잇는다 */
    fun stringify(value: Any?): String = when (value) {
        null -> ""
        is String -> value
        is Boolean -> value.toString()
        is Number -> formatNumber(value.toDouble())
        is List<*> -> value.joinToString(", ") { stringify(it) }
        is Map<*, *> -> value.entries.joinToString(", ", "{", "}") { "${it.key}: ${stringify(it.value)}" }
        is JsonNode -> stringify(fromJson(value))
        else -> value.toString()
    }

    fun truthy(value: Any?): Boolean = when (value) {
        null -> false
        is Boolean -> value
        is Number -> value.toDouble().let { it != 0.0 && !it.isNaN() }
        is String -> value.isNotEmpty()
        is List<*> -> value.isNotEmpty()
        else -> true
    }

    /** JSON 을 표현식 값으로 (숫자는 모두 Double) */
    fun fromJson(node: JsonNode?): Any? = when {
        node == null || node.isNull || node.isMissingNode -> null
        node.isNumber -> node.asDouble()
        node.isTextual -> node.asText()
        node.isBoolean -> node.asBoolean()
        node.isArray -> node.map { fromJson(it) }
        node.isObject -> node.properties().associate { it.key to fromJson(it.value) }
        else -> node.asText()
    }

    fun normalize(value: Any?): Any? = when (value) {
        null, is String, is Boolean -> value
        is Number -> value.toDouble().takeIf { it.isFinite() }
        is JsonNode -> fromJson(value)
        is List<*> -> value.map(::normalize)
        is Map<*, *> -> value.entries.associate { it.key.toString() to normalize(it.value) }
        else -> value.toString()
    }

    fun formatNumber(value: Double): String = when {
        !value.isFinite() -> ""
        value == Math.rint(value) && abs(value) < 1e15 -> value.toLong().toString()
        else -> BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
    }

    fun valueEquals(a: Any?, b: Any?): Boolean {
        val left = normalize(a)
        val right = normalize(b)
        return when {
            left == null || right == null -> left == null && right == null
            left is Double && right is Double -> left.toDouble() == right.toDouble()
            left is List<*> && right is List<*> ->
                left.size == right.size && left.indices.all { valueEquals(left[it], right[it]) }
            left is Map<*, *> && right is Map<*, *> ->
                left.keys == right.keys && left.keys.all { valueEquals(left[it], right[it]) }
            else -> left == right
        }
    }

    private enum class TokenType { NUMBER, STRING, IDENT, OP, END }

    private data class Token(val type: TokenType, val text: String, val position: Int, val value: Any? = null)

    private class Tokenizer(private val source: String) {
        private var index = 0

        fun tokenize(): List<Token> {
            val tokens = mutableListOf<Token>()
            while (true) {
                while (index < source.length && source[index].isWhitespace()) index++
                if (index >= source.length) {
                    tokens += Token(TokenType.END, "", index)
                    return tokens
                }
                val c = source[index]
                tokens += when {
                    c.isAsciiDigit() -> number()
                    c == '\'' || c == '"' -> string(c)
                    c.isLetter() || c == '_' -> identifier()
                    else -> operator()
                }
            }
        }

        private fun Char.isAsciiDigit() = this in '0'..'9'

        private fun number(): Token {
            val start = index
            while (index < source.length && source[index].isAsciiDigit()) index++
            if (index + 1 < source.length && source[index] == '.' && source[index + 1].isAsciiDigit()) {
                index++
                while (index < source.length && source[index].isAsciiDigit()) index++
            }
            if (index < source.length && (source[index].isLetterOrDigit() || source[index] == '_')) {
                throw ExpressionException("숫자 뒤에 글자가 붙어 있어요: '${source.substring(start, index + 1)}'", start)
            }
            val text = source.substring(start, index)
            return Token(TokenType.NUMBER, text, start, text.toDouble())
        }

        private fun string(quote: Char): Token {
            val start = index++
            val builder = StringBuilder()
            while (true) {
                if (index >= source.length) throw ExpressionException("따옴표($quote)가 닫히지 않았어요", start)
                when (val c = source[index]) {
                    quote -> {
                        index++
                        return Token(TokenType.STRING, source.substring(start, index), start, builder.toString())
                    }
                    '\\' -> {
                        if (index + 1 >= source.length) throw ExpressionException("따옴표($quote)가 닫히지 않았어요", start)
                        builder.append(
                            when (val escaped = source[index + 1]) {
                                'n' -> '\n'
                                't' -> '\t'
                                '\\', '\'', '"' -> escaped
                                else -> throw ExpressionException("쓸 수 없는 이스케이프 '\\$escaped'", index)
                            }
                        )
                        index += 2
                    }
                    else -> {
                        builder.append(c)
                        index++
                    }
                }
            }
        }

        private fun identifier(): Token {
            val start = index
            while (index < source.length && (source[index].isLetterOrDigit() || source[index] == '_')) index++
            return Token(TokenType.IDENT, source.substring(start, index), start)
        }

        private fun operator(): Token {
            val start = index
            val symbol = SYMBOLS.firstOrNull { source.startsWith(it, index) }
                ?: throw ExpressionException(unexpected(source[index]), start)
            index += symbol.length
            val canonical = when (symbol) {
                "===" -> "=="
                "!==" -> "!="
                else -> symbol
            }
            return Token(TokenType.OP, canonical, start)
        }

        private fun unexpected(c: Char): String = when (c) {
            '=' -> "'=' 대신 비교는 '==' 를 쓰세요 (값 바꾸기는 set 동작으로)"
            '&' -> "'&' 대신 '&&' 를 쓰세요"
            '|' -> "'|' 대신 '||' 를 쓰세요"
            '{', '}' -> "식 안에 '{' '}' 를 쓸 수 없어요"
            '`' -> "백틱(`) 글자는 쓸 수 없어요 — 'a' + b 처럼 이으세요"
            else -> "쓸 수 없는 문자 '$c'"
        }

        companion object {
            /** 긴 기호부터 맞춘다 */
            private val SYMBOLS = listOf(
                "===", "!==", "==", "!=", "<=", ">=", "&&", "||",
                "?", ":", "<", ">", "+", "-", "*", "/", "%", "!", ".", "[", "]", "(", ")", ",",
            )
        }
    }

    private class Parser(private val tokens: List<Token>) {
        private var index = 0
        private var depth = 0

        fun parseAll(): WidgetExpr {
            val expr = conditional()
            val token = peek()
            if (token.type != TokenType.END) {
                throw ExpressionException("'${token.text}' 앞에서 식이 끝나야 해요 (연산자가 빠졌나요?)", token.position)
            }
            return expr
        }

        private fun peek(): Token = tokens[index]

        private fun next(): Token = tokens[index++]

        private fun isOp(symbol: String): Boolean = peek().let { it.type == TokenType.OP && it.text == symbol }

        private fun accept(symbol: String): Boolean = isOp(symbol).also { if (it) index++ }

        private fun expect(symbol: String, context: String) {
            if (accept(symbol)) return
            val token = peek()
            val found = if (token.type == TokenType.END) "식의 끝" else "'${token.text}'"
            throw ExpressionException("$context: '$symbol' 가 와야 하는데 $found 가 있어요", token.position)
        }

        private inline fun <T> nested(block: () -> T): T {
            if (++depth > MAX_NESTING) throw ExpressionException("식이 너무 깊게 중첩됐어요 (최대 ${MAX_NESTING}단계)", peek().position)
            try {
                return block()
            } finally {
                depth--
            }
        }

        private fun conditional(): WidgetExpr = nested {
            val condition = or()
            if (accept("?")) {
                val whenTrue = conditional()
                expect(":", "조건식 a ? b : c")
                WidgetExpr.Conditional(condition, whenTrue, conditional(), condition.position)
            } else {
                condition
            }
        }

        private fun or(): WidgetExpr = binary(OR) { and() }

        private fun and(): WidgetExpr = binary(AND) { equality() }

        private fun equality(): WidgetExpr = binary(EQUALITY) { comparison() }

        private fun comparison(): WidgetExpr = binary(COMPARISON) { additive() }

        private fun additive(): WidgetExpr = binary(ADDITIVE) { multiplicative() }

        private fun multiplicative(): WidgetExpr = binary(MULTIPLICATIVE) { unary() }

        private inline fun binary(operators: Set<String>, operand: () -> WidgetExpr): WidgetExpr {
            var left = operand()
            while (peek().type == TokenType.OP && peek().text in operators) {
                val operator = next()
                left = WidgetExpr.Binary(operator.text, left, operand(), operator.position)
            }
            return left
        }

        private fun unary(): WidgetExpr {
            val token = peek()
            if (token.type == TokenType.OP && (token.text == "!" || token.text == "-")) {
                next()
                return nested { WidgetExpr.Unary(token.text, unary(), token.position) }
            }
            return postfix()
        }

        private fun postfix(): WidgetExpr {
            var expr = primary()
            while (true) {
                expr = when {
                    accept(".") -> {
                        val name = next()
                        if (name.type != TokenType.IDENT) throw ExpressionException("'.' 뒤에는 이름이 와야 해요", name.position)
                        if (isOp("(")) throw ExpressionException(methodCall(name.text), name.position)
                        WidgetExpr.Member(expr, name.text, name.position)
                    }
                    isOp("[") -> {
                        val open = next()
                        val index = conditional()
                        expect("]", "[ ] 로 칸 읽기")
                        WidgetExpr.Index(expr, index, open.position)
                    }
                    else -> return expr
                }
            }
        }

        private fun primary(): WidgetExpr {
            val token = next()
            return when (token.type) {
                TokenType.NUMBER, TokenType.STRING -> WidgetExpr.Literal(token.value, token.position)
                TokenType.IDENT -> when (token.text) {
                    "true" -> WidgetExpr.Literal(true, token.position)
                    "false" -> WidgetExpr.Literal(false, token.position)
                    "null" -> WidgetExpr.Literal(null, token.position)
                    else -> if (isOp("(")) call(token) else WidgetExpr.Identifier(token.text, token.position)
                }
                TokenType.OP -> when (token.text) {
                    "(" -> conditional().also { expect(")", "괄호") }
                    "[" -> listLiteral(token)
                    else -> throw ExpressionException("'${token.text}' 가 올 자리가 아니에요", token.position)
                }
                TokenType.END -> throw ExpressionException("식이 덜 끝났어요", token.position)
            }
        }

        private fun listLiteral(open: Token): WidgetExpr {
            val items = mutableListOf<WidgetExpr>()
            if (!accept("]")) {
                do {
                    items += conditional()
                } while (accept(","))
                expect("]", "목록 [a, b]")
            }
            return WidgetExpr.ListLiteral(items, open.position)
        }

        private fun call(name: Token): WidgetExpr {
            val arity = FUNCTIONS[name.text] ?: throw ExpressionException(unknownFunction(name.text), name.position)
            next()
            val args = mutableListOf<WidgetExpr>()
            if (!accept(")")) {
                do {
                    args += conditional()
                } while (accept(","))
                expect(")", "${name.text}(...)")
            }
            if (args.size !in arity) {
                val expected = when {
                    arity.last == Int.MAX_VALUE -> "${arity.first}개 이상"
                    arity.first == arity.last -> "${arity.first}개"
                    else -> "${arity.first}~${arity.last}개"
                }
                throw ExpressionException("${name.text}() 는 인자를 $expected 받아요 (${args.size}개 줌)", name.position)
            }
            return WidgetExpr.Call(name.text, args, name.position)
        }

        private fun methodCall(name: String): String {
            val function = METHOD_HINTS[name] ?: name.takeIf { it in FUNCTIONS }
            val hint = function?.let { " — $it(값, ...) 처럼 함수로 쓰세요" } ?: ""
            return "'.$name(...)' 같은 메서드 호출은 못 써요$hint"
        }

        private fun unknownFunction(name: String): String {
            val hint = METHOD_HINTS[name]?.let { " — $it(...) 를 쓰세요" }
                ?: suggestSimilar(FUNCTIONS.keys, name, 1).firstOrNull()?.let { " — 혹시 $it() 인가요?" }
                ?: ""
            return "모르는 함수 '$name'$hint (쓸 수 있는 함수: ${FUNCTIONS.keys.joinToString(", ")})"
        }

        companion object {
            private val OR = setOf("||")
            private val AND = setOf("&&")
            private val EQUALITY = setOf("==", "!=")
            private val COMPARISON = setOf("<", "<=", ">", ">=")
            private val ADDITIVE = setOf("+", "-")
            private val MULTIPLICATIVE = setOf("*", "/", "%")
            private val METHOD_HINTS = mapOf(
                "toFixed" to "fixed",
                "length" to "len",
                "size" to "len",
                "count" to "len",
                "toString" to "str",
                "String" to "str",
                "Number" to "num",
                "parseFloat" to "num",
                "parseInt" to "num",
                "includes" to "includes",
                "contains" to "includes",
                "join" to "join",
                "toLocaleString" to "format",
                "now" to "today",
            )
        }
    }

    private object Printer {
        private const val CONDITIONAL = 1
        private const val UNARY = 8
        private const val POSTFIX = 9

        private val BINARY = mapOf(
            "||" to 2, "&&" to 3,
            "==" to 4, "!=" to 4,
            "<" to 5, "<=" to 5, ">" to 5, ">=" to 5,
            "+" to 6, "-" to 6,
            "*" to 7, "/" to 7, "%" to 7,
        )

        fun print(expr: WidgetExpr, minPrecedence: Int): String {
            val (text, precedence) = render(expr)
            return if (precedence < minPrecedence) "($text)" else text
        }

        private fun render(expr: WidgetExpr): Pair<String, Int> = when (expr) {
            is WidgetExpr.Literal -> literal(expr.value) to POSTFIX
            is WidgetExpr.Identifier -> expr.name to POSTFIX
            is WidgetExpr.ListLiteral -> expr.items.joinToString(", ", "[", "]") { print(it, 0) } to POSTFIX
            is WidgetExpr.Member -> "${print(expr.target, POSTFIX)}.${expr.name}" to POSTFIX
            is WidgetExpr.Index -> "${print(expr.target, POSTFIX)}[${print(expr.index, 0)}]" to POSTFIX
            is WidgetExpr.Call -> expr.args.joinToString(", ", "${expr.function}(", ")") { print(it, 0) } to POSTFIX
            is WidgetExpr.Unary -> "${expr.operator}${print(expr.operand, UNARY + 1)}" to UNARY
            is WidgetExpr.Binary -> BINARY.getValue(expr.operator).let { precedence ->
                "${print(expr.left, precedence)} ${expr.operator} ${print(expr.right, precedence + 1)}" to precedence
            }
            is WidgetExpr.Conditional -> {
                val condition = print(expr.condition, CONDITIONAL + 1)
                "$condition ? ${print(expr.whenTrue, 0)} : ${print(expr.whenFalse, CONDITIONAL)}" to CONDITIONAL
            }
        }

        private fun literal(value: Any?): String = when (value) {
            null -> "null"
            is String -> "'" + value.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n").replace("\t", "\\t") + "'"
            is Number -> formatNumber(value.toDouble())
            else -> value.toString()
        }
    }

    private class Evaluator(private val env: Map<String, Any?>, private val today: LocalDate) {
        private var steps = 0

        fun eval(expr: WidgetExpr): Any? {
            if (++steps > MAX_STEPS) throw ExpressionException("계산이 너무 길어요 (최대 ${MAX_STEPS}단계)", expr.position)
            return when (expr) {
                is WidgetExpr.Literal -> normalize(expr.value)
                is WidgetExpr.Identifier -> normalize(env[expr.name])
                is WidgetExpr.ListLiteral -> expr.items.map(::eval)
                is WidgetExpr.Member -> member(eval(expr.target), expr.name)
                is WidgetExpr.Index -> index(eval(expr.target), eval(expr.index))
                is WidgetExpr.Call -> call(expr)
                is WidgetExpr.Unary -> unary(expr.operator, eval(expr.operand))
                is WidgetExpr.Binary -> binary(expr)
                is WidgetExpr.Conditional -> if (truthy(eval(expr.condition))) eval(expr.whenTrue) else eval(expr.whenFalse)
            }
        }

        private fun unary(operator: String, value: Any?): Any? = when (operator) {
            "!" -> !truthy(value)
            else -> (value as? Double)?.let { -it }
        }

        private fun member(target: Any?, name: String): Any? = when (target) {
            is Map<*, *> -> normalize(target[name])
            is List<*> -> if (name == "length") target.size.toDouble() else null
            is String -> if (name == "length") target.codePointCount(0, target.length).toDouble() else null
            else -> null
        }

        private fun index(target: Any?, key: Any?): Any? = when {
            target is List<*> && key is Double && key == Math.rint(key) && key >= 0 && key < target.size ->
                normalize(target[key.toInt()])
            target is Map<*, *> && key is String -> normalize(target[key])
            else -> null
        }

        private fun binary(expr: WidgetExpr.Binary): Any? {
            when (expr.operator) {
                "&&" -> return truthy(eval(expr.left)) && truthy(eval(expr.right))
                "||" -> return truthy(eval(expr.left)) || truthy(eval(expr.right))
            }
            val left = eval(expr.left)
            val right = eval(expr.right)
            return when (expr.operator) {
                "==" -> valueEquals(left, right)
                "!=" -> !valueEquals(left, right)
                "<" -> compare(left, right)?.let { it < 0 } ?: false
                "<=" -> compare(left, right)?.let { it <= 0 } ?: false
                ">" -> compare(left, right)?.let { it > 0 } ?: false
                ">=" -> compare(left, right)?.let { it >= 0 } ?: false
                "+" -> when {
                    left is String || right is String -> limited(stringify(left) + stringify(right), expr)
                    left is Double && right is Double -> finite(left + right)
                    else -> null
                }
                else -> arithmetic(expr.operator, left, right)
            }
        }

        private fun compare(left: Any?, right: Any?): Int? = when {
            left is Double && right is Double -> {
                val l = left.toDouble()
                val r = right.toDouble()
                when {
                    l < r -> -1
                    l > r -> 1
                    else -> 0
                }
            }
            left is String && right is String -> left.compareTo(right)
            else -> null
        }

        private fun arithmetic(operator: String, left: Any?, right: Any?): Any? {
            if (left !is Double || right !is Double) return null
            return when (operator) {
                "-" -> finite(left - right)
                "*" -> finite(left * right)
                "/" -> if (right == 0.0) null else finite(left / right)
                "%" -> if (right == 0.0) null else finite(left % right)
                else -> null
            }
        }

        private fun call(expr: WidgetExpr.Call): Any? {
            if (expr.function == "if") {
                return if (truthy(eval(expr.args[0]))) eval(expr.args[1]) else eval(expr.args[2])
            }
            val args = expr.args.map(::eval)
            val first = args.firstOrNull()
            return when (expr.function) {
                "round" -> decimals(args.getOrNull(1))?.let { d -> (first as? Double)?.let { scaled(it, d).toDouble() } }
                "floor" -> (first as? Double)?.let { floor(it) }
                "ceil" -> (first as? Double)?.let { ceil(it) }
                "abs" -> (first as? Double)?.let { abs(it) }
                "min" -> numbers(spread(args))?.minOrNull()
                "max" -> numbers(spread(args))?.maxOrNull()
                "clamp" -> {
                    val (x, low, high) = args
                    if (x is Double && low is Double && high is Double) maxOf(low, minOf(x, high)) else null
                }
                "sum" -> (first as? List<*>)?.let(::numbers)?.sum()
                "avg" -> (first as? List<*>)?.let(::numbers)?.takeIf { it.isNotEmpty() }?.average()
                "len" -> when (first) {
                    null -> 0.0
                    is String -> first.codePointCount(0, first.length).toDouble()
                    is List<*> -> first.size.toDouble()
                    is Map<*, *> -> first.size.toDouble()
                    else -> null
                }
                "str" -> limited(stringify(first), expr)
                "num" -> toNumber(first)
                "fixed" -> decimals(args.getOrNull(1))?.let { d -> (first as? Double)?.let { scaled(it, d).toPlainString() } }
                "format" -> if (first is Double) grouped(first) else limited(stringify(first), expr)
                "pct" -> decimals(args.getOrNull(1))?.let { d ->
                    (first as? Double)?.let { BigDecimal(it.toString()).movePointRight(2).setScale(d, RoundingMode.HALF_UP).toPlainString() + "%" }
                }
                "includes" -> when (first) {
                    is List<*> -> first.any { valueEquals(it, args[1]) }
                    is String -> args[1] != null && first.contains(stringify(args[1]))
                    else -> false
                }
                "join" -> (first as? List<*>)?.let { list ->
                    val separator = if (args.size > 1) stringify(args[1]) else ", "
                    limited(list.joinToString(separator) { stringify(it) }, expr)
                }
                "daysUntil" -> (first as? String)?.let(::parseDate)?.let { ChronoUnit.DAYS.between(today, it).toDouble() }
                "today" -> today.toString()
                else -> null
            }
        }

        private fun spread(args: List<Any?>): List<Any?> = (args.singleOrNull() as? List<*>) ?: args

        /** null 은 건너뛰고, 숫자가 아닌 값이 섞이면 null */
        private fun numbers(values: List<*>): List<Double>? {
            val result = ArrayList<Double>(values.size)
            for (value in values) {
                when (value) {
                    null -> continue
                    is Double -> result += value
                    else -> return null
                }
            }
            return result
        }

        private fun decimals(value: Any?): Int? = when (value) {
            null -> 0
            is Double -> value.takeIf { it == Math.rint(it) && it in 0.0..MAX_DECIMALS.toDouble() }?.toInt()
            else -> null
        }

        private fun scaled(value: Double, decimals: Int): BigDecimal =
            BigDecimal(value.toString()).setScale(decimals, RoundingMode.HALF_UP)

        private fun grouped(value: Double): String {
            val plain = BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            val unsigned = plain.removePrefix("-")
            val integer = unsigned.substringBefore('.').reversed().chunked(3).joinToString(",").reversed()
            val fraction = unsigned.substringAfter('.', "").let { if (it.isEmpty()) "" else ".$it" }
            val sign = if (plain.startsWith("-") && unsigned.any { it in '1'..'9' }) "-" else ""
            return sign + integer + fraction
        }

        private fun toNumber(value: Any?): Double? = when (value) {
            is Double -> value
            is Boolean -> if (value) 1.0 else 0.0
            is String -> value.trim().replace(",", "").takeIf { NUMBER_TEXT.matches(it) }?.toDouble()
            else -> null
        }

        private fun parseDate(text: String): LocalDate? = try {
            text.trim().takeIf { it.length >= 10 }?.let { LocalDate.parse(it.substring(0, 10)) }
        } catch (_: DateTimeParseException) {
            null
        }

        private fun finite(value: Double): Double? = value.takeIf { it.isFinite() }

        private fun limited(text: String, expr: WidgetExpr): String {
            if (text.length > MAX_STRING_LENGTH) {
                throw ExpressionException("결과 글이 너무 길어요 (최대 ${MAX_STRING_LENGTH}자)", expr.position)
            }
            return text
        }

        companion object {
            private val NUMBER_TEXT = Regex("""^-?\d+(\.\d+)?$""")
        }
    }
}

/** 오타 고치기 제안: 편집 거리가 가까운 후보부터 */
internal fun suggestSimilar(candidates: Iterable<String>, target: String, limit: Int = 3): List<String> {
    val needle = target.lowercase()
    val threshold = maxOf(2, needle.length / 3)
    return candidates.asSequence()
        .distinct()
        .map { it to levenshtein(it.lowercase(), needle) }
        .filter { (candidate, distance) -> distance <= threshold || (needle.length >= 3 && candidate.lowercase().contains(needle)) }
        .sortedBy { it.second }
        .take(limit)
        .map { it.first }
        .toList()
}

internal fun levenshtein(a: String, b: String): Int {
    if (a == b) return 0
    var previous = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val current = IntArray(b.length + 1)
        current[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
        }
        previous = current
    }
    return previous[b.length]
}
