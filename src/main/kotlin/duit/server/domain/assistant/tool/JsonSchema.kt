package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode

/** 도구 인자 JSON Schema 를 짧게 적는다 */
object JsonSchema {
    private val factory = JsonNodeFactory.instance

    fun obj(vararg properties: Pair<String, ObjectNode>, required: List<String> = emptyList()): ObjectNode =
        factory.objectNode().apply {
            put("type", "object")
            putObject("properties").apply { properties.forEach { (name, schema) -> set<ObjectNode>(name, schema) } }
            if (required.isNotEmpty()) putArray("required").apply { required.forEach(::add) }
            put("additionalProperties", false)
        }

    fun string(description: String, maxLength: Int? = null, enum: List<String>? = null): ObjectNode = factory.objectNode().apply {
        put("type", "string")
        put("description", description)
        maxLength?.let { put("maxLength", it) }
        enum?.let { values -> putArray("enum").apply { values.forEach(::add) } }
    }

    fun integer(description: String, minimum: Long? = null, maximum: Long? = null): ObjectNode = factory.objectNode().apply {
        put("type", "integer")
        put("description", description)
        minimum?.let { put("minimum", it) }
        maximum?.let { put("maximum", it) }
    }

    fun boolean(description: String): ObjectNode = factory.objectNode().apply {
        put("type", "boolean")
        put("description", description)
    }

    fun array(items: ObjectNode, description: String, maxItems: Int? = null): ObjectNode = factory.objectNode().apply {
        put("type", "array")
        put("description", description)
        set<ObjectNode>("items", items)
        maxItems?.let { put("maxItems", it) }
    }

    fun enumArray(values: List<String>, description: String, maxItems: Int? = null): ObjectNode =
        array(factory.objectNode().apply {
            put("type", "string")
            putArray("enum").apply { values.forEach(::add) }
        }, description, maxItems)

    /** 자유 형식 객체 (위젯 같은 큰 구조). 검증은 서버가 따로 한다 */
    fun anyObject(description: String): ObjectNode = factory.objectNode().apply {
        put("type", "object")
        put("description", description)
    }

    inline fun <reified E : Enum<E>> enumNames(): List<String> = enumValues<E>().map { it.name }
}
