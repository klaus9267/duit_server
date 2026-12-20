package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.ui.EntityKind
import duit.server.domain.assistant.ui.EntityRef
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** 모델이 만든 도구 인자. 잘못된 값은 [ToolFailure] 로 알려 모델이 고쳐 다시 부르게 한다 */
class ToolArgs(val node: ObjectNode) {

    fun string(name: String, maxLength: Int = DEFAULT_MAX_STRING): String? =
        node.get(name)?.takeIf { it.isTextual || it.isNumber }?.asText()?.trim()?.takeIf(String::isNotEmpty)?.also {
            if (it.length > maxLength) throw ToolFailure("$name 은(는) ${maxLength}자 이하여야 합니다")
        }

    fun requiredString(name: String, maxLength: Int = DEFAULT_MAX_STRING): String =
        string(name, maxLength) ?: throw ToolFailure("$name 이(가) 필요합니다")

    fun int(name: String, default: Int, range: IntRange): Int {
        val value = node.get(name)?.takeUnless { it.isNull } ?: return default
        val number = when {
            value.isIntegralNumber -> value.asLong()
            value.isTextual -> value.asText().trim().toLongOrNull()
            else -> null
        } ?: throw ToolFailure("$name 은(는) 정수여야 합니다")
        if (number !in range.first..range.last) throw ToolFailure("$name 은(는) ${range.first}~${range.last} 사이여야 합니다")
        return number.toInt()
    }

    fun long(name: String): Long? {
        val value = node.get(name)?.takeUnless { it.isNull } ?: return null
        return when {
            value.isIntegralNumber -> value.asLong()
            value.isTextual -> value.asText().trim().let { raw -> raw.toLongOrNull() ?: EntityRef.parse(raw)?.id }
            else -> null
        }?.takeIf { it > 0 } ?: throw ToolFailure("$name 은(는) 양의 정수 ID 여야 합니다")
    }

    fun requiredLong(name: String): Long = long(name) ?: throw ToolFailure("$name 이(가) 필요합니다")

    fun bool(name: String): Boolean? = node.get(name)?.takeUnless { it.isNull }?.let {
        when {
            it.isBoolean -> it.asBoolean()
            it.isTextual && it.asText().lowercase() in setOf("true", "false") -> it.asText().lowercase() == "true"
            else -> throw ToolFailure("$name 은(는) true 또는 false 여야 합니다")
        }
    }

    fun date(name: String): LocalDate? = string(name, 10)?.let {
        try {
            LocalDate.parse(it)
        } catch (_: DateTimeParseException) {
            throw ToolFailure("$name 은(는) YYYY-MM-DD 형식이어야 합니다")
        }
    }

    fun strings(name: String, maxItems: Int, maxLength: Int = DEFAULT_MAX_STRING): List<String> {
        val value = node.get(name)?.takeUnless { it.isNull } ?: return emptyList()
        val items = if (value.isArray) value.toList() else listOf(value)
        if (items.size > maxItems) throw ToolFailure("$name 은(는) ${maxItems}개까지입니다")
        return items.mapNotNull { item ->
            item.takeIf { it.isTextual || it.isNumber }?.asText()?.trim()?.takeIf(String::isNotEmpty)?.also {
                if (it.length > maxLength) throw ToolFailure("$name 의 값은 ${maxLength}자 이하여야 합니다")
            }
        }.distinct()
    }

    inline fun <reified E : Enum<E>> enum(name: String): E? = string(name, ENUM_NAME_MAX)?.let { parseEnum<E>(name, it) }

    inline fun <reified E : Enum<E>> enums(name: String, maxItems: Int = 20): List<E> =
        strings(name, maxItems, ENUM_NAME_MAX).map { parseEnum<E>(name, it) }.distinct()

    inline fun <reified E : Enum<E>> parseEnum(name: String, raw: String): E =
        enumValues<E>().firstOrNull { it.name.equals(raw.replace('-', '_').replace(' ', '_'), ignoreCase = true) }
            ?: throw ToolFailure("$name 값 '$raw' 은(는) 쓸 수 없습니다. 가능한 값: ${enumValues<E>().joinToString { it.name }}")

    fun refs(name: String, maxItems: Int, kinds: Set<EntityKind> = EntityKind.entries.toSet()): List<EntityRef> =
        strings(name, maxItems, REF_MAX).map { raw ->
            val ref = EntityRef.parse(raw) ?: throw ToolFailure("$name 의 '$raw' 은(는) \"job:123\" 형식이어야 합니다")
            if (ref.kind !in kinds) throw ToolFailure("$name 에는 ${kinds.joinToString { it.code }} 만 쓸 수 있습니다")
            ref
        }.distinct()

    companion object {
        const val DEFAULT_MAX_STRING = 200
        const val ENUM_NAME_MAX = 40
        private const val REF_MAX = 30

        fun of(raw: String?): ToolArgs {
            if (raw.isNullOrBlank()) return ToolArgs(JsonNodeFactory.instance.objectNode())
            val parsed: JsonNode? = try {
                JSON.readTree(raw)
            } catch (e: Exception) {
                throw ToolFailure("인자가 올바른 JSON 이 아닙니다: ${e.message?.lineSequence()?.firstOrNull()?.take(120)}")
            }
            if (parsed == null || !parsed.isObject) throw ToolFailure("인자는 JSON 객체여야 합니다")
            return ToolArgs(parsed as ObjectNode)
        }

        private val JSON = com.fasterxml.jackson.databind.ObjectMapper()
    }
}
