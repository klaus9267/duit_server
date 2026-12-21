package duit.server.domain.assistant.ui

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

@DisplayName("위젯 표현식")
class WidgetExpressionsTest {

    private val today = LocalDate.of(2026, 12, 20)

    private fun eval(source: String, env: Map<String, Any?> = emptyMap()): Any? =
        WidgetExpressions.evaluate(WidgetExpressions.parse(source), env, today)

    private fun canonical(source: String): String = WidgetExpressions.format(WidgetExpressions.parse(source))

    @Nested
    @DisplayName("기준 사례 (expression-cases.json)")
    inner class Conformance {

        private val document: JsonNode = jacksonObjectMapper().readTree(
            requireNotNull(javaClass.getResourceAsStream("/assistant/expression-cases.json")) { "expression-cases.json 이 없어요" },
        )

        @Test
        fun `사례가 충분하고 모든 종류를 담는다`() {
            val cases = document.get("cases").toList()
            assertTrue(cases.size >= 60) { "사례 ${cases.size}개" }
            assertTrue(cases.any { it.has("result") && it.has("expr") })
            assertTrue(cases.any { it.path("error").asBoolean() && it.has("expr") })
            assertTrue(cases.any { it.has("canonical") })
            assertTrue(cases.any { it.has("identifiers") })
            assertTrue(cases.any { it.has("template") })
        }

        @TestFactory
        fun `서버 계산이 기준과 같다`(): List<DynamicTest> {
            val date = LocalDate.parse(document.get("today").asText())
            return document.get("cases").mapIndexed { index, case ->
                val label = case.get("expr")?.asText() ?: case.get("template").asText()
                DynamicTest.dynamicTest("#$index ${label.take(60)}") { check(case, date) }
            }
        }

        @Suppress("UNCHECKED_CAST")
        private fun check(case: JsonNode, date: LocalDate) {
            val env = WidgetExpressions.fromJson(case.get("env")) as? Map<String, Any?> ?: emptyMap()
            val error = case.path("error").asBoolean()
            case.get("template")?.asText()?.let { template ->
                if (error) {
                    assertThrows<ExpressionException> { WidgetExpressions.parseTemplate(template) }
                } else {
                    val parts = WidgetExpressions.parseTemplate(template)
                    assertEquals(case.get("result").asText(), WidgetExpressions.interpolate(parts, env, date))
                    val reparsed = WidgetExpressions.parseTemplate(WidgetExpressions.formatTemplate(parts))
                    assertEquals(case.get("result").asText(), WidgetExpressions.interpolate(reparsed, env, date))
                }
                return
            }
            val source = case.get("expr").asText()
            if (error) {
                assertThrows<ExpressionException> { WidgetExpressions.parse(source) }
                return
            }
            val expr = WidgetExpressions.parse(source)
            val formatted = WidgetExpressions.format(expr)
            assertEquals(formatted, WidgetExpressions.format(WidgetExpressions.parse(formatted)), "표준 표기는 다시 읽어도 같아야 해요")
            case.get("canonical")?.let { assertEquals(it.asText(), formatted) }
            case.get("identifiers")?.let { expected ->
                assertEquals(expected.map { it.asText() }.toSet(), WidgetExpressions.identifiers(expr))
            }
            if (case.has("result")) {
                val expected = WidgetExpressions.fromJson(case.get("result"))
                val actual = WidgetExpressions.evaluate(expr, env, date)
                assertTrue(WidgetExpressions.valueEquals(expected, actual)) { "$source → 기대 ${describe(expected)}, 실제 ${describe(actual)}" }
                val again = WidgetExpressions.evaluate(WidgetExpressions.parse(formatted), env, date)
                assertTrue(WidgetExpressions.valueEquals(expected, again)) { "표준 표기 $formatted → ${describe(again)}" }
            }
        }

        private fun describe(value: Any?): String = "${value?.javaClass?.simpleName ?: "null"}($value)"
    }

    @Nested
    @DisplayName("문법")
    inner class Syntax {

        @Test
        fun `오류 위치와 고칠 방법을 알려 준다`() {
            val assign = assertThrows<ExpressionException> { WidgetExpressions.parse("1 = 2") }
            assertEquals(2, assign.position)
            assertTrue(assign.message!!.contains("=="))

            assertTrue(assertThrows<ExpressionException> { WidgetExpressions.parse("x.toFixed(2)") }.message!!.contains("fixed("))
            assertTrue(assertThrows<ExpressionException> { WidgetExpressions.parse("rund(1)") }.message!!.contains("round()"))
            assertTrue(assertThrows<ExpressionException> { WidgetExpressions.parse("a & b") }.message!!.contains("&&"))
            assertTrue(assertThrows<ExpressionException> { WidgetExpressions.parse("round(1, 2, 3)") }.message!!.contains("1~2개"))
        }

        @Test
        fun `중첩은 32단계까지다`() {
            assertEquals(1.0, eval("(".repeat(31) + "1" + ")".repeat(31)))
            assertThrows<ExpressionException> { WidgetExpressions.parse("(".repeat(32) + "1" + ")".repeat(32)) }
            assertEquals(false, eval("!".repeat(31) + "true"))
            assertThrows<ExpressionException> { WidgetExpressions.parse("!".repeat(32) + "true") }
            assertThrows<ExpressionException> { WidgetExpressions.parse("[".repeat(40) + "]".repeat(40)) }
        }

        @Test
        fun `300자를 넘는 식은 받지 않는다`() {
            val exact = "11" + "+1".repeat(149)
            assertEquals(WidgetExpressions.MAX_SOURCE_LENGTH, exact.length)
            assertEquals(160.0, eval(exact))
            assertThrows<ExpressionException> { WidgetExpressions.parse("$exact+1") }
        }

        @Test
        fun `state·computed 앞말을 떼어 낸다`() {
            val (expr, changed) = WidgetExpressions.stripScopePrefix(WidgetExpressions.parse("state.score + computed.total * items.length"))
            assertTrue(changed)
            assertEquals("score + total * items.length", WidgetExpressions.format(expr))
            assertEquals(setOf("score", "total", "items"), WidgetExpressions.identifiers(expr))

            val (same, unchanged) = WidgetExpressions.stripScopePrefix(WidgetExpressions.parse("a.state"))
            assertFalse(unchanged)
            assertEquals("a.state", WidgetExpressions.format(same))
        }

        @Test
        fun `템플릿 오류는 ExpressionException 이고 interpolate 는 원문을 돌려준다`() {
            assertThrows<ExpressionException> { WidgetExpressions.parseTemplate("{{a}} {{ {{b}} }}") }
            assertEquals("점수 {{1 +}}", WidgetExpressions.interpolate("점수 {{1 +}}", emptyMap(), today))
            assertTrue(WidgetExpressions.hasExpressions("a {{b}}"))
            assertFalse(WidgetExpressions.hasExpressions("a {b}"))
        }
    }

    @Nested
    @DisplayName("계산")
    inner class Evaluation {

        @Test
        fun `계산이 10,000단계를 넘으면 멈춘다`() {
            val wide = WidgetExpr.ListLiteral(List(WidgetExpressions.MAX_STEPS) { WidgetExpr.Literal(1.0, 0) }, 0)
            val error = assertThrows<ExpressionException> { WidgetExpressions.evaluate(wide, emptyMap(), today) }
            assertTrue(error.message!!.contains("너무 길어요"))

            val fits = WidgetExpr.ListLiteral(List(WidgetExpressions.MAX_STEPS - 1) { WidgetExpr.Literal(1.0, 0) }, 0)
            assertEquals(WidgetExpressions.MAX_STEPS - 1, (WidgetExpressions.evaluate(fits, emptyMap(), today) as List<*>).size)
        }

        @Test
        fun `결과 글이 10,000자를 넘으면 멈추고 템플릿 칸은 빈 글이 된다`() {
            val env = mapOf("words" to List(2_000) { "abcdef" })
            assertThrows<ExpressionException> { eval("join(words, '')", env) }
            assertThrows<ExpressionException> { eval("str(words)", env) }
            assertThrows<ExpressionException> { eval("join(words, '') + 'x'", env) }
            assertEquals("앞뒤", WidgetExpressions.interpolate("앞{{join(words, '')}}뒤", env, today))
            assertEquals(9_999.0, eval("len(join(words, ''))", mapOf("words" to List(1_111) { "abcdefghi" })))
        }

        @Test
        fun `JSON 값과 Kotlin 값을 같은 규칙으로 다룬다`() {
            val json = jacksonObjectMapper().readTree("""{"n": 3, "list": [1, "a", null], "nested": {"k": true}}""")
            val env = WidgetExpressions.fromJson(json) as Map<*, *>
            assertEquals(3.0, env["n"])
            assertTrue(WidgetExpressions.valueEquals(listOf(1, "a", null), env["list"]))
            assertTrue(WidgetExpressions.valueEquals(mapOf("k" to true), env["nested"]))
            assertFalse(WidgetExpressions.valueEquals(1, "1"))
            assertEquals(4.0, eval("n + 1", mapOf("n" to 3)))
            assertEquals(4.0, eval("n + 1", mapOf("n" to 3L)))
        }

        @Test
        fun `화면 글로 바꾸는 규칙`() {
            assertEquals("", WidgetExpressions.stringify(null))
            assertEquals("3", WidgetExpressions.stringify(3.0))
            assertEquals("0.1", WidgetExpressions.stringify(0.1))
            assertEquals("100000000000000000000", WidgetExpressions.stringify(1e20))
            assertEquals("1, a", WidgetExpressions.stringify(listOf(1.0, "a")))
            assertEquals("", WidgetExpressions.stringify(Double.NaN))
            assertFalse(WidgetExpressions.truthy(Double.NaN))
            assertTrue(WidgetExpressions.truthy(mapOf<String, Any>()))
        }

        @Test
        fun `오늘 날짜는 서울 기준으로 넣을 수 있다`() {
            assertEquals("2026-12-20", eval("today()"))
            assertEquals(5.0, eval("daysUntil(deadline)", mapOf("deadline" to "2026-12-25T23:59")))
        }
    }

    @Test
    fun `비슷한 이름을 찾아 준다`() {
        assertEquals(listOf("score"), suggestSimilar(listOf("score", "total", "items"), "socre"))
        assertEquals(listOf("total"), suggestSimilar(listOf("score", "total"), "Totl"))
        assertTrue(suggestSimilar(listOf("score"), "zzzzzz").isEmpty())
        assertEquals(3, levenshtein("kitten", "sitting"))
    }
}
