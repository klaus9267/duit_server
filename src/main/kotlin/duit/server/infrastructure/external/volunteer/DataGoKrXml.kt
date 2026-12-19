package duit.server.infrastructure.external.volunteer

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.dataformat.xml.XmlMapper

/**
 * 공공데이터포털 XML 응답 읽기.
 *
 * - 1365 응답에는 XML 에 쓸 수 없는 제어문자(\x01 등)가 섞여 와 파싱 전에 지운다.
 * - 정상: `response/header/resultCode` = "00". 항목이 하나면 `item` 이 배열이 아니라 객체로 온다.
 * - 게이트웨이 오류: `OpenAPI_ServiceResponse/cmmMsgHeader/returnReasonCode` (22 = 일일 한도 초과).
 * - 1365 는 Content-Type 에 charset 이 없어(application/xml) 문자열로 받으면 ISO-8859-1 로 읽힌다.
 *   바이트로 받아 UTF-8 로 읽는다 (두 API 모두 XML 선언이 UTF-8 이다).
 */
object DataGoKrXml {
    private val xmlMapper = XmlMapper()
    private val INVALID_XML_CHARS = Regex("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f]")
    private val QUOTA_CODES = setOf("22")
    private const val SUCCESS = "00"

    fun parse(body: ByteArray): Page = parse(String(body, Charsets.UTF_8))

    fun parse(body: String): Page {
        val root = xmlMapper.readTree(INVALID_XML_CHARS.replace(body, " "))
        root.path("cmmMsgHeader").takeIf { !it.isMissingNode }?.let { header ->
            val code = header.path("returnReasonCode").asText()
            val message = header.path("returnAuthMsg").asText().ifBlank { header.path("errMsg").asText() }
            if (code in QUOTA_CODES || message.contains("LIMITED_NUMBER")) throw QuotaExceededException(message)
            throw IllegalStateException("공공데이터포털 오류: $code $message")
        }
        val header = root.path("header")
        val code = header.path("resultCode").asText()
        if (code in QUOTA_CODES) throw QuotaExceededException(header.path("resultMsg").asText())
        check(code == SUCCESS) { "공공데이터포털 응답 오류: $code ${header.path("resultMsg").asText()}" }

        val body = root.path("body")
        val itemNode = body.path("items").path("item")
        val items = when {
            itemNode.isArray -> itemNode.toList()
            itemNode.isObject -> listOf(itemNode)
            else -> emptyList()
        }.map(::flatten)
        return Page(totalCount = body.path("totalCount").asText().toIntOrNull(), items = items)
    }

    private fun flatten(node: JsonNode): Map<String, String> =
        node.fields().asSequence()
            .associate { (name, value) ->
                name to when {
                    value.isNull || value.isMissingNode -> ""
                    value.isValueNode -> value.asText().trim()
                    value.isObject && value.isEmpty -> ""
                    else -> value.toString().trim()
                }
            }

    data class Page(val totalCount: Int?, val items: List<Map<String, String>>)
}

/** 공급자가 일일 한도 초과라고 했다 */
class QuotaExceededException(message: String) : RuntimeException(message)
