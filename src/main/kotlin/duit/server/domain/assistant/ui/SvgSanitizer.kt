package duit.server.domain.assistant.ui

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import java.io.IOException
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

/**
 * LLM 이 쓴 SVG 를 허용 목록대로 다시 쓴다. 결과는 파싱한 트리를 새로 직렬화한 글이라 원문 조각이 그대로 나가지 않는다.
 *
 * - 오류: DOCTYPE·ENTITY, `<script>`·`<foreignObject>`, `on*` 이벤트 속성, `javascript:`·`data:`·`expression(`·`@import`·`<`·`\` 가 든 값,
 *   `url(#id)` 가 아닌 url(), `#id` 가 아닌 href, 24KB·요소 600개 초과, viewBox 없는 `<svg>`
 * - 경고 후 뺌: 허용 목록에 없는 요소·속성, 색이 아닌 색 값. `style` 속성은 허용된 속성으로 풀어 쓴다
 * - `{{식}}` 은 속성 값과 글자에 쓸 수 있다 (href·id·viewBox 같은 참조 속성 제외). 표준 표기로 다시 쓴다
 *
 * 클라이언트 약속: 결과 글에서 `{{…}}` 를 찾아 안쪽의 XML 엔티티(`&amp;` `&lt;` `&gt;` `&quot;` `&apos;`)를 풀어 계산하고,
 * 결과를 XML 이스케이프해 넣은 뒤 그린다. 속성 값 자리의 계산 결과에 `url(`·`:`·`\` 가 들어 있으면 그 속성은 빼고 그린다
 * (입력칸에 쓴 글이 외부 주소가 되지 않게). 색 토큰(`@primary` 등)은 앱 테마 색으로 바꾼다.
 */
object SvgSanitizer {
    const val MAX_BYTES = 24 * 1024
    const val MAX_ELEMENTS = 600
    private const val MAX_USES = 20
    private const val SVG_NAMESPACE = "http://www.w3.org/2000/svg"
    private const val XLINK_NAMESPACE = "http://www.w3.org/1999/xlink"
    private const val OPEN = '\uE000'
    private const val CLOSE = '\uE001'

    val COLOR_TOKENS: List<String> = listOf("@primary", "@text", "@muted", "@surface", "@success", "@warning", "@danger", "@accent")

    data class Result(
        /** 정리한 SVG. 오류가 있으면 null */
        val svg: String?,
        val errors: List<String>,
        val warnings: List<String>,
        /** 결과에 남은 `{{식}}` (이름 검사용) */
        val expressions: List<WidgetExpr>,
    )

    private val ELEMENTS = listOf(
        "svg", "g", "defs", "title", "desc", "rect", "circle", "ellipse", "line", "polyline", "polygon", "path",
        "text", "tspan", "linearGradient", "radialGradient", "stop", "clipPath", "marker", "use",
    ).associateBy { it.lowercase() }

    private val FORBIDDEN_ELEMENTS = setOf("script", "foreignobject")
    private val TEXT_ELEMENTS = setOf("text", "tspan", "title", "desc")

    private val ATTRIBUTES = listOf(
        "x", "y", "x1", "y1", "x2", "y2", "cx", "cy", "r", "rx", "ry", "fx", "fy", "fr", "width", "height", "d", "points",
        "dx", "dy", "pathLength", "refX", "refY", "markerWidth", "markerHeight", "markerUnits", "orient",
        "transform", "viewBox", "preserveAspectRatio",
        "fill", "fill-opacity", "fill-rule", "clip-rule", "stroke", "stroke-width", "stroke-opacity", "stroke-linecap",
        "stroke-linejoin", "stroke-dasharray", "stroke-dashoffset", "stroke-miterlimit", "opacity",
        "font-size", "font-weight", "font-style", "text-anchor", "dominant-baseline", "letter-spacing",
        "offset", "stop-color", "stop-opacity", "gradientUnits", "gradientTransform", "spreadMethod",
        "id", "clip-path", "clipPathUnits", "marker-start", "marker-mid", "marker-end", "href", "xlink:href",
    ).associateBy { it.lowercase() }

    /** 그림에 영향이 없어 경고 없이 빼는 속성 */
    private val QUIET_ATTRIBUTES = setOf("version", "baseprofile", "xml:space", "class", "font-family", "data-name", "enable-background", "role", "aria-label", "aria-hidden", "focusable")
    private val COLOR_ATTRIBUTES = setOf("fill", "stroke", "stop-color")
    private val REFERENCE_ATTRIBUTES = setOf("href", "xlink:href")
    private val STATIC_ATTRIBUTES = setOf("href", "xlink:href", "id", "clip-path", "marker-start", "marker-mid", "marker-end", "viewBox")
    private val DANGEROUS_VALUES = listOf("javascript:", "vbscript:", "data:", "expression(", "@import")
    private val COLOR_KEYWORDS = setOf("none", "transparent", "currentcolor")

    private val PLACEHOLDER = Regex("$OPEN(\\d+)$CLOSE")
    private val URL_FUNCTION = Regex("""(?i)url\(\s*(['"]?)(.*?)\1\s*\)""")
    private val URL_OPEN = Regex("""url\(""")
    private val LOCAL_REFERENCE = Regex("""^#[A-Za-z_][\w.:-]{0,63}$""")
    private val ID = Regex("""^[A-Za-z_][\w.:-]{0,63}$""")
    private val HEX_COLOR = Regex("""^#(?:[0-9a-fA-F]{3,4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$""")
    private val FUNCTIONAL_COLOR = Regex("""^(?:rgba?|hsla?)\(\s*[-+0-9.%\s,/a-z]*\)$""", RegexOption.IGNORE_CASE)
    private val NAMED_COLOR = Regex("""^[a-zA-Z]{3,24}$""")
    private val NUMBER = Regex("""^[-+]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][-+]?\d+)?$""")
    private val LENGTH = Regex("""^\s*+([-+]?(?:\d+(?:\.\d*)?|\.\d+))\s*+(?:px\s*+)?$""")
    private val WHITESPACE = Regex("""\s+""")

    fun sanitize(source: String): Result {
        val issues = Issues()
        val bytes = source.toByteArray(Charsets.UTF_8).size
        when {
            source.isBlank() -> return issues.fail("SVG 가 비어 있어요")
            bytes > MAX_BYTES -> return issues.fail("SVG 가 너무 커요 (${bytes / 1024}KB, 최대 ${MAX_BYTES / 1024}KB) — 도형 수를 줄이세요")
            source.indexOf(OPEN) >= 0 || source.indexOf(CLOSE) >= 0 -> return issues.fail("SVG 에 쓸 수 없는 문자가 있어요")
        }
        val lowered = source.lowercase()
        if ("<!doctype" in lowered || "<!entity" in lowered) return issues.fail("SVG 에 DOCTYPE·ENTITY 는 쓸 수 없어요")

        val expressions = mutableListOf<WidgetExpr>()
        val marked = extractExpressions(source, expressions, issues) ?: return issues.result(null, emptyList())
        val root = try {
            parse(marked.trim())
        } catch (e: SAXParseException) {
            return issues.fail("SVG 를 읽을 수 없어요 (${e.lineNumber}줄 ${e.columnNumber}칸): ${e.message}")
        } catch (e: SAXException) {
            return issues.fail("SVG 를 읽을 수 없어요: ${e.message}")
        } catch (e: IOException) {
            return issues.fail("SVG 를 읽을 수 없어요: ${e.message}")
        }
        if (!inspect(root, issues)) return issues.result(null, emptyList())
        val writer = Writer(expressions, issues)
        val svg = writer.write(root)
        return issues.result(svg, writer.usedExpressions())
    }

    /** `{{식}}` 을 XML 이 건드리지 않는 자리표시로 바꿔 두고, 식은 미리 검사한다 */
    private fun extractExpressions(source: String, out: MutableList<WidgetExpr>, issues: Issues): String? {
        val builder = StringBuilder(source.length)
        var index = 0
        var scoped = false
        while (true) {
            val open = source.indexOf("{{", index)
            if (open < 0) {
                builder.append(source, index, source.length)
                break
            }
            val close = source.indexOf("}}", open + 2)
            if (close < 0) {
                issues.error("SVG 의 '{{' 를 닫는 '}}' 가 없어요")
                return null
            }
            builder.append(source, index, open)
            val code = unescapeXml(source.substring(open + 2, close)).trim()
            try {
                val (expr, changed) = WidgetExpressions.stripScopePrefix(WidgetExpressions.parse(code))
                scoped = scoped || changed
                out += expr
                builder.append(OPEN).append(out.size - 1).append(CLOSE)
            } catch (e: ExpressionException) {
                issues.error("SVG 안의 식 {{$code}} — ${e.message}")
            }
            index = close + 2
        }
        if (scoped) issues.warn("SVG 의 'state.이름'·'computed.이름' 은 이름만 쓰세요 — 고쳐 뒀어요")
        return builder.toString()
    }

    private fun parse(xml: String): Element {
        val factory = DocumentBuilderFactory.newDefaultInstance()
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        } catch (e: ParserConfigurationException) {
            throw IllegalStateException("안전한 XML 파서를 만들 수 없어요", e)
        }
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
        factory.isXIncludeAware = false
        factory.isExpandEntityReferences = false
        factory.isNamespaceAware = false
        factory.isValidating = false
        factory.isCoalescing = true
        factory.isIgnoringComments = true
        val builder = factory.newDocumentBuilder()
        builder.setErrorHandler(StrictErrorHandler)
        builder.setEntityResolver { _, _ -> throw SAXException("외부 엔티티는 쓸 수 없어요") }
        return builder.parse(InputSource(StringReader(xml))).documentElement
    }

    /** 요소 전체를 한 번 훑어 위험한 것과 한도를 먼저 본다 (뺄 요소 안에 숨어 있어도 오류로 알린다) */
    private fun inspect(root: Element, issues: Issues): Boolean {
        val descendants = root.getElementsByTagName("*")
        val elements = listOf(root) + (0 until descendants.length).map { descendants.item(it) as Element }
        if (elements.size > MAX_ELEMENTS) {
            issues.error("SVG 요소가 너무 많아요 (${elements.size}개, 최대 ${MAX_ELEMENTS}개)")
            return false
        }
        val byId = HashMap<String, Element>()
        for (element in elements) {
            if (localName(element) in FORBIDDEN_ELEMENTS) issues.error("SVG 에 <${element.tagName}> 는 쓸 수 없어요")
            val attributes = element.attributes
            for (i in 0 until attributes.length) {
                val name = attributes.item(i).nodeName
                if (name.lowercase().startsWith("on")) issues.error("SVG 에 이벤트 속성 '$name' 은 쓸 수 없어요")
            }
            element.getAttribute("id").takeIf { it.isNotEmpty() }?.let { byId[it] = element }
        }
        val uses = elements.filter { localName(it) == "use" }
        if (uses.size > MAX_USES) issues.error("SVG 의 <use> 는 ${MAX_USES}개까지예요 (지금 ${uses.size}개)")
        uses.forEach { use ->
            val target = byId[referenceOf(use).removePrefix("#")]
            if (target != null && (localName(target) == "use" || containsUse(target))) {
                issues.error("<use> 가 가리키는 요소 안에 또 <use> 가 있으면 안 돼요")
            }
        }
        return issues.errors.isEmpty()
    }

    private fun containsUse(element: Element): Boolean {
        val descendants = element.getElementsByTagName("*")
        return (0 until descendants.length).any { localName(descendants.item(it) as Element) == "use" }
    }

    private fun referenceOf(element: Element): String =
        element.getAttribute("href").ifEmpty { element.getAttribute("xlink:href") }.trim()

    private fun localName(element: Element): String = element.tagName.substringAfterLast(':').lowercase()

    private class Writer(private val expressions: List<WidgetExpr>, private val issues: Issues) {
        private val used = sortedSetOf<Int>()
        private val droppedElements = sortedSetOf<String>()
        private val droppedAttributes = sortedSetOf<String>()
        private var usesXlink = false

        fun usedExpressions(): List<WidgetExpr> = used.map { expressions[it] }

        fun write(root: Element): String? {
            if (canonicalName(root) != "svg") {
                issues.error("SVG 의 맨 바깥 요소는 <svg> 여야 해요 (받은 요소 <${root.tagName}>)")
                return null
            }
            val markup = element(root, isRoot = true)
            if (droppedElements.isNotEmpty()) {
                issues.warn("SVG 에서 쓸 수 없는 요소 ${droppedElements.joinToString { "<$it>" }} 를 뺐어요")
            }
            if (droppedAttributes.isNotEmpty()) {
                issues.warn("SVG 에서 쓸 수 없는 속성 ${droppedAttributes.joinToString()} 을 뺐어요")
            }
            return markup
        }

        private fun canonicalName(element: Element): String? {
            val name = element.tagName
            val local = if (name.startsWith("svg:")) name.removePrefix("svg:") else name
            return ELEMENTS[local.lowercase()]
        }

        private fun element(element: Element, isRoot: Boolean): String? {
            val name = canonicalName(element)
            if (name == null) {
                if (localName(element) !in FORBIDDEN_ELEMENTS) droppedElements += element.tagName
                return null
            }
            val attributes = attributes(element)
            val children = StringBuilder()
            val nodes = element.childNodes
            for (i in 0 until nodes.length) {
                val child = nodes.item(i)
                when (child.nodeType) {
                    Node.ELEMENT_NODE -> element(child as Element, isRoot = false)?.let { children.append(it) }
                    Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                        if (name in TEXT_ELEMENTS) children.append(escapeText(restore(child.nodeValue.replace(WHITESPACE, " "))))
                    }
                }
            }
            if (isRoot) rootAttributes(attributes)
            return buildString {
                append('<').append(name)
                if (isRoot) {
                    append(" xmlns=\"").append(SVG_NAMESPACE).append('"')
                    if (usesXlink) append(" xmlns:xlink=\"").append(XLINK_NAMESPACE).append('"')
                }
                attributes.forEach { (key, value) -> append(' ').append(key).append("=\"").append(escapeAttribute(value)).append('"') }
                if (children.isEmpty()) append("/>") else append('>').append(children).append("</").append(name).append('>')
            }
        }

        private fun attributes(element: Element): LinkedHashMap<String, String> {
            val result = LinkedHashMap<String, String>()
            val styles = mutableListOf<Pair<String, String>>()
            val list = element.attributes
            for (i in 0 until list.length) {
                val attribute = list.item(i)
                val rawName = attribute.nodeName
                val lower = rawName.lowercase()
                when {
                    lower.startsWith("on") -> Unit
                    lower == "style" -> styles += parseStyle(attribute.nodeValue)
                    lower == "xmlns" || lower.startsWith("xmlns:") || lower in QUIET_ATTRIBUTES -> Unit
                    else -> {
                        val name = ATTRIBUTES[lower]
                        if (name == null) {
                            droppedAttributes += rawName
                        } else {
                            value(name, attribute.nodeValue)?.let { result[name] = it }
                        }
                    }
                }
            }
            for ((property, raw) in styles) {
                val name = ATTRIBUTES[property.lowercase()]
                if (name == null || name in STATIC_ATTRIBUTES) {
                    if (property.lowercase() !in QUIET_ATTRIBUTES) droppedAttributes += "style:$property"
                } else if (name !in result) {
                    value(name, raw)?.let { result[name] = it }
                }
            }
            return result
        }

        private fun parseStyle(style: String): List<Pair<String, String>> = style.split(';').mapNotNull { declaration ->
            val property = declaration.substringBefore(':', "").trim()
            val value = declaration.substringAfter(':', "").trim()
            if (property.isEmpty() || value.isEmpty()) null else property to value
        }

        private fun value(name: String, raw: String): String? {
            val hasExpression = PLACEHOLDER.containsMatchIn(raw)
            if (hasExpression && name in STATIC_ATTRIBUTES) {
                issues.error("SVG 속성 '$name' 에는 {{ }} 를 쓸 수 없어요")
                return null
            }
            val plain = PLACEHOLDER.replace(raw, " ").trim()
            val compact = plain.lowercase().filterNot { it.isWhitespace() }
            DANGEROUS_VALUES.firstOrNull { it in compact }?.let {
                issues.error("SVG 속성 '$name' 에 '$it' 는 쓸 수 없어요")
                return null
            }
            if ('<' in plain || '\\' in plain) {
                issues.error("SVG 속성 '$name' 값에 '<'·'\\' 는 쓸 수 없어요")
                return null
            }
            if ("url(" in compact) {
                val urls = URL_FUNCTION.findAll(plain).toList()
                val opened = URL_OPEN.findAll(compact).count()
                if (urls.size != opened || urls.any { !LOCAL_REFERENCE.matches(it.groupValues[2].trim()) }) {
                    issues.error("SVG 속성 '$name' 에 외부 url(...) 은 쓸 수 없어요 — url(#id) 로 문서 안만 가리키세요")
                    return null
                }
            }
            if (name in REFERENCE_ATTRIBUTES) {
                if (!LOCAL_REFERENCE.matches(plain)) {
                    issues.error("SVG 의 $name 은 '#id' 처럼 문서 안만 가리킬 수 있어요 (받은 값 '${plain.take(60)}')")
                    return null
                }
                if (name == "xlink:href") usesXlink = true
            }
            if (name == "id" && !ID.matches(plain)) {
                droppedAttributes += "id=\"${plain.take(20)}\""
                return null
            }
            if (name in COLOR_ATTRIBUTES && !hasExpression && !isColor(plain)) {
                if (plain.startsWith("@")) {
                    val hint = suggestSimilar(COLOR_TOKENS, plain, 1).firstOrNull()?.let { " — 혹시 $it?" } ?: ""
                    issues.warn("모르는 색 토큰 '$plain' 은 뺐어요$hint (쓸 수 있는 토큰: ${COLOR_TOKENS.joinToString()})")
                } else {
                    issues.warn("SVG 의 $name 값 '${plain.take(40)}' 은 색이 아니라 뺐어요")
                }
                return null
            }
            return restore(raw.trim())
        }

        private fun isColor(value: String): Boolean =
            value.lowercase() in COLOR_KEYWORDS ||
                value in COLOR_TOKENS ||
                HEX_COLOR.matches(value) ||
                FUNCTIONAL_COLOR.matches(value) ||
                NAMED_COLOR.matches(value) ||
                URL_FUNCTION.matches(value)

        private fun rootAttributes(attributes: LinkedHashMap<String, String>) {
            val width = attributes.remove("width")?.let(::length)
            val height = attributes.remove("height")?.let(::length)
            val viewBox = attributes["viewBox"]
            if (viewBox == null) {
                if (width != null && height != null && width > 0 && height > 0) {
                    attributes["viewBox"] = "0 0 ${WidgetExpressions.formatNumber(width)} ${WidgetExpressions.formatNumber(height)}"
                    issues.warn("<svg> 에 viewBox 가 없어 width·height 로 만들었어요 — viewBox 를 직접 쓰세요")
                } else {
                    issues.error("<svg> 에 viewBox 가 필요해요 (예: viewBox=\"0 0 320 200\")")
                }
                return
            }
            val parts = viewBox.trim().split(Regex("""[\s,]+"""))
            val valid = parts.size == 4 && parts.all { NUMBER.matches(it) } && parts[2].toDouble() > 0 && parts[3].toDouble() > 0
            if (!valid) issues.error("<svg> 의 viewBox '$viewBox' 가 잘못됐어요 — 'x y 너비 높이' 숫자 4개로 쓰세요")
        }

        private fun length(value: String): Double? = LENGTH.matchEntire(value)?.groupValues?.get(1)?.toDoubleOrNull()

        private fun restore(text: String): String = PLACEHOLDER.replace(text) { match ->
            val index = match.groupValues[1].toInt()
            used += index
            "{{" + WidgetExpressions.format(expressions[index]) + "}}"
        }
    }

    private class Issues {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        fun error(message: String) {
            if (message !in errors) errors += message
        }

        fun warn(message: String) {
            if (message !in warnings) warnings += message
        }

        fun fail(message: String): Result {
            error(message)
            return result(null, emptyList())
        }

        fun result(svg: String?, expressions: List<WidgetExpr>): Result =
            Result(svg?.takeIf { errors.isEmpty() }, errors.toList(), warnings.toList(), expressions)
    }

    private object StrictErrorHandler : ErrorHandler {
        override fun warning(exception: SAXParseException) = Unit

        override fun error(exception: SAXParseException) {
            throw exception
        }

        override fun fatalError(exception: SAXParseException) {
            throw exception
        }
    }

    private fun escapeAttribute(value: String): String = buildString(value.length) {
        value.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\n', '\r', '\t' -> append(' ')
                else -> append(c)
            }
        }
    }

    private fun escapeText(value: String): String = buildString(value.length) {
        value.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                else -> append(c)
            }
        }
    }

    private fun unescapeXml(value: String): String = value
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}
