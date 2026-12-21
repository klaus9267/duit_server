package duit.server.domain.assistant.script

import com.fasterxml.jackson.core.JacksonException
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.roastedroot.quickjs4j.core.JsonCodec

/** 호스트 함수가 JS 에 그대로 넘길 JSON. [ScriptJsonCodec] 이 다시 감싸지 않는다 */
internal class RawJson(val json: String)

/**
 * 엔진과 호스트 함수 사이의 인자·반환값을 바꾼다. 스크립트 쪽 인자는 모두 문자열이라 Jackson 하나로 충분하다
 * (quickjs4j 의 ServiceLoader 코덱 탐색을 쓰지 않는다).
 */
internal object ScriptJsonCodec : JsonCodec {

    private val mapper = ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)

    override fun toJson(value: Any?, type: Class<*>): String =
        (value as? RawJson)?.json ?: mapper.writeValueAsString(value)

    override fun fromJsonArray(json: String, types: List<Class<*>>): List<Any?> {
        val values = mapper.readTree(json)
        return types.mapIndexed { index, type ->
            values.get(index)?.takeUnless { it.isNull }?.let { mapper.treeToValue(it, type) }
        }
    }

    fun stringArray(values: List<String>): String = mapper.writeValueAsString(values)

    /** 호스트가 준 값을 검사해 `{ok:true, value}` 로 감싼다. JSON 이 아니면 null */
    fun success(valueJson: String): RawJson? {
        val value = try {
            mapper.readTree(valueJson)
        } catch (e: JacksonException) {
            null
        }
        return value?.takeUnless { it.isMissingNode }?.let {
            RawJson(mapper.writeValueAsString(mapper.createObjectNode().put("ok", true).set<JsonNode>("value", it)))
        }
    }

    fun failure(message: String): RawJson =
        RawJson(mapper.writeValueAsString(mapper.createObjectNode().put("ok", false).put("error", message)))
}
