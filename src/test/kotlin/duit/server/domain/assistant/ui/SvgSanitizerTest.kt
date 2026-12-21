package duit.server.domain.assistant.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("SVG 정리기")
class SvgSanitizerTest {

    private val beaker = """
        <svg viewBox="0 0 200 240" width="200" height="240">
          <defs>
            <linearGradient id="liquid" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0" stop-color="@primary"/>
              <stop offset="1" stop-color="#1D4ED8" stop-opacity="0.8"/>
            </linearGradient>
          </defs>
          <rect x="40" y="20" width="120" height="200" rx="8" fill="none" stroke="@muted" stroke-width="3"/>
          <rect x="43" y="{{217 - level * 1.9}}" width="114" height="{{state.level * 1.9}}" fill="url(#liquid)"/>
          <text x="100" y="235" text-anchor="middle" fill="@text" font-size="14">원액 {{fmt}} mL &amp; 물</text>
        </svg>
    """.trimIndent()

    private fun clean(svg: String): String {
        val result = SvgSanitizer.sanitize(svg)
        assertTrue(result.errors.isEmpty()) { "오류: ${result.errors}" }
        return requireNotNull(result.svg) { "오류: ${result.errors}" }
    }

    private fun errorsOf(svg: String): List<String> {
        val result = SvgSanitizer.sanitize(svg)
        assertNull(result.svg)
        assertTrue(result.errors.isNotEmpty()) { "오류가 있어야 해요: ${result.svg}" }
        return result.errors
    }

    private fun svg(body: String, attributes: String = "viewBox=\"0 0 100 100\""): String = "<svg $attributes>$body</svg>"

    @Nested
    @DisplayName("허용하는 그림")
    inner class Allowed {

        @Test
        fun `식과 색 토큰을 담은 그림을 표준 표기로 다시 쓴다`() {
            val result = SvgSanitizer.sanitize(beaker)
            assertTrue(result.errors.isEmpty()) { result.errors.toString() }
            val svg = requireNotNull(result.svg) { "오류: ${result.errors}" }

            assertTrue(svg.startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 240\">")) { svg }
            assertTrue(svg.contains("y=\"{{217 - level * 1.9}}\""))
            assertTrue(svg.contains("height=\"{{level * 1.9}}\""))
            assertTrue(svg.contains("fill=\"url(#liquid)\""))
            assertTrue(svg.contains("stop-color=\"@primary\""))
            assertTrue(svg.contains(">원액 {{fmt}} mL &amp; 물</text>"))
            assertEquals(setOf("level", "fmt"), result.expressions.flatMap { WidgetExpressions.identifiers(it) }.toSet())
            assertTrue(result.warnings.any { it.contains("state.이름") })
        }

        @Test
        fun `정리한 결과를 다시 정리해도 그대로다`() {
            val once = clean(beaker)
            val twice = SvgSanitizer.sanitize(once)
            assertEquals(once, twice.svg)
            assertTrue(twice.warnings.isEmpty()) { twice.warnings.toString() }
        }

        @Test
        fun `식 속 비교 기호는 XML 이스케이프해 둔다`() {
            val svg = clean(svg("<circle cx=\"50\" cy=\"50\" r=\"10\" opacity=\"{{level &lt; 50 ? 0.5 : 1}}\"/>"))
            assertTrue(svg.contains("opacity=\"{{level &lt; 50 ? 0.5 : 1}}\"")) { svg }
            assertEquals(svg, SvgSanitizer.sanitize(svg).svg)
        }

        @Test
        fun `style 속성은 허용된 속성으로 풀어 쓰고 나머지는 뺀다`() {
            val result = SvgSanitizer.sanitize(svg("<rect width=\"5\" height=\"5\" style=\"fill: #f00; stroke-width: 2; font-family: Arial; position: absolute\"/>"))
            val svg = requireNotNull(result.svg) { "오류: ${result.errors}" }
            assertTrue(svg.contains("fill=\"#f00\""))
            assertTrue(svg.contains("stroke-width=\"2\""))
            assertFalse(svg.contains("style"))
            assertFalse(svg.contains("Arial"))
            assertTrue(result.warnings.any { it.contains("style:position") }) { result.warnings.toString() }
        }

        @Test
        fun `모르는 요소는 자식째 빼고 경고한다`() {
            val result = SvgSanitizer.sanitize(svg("<blink><rect width=\"1\" height=\"1\"/></blink><image href=\"#a\"/><circle r=\"3\"/>"))
            val svg = requireNotNull(result.svg) { "오류: ${result.errors}" }
            assertFalse(svg.contains("blink"))
            assertFalse(svg.contains("image"))
            assertFalse(svg.contains("rect"))
            assertTrue(svg.contains("<circle r=\"3\"/>"))
            assertTrue(result.warnings.any { it.contains("<blink>") && it.contains("<image>") }) { result.warnings.toString() }
        }

        @Test
        fun `viewBox 가 없으면 width·height 로 만든다`() {
            val result = SvgSanitizer.sanitize(svg("<circle r=\"3\"/>", "width=\"320px\" height=\"200\""))
            assertTrue(requireNotNull(result.svg) { "오류: ${result.errors}" }.startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 320 200\">"))
            assertTrue(result.warnings.any { it.contains("viewBox") })
        }

        @Test
        fun `색이 아닌 색 값과 모르는 색 토큰은 빼고 비슷한 토큰을 알려 준다`() {
            val result = SvgSanitizer.sanitize(svg("<rect width=\"1\" height=\"1\" fill=\"@primery\" stroke=\"12px\"/>"))
            val svg = requireNotNull(result.svg) { "오류: ${result.errors}" }
            assertFalse(svg.contains("fill="))
            assertFalse(svg.contains("stroke="))
            assertTrue(result.warnings.any { it.contains("@primery") && it.contains("@primary") }) { result.warnings.toString() }
        }

        @Test
        fun `xlink href 를 쓰면 xlink 이름공간을 붙인다`() {
            val svg = clean(
                svg(
                    "<defs><circle id=\"dot\" r=\"2\"/></defs><use xlink:href=\"#dot\" x=\"10\"/>",
                    "xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" viewBox=\"0 0 10 10\"",
                ),
            )
            assertTrue(svg.contains("xmlns:xlink=\"http://www.w3.org/1999/xlink\""))
            assertTrue(svg.contains("<use xlink:href=\"#dot\" x=\"10\"/>") || svg.contains("<use x=\"10\" xlink:href=\"#dot\"/>")) { svg }
        }

        @Test
        fun `svg 접두어를 붙인 요소도 읽는다`() {
            val svg = clean("<svg:svg xmlns:svg=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 4 4\"><svg:rect width=\"4\" height=\"4\"/></svg:svg>")
            assertTrue(svg.contains("<rect height=\"4\" width=\"4\"/>") || svg.contains("<rect width=\"4\" height=\"4\"/>")) { svg }
        }
    }

    @Nested
    @DisplayName("막는 그림")
    inner class Rejected {

        @Test
        fun `script·foreignObject 는 어디에 있어도 오류다`() {
            assertTrue(errorsOf(svg("<script>alert(1)</script>")).any { it.contains("<script>") })
            assertTrue(errorsOf(svg("<blink><script>alert(1)</script></blink>")).any { it.contains("<script>") })
            assertTrue(errorsOf(svg("<foreignObject><div>x</div></foreignObject>")).any { it.contains("foreignObject") })
        }

        @Test
        fun `이벤트 속성은 오류다`() {
            assertTrue(errorsOf(svg("<rect width=\"1\" height=\"1\" onclick=\"alert(1)\"/>")).any { it.contains("onclick") })
            assertTrue(errorsOf(svg("<blink onload=\"alert(1)\"/>")).any { it.contains("onload") })
        }

        @Test
        fun `문서 밖을 가리키는 주소는 오류다`() {
            assertTrue(errorsOf(svg("<use href=\"javascript:alert(1)\"/>")).any { it.contains("javascript:") })
            assertTrue(errorsOf(svg("<use href=\"https://evil.example/a.svg#x\"/>")).any { it.contains("#id") })
            assertTrue(errorsOf(svg("<use href=\"data:image/svg+xml;base64,PHN2Zz4=\"/>")).any { it.contains("data:") })
            assertTrue(errorsOf(svg("<rect width=\"1\" height=\"1\" fill=\"url(https://evil.example/x)\"/>")).any { it.contains("url(") })
            assertTrue(errorsOf(svg("<rect width=\"1\" height=\"1\" clip-path=\"url (https://evil.example/x)\"/>")).isNotEmpty())
            assertTrue(errorsOf(svg("<rect width=\"1\" height=\"1\" clip-path=\"\\75 rl(https://evil.example/x)\"/>")).isNotEmpty())
            assertTrue(errorsOf(svg("<rect width=\"1\" height=\"1\" style=\"fill: url('https://evil.example/x')\"/>")).isNotEmpty())
            assertTrue(errorsOf(svg("<rect width=\"1\" height=\"1\" transform=\"expression(alert(1))\"/>")).isNotEmpty())
        }

        @Test
        fun `DOCTYPE·ENTITY 는 오류다`() {
            errorsOf("<!DOCTYPE svg [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><svg viewBox=\"0 0 1 1\"><text>&x;</text></svg>")
            errorsOf("<?xml version=\"1.0\"?><!doctype svg><svg viewBox=\"0 0 1 1\"/>")
        }

        @Test
        fun `참조 속성에는 식을 쓸 수 없다`() {
            assertTrue(errorsOf(svg("<rect id=\"{{name}}\" width=\"1\" height=\"1\"/>")).any { it.contains("'id'") })
            assertTrue(errorsOf(svg("<use href=\"{{target}}\"/>")).any { it.contains("href") })
            assertTrue(errorsOf(svg("<circle r=\"1\"/>", "viewBox=\"0 0 {{w}} 10\"")).any { it.contains("viewBox") })
        }

        @Test
        fun `식 문법 오류와 닫히지 않은 중괄호는 오류다`() {
            assertTrue(errorsOf(svg("<text>{{1 +}}</text>")).any { it.contains("{{1 +}}") })
            assertTrue(errorsOf(svg("<text>{{level</text>")).any { it.contains("}}") })
        }

        @Test
        fun `viewBox 가 없거나 잘못되면 오류다`() {
            assertTrue(errorsOf("<svg><circle r=\"1\"/></svg>").any { it.contains("viewBox") })
            assertTrue(errorsOf(svg("<circle r=\"1\"/>", "width=\"100%\" height=\"100%\"")).any { it.contains("viewBox") })
            assertTrue(errorsOf(svg("<circle r=\"1\"/>", "viewBox=\"0 0 0 10\"")).any { it.contains("viewBox") })
            assertTrue(errorsOf(svg("<circle r=\"1\"/>", "viewBox=\"0 0 10\"")).any { it.contains("viewBox") })
        }

        @Test
        fun `맨 바깥이 svg 가 아니거나 XML 이 깨지면 오류다`() {
            assertTrue(errorsOf("<g><circle r=\"1\"/></g>").any { it.contains("<svg>") })
            errorsOf("<svg viewBox=\"0 0 1 1\"><circle></svg>")
            errorsOf("   ")
        }

        @Test
        fun `크기·요소 수·use 한도를 넘으면 오류다`() {
            val big = svg("<desc>${"가".repeat(9_000)}</desc>")
            assertTrue(errorsOf(big).any { it.contains("KB") })

            val many = svg("<circle r=\"1\"/>".repeat(SvgSanitizer.MAX_ELEMENTS))
            assertTrue(errorsOf(many).any { it.contains("요소가 너무 많아요") })
            clean(svg("<circle r=\"1\"/>".repeat(SvgSanitizer.MAX_ELEMENTS - 1)))

            val uses = svg("<defs><circle id=\"d\" r=\"1\"/></defs>" + "<use href=\"#d\"/>".repeat(21))
            assertTrue(errorsOf(uses).any { it.contains("<use>") })
        }

        @Test
        fun `use 가 가리키는 요소 안에 다시 use 가 있으면 오류다`() {
            val nested = svg("<defs><g id=\"a\"><use href=\"#b\"/></g><circle id=\"b\" r=\"1\"/></defs><use href=\"#a\"/>")
            assertTrue(errorsOf(nested).any { it.contains("<use>") })
            assertTrue(errorsOf(svg("<use id=\"self\" href=\"#self\"/>")).any { it.contains("<use>") })
            clean(svg("<defs><circle id=\"b\" r=\"1\"/></defs><use href=\"#b\"/><use href=\"#b\" x=\"3\"/>"))
        }

        @Test
        fun `자리표시 문자는 받지 않는다`() {
            errorsOf(svg("<text>\uE0000\uE001</text>"))
        }
    }
}
