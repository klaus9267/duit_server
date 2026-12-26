package duit.server.domain.assistant.ui

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import java.security.SecureRandom

/** 위젯 하나의 겉모양. 모델이 만든 위젯과 서버가 만든 위젯이 같은 모양으로 나간다 */
object WidgetDocument {
    const val VERSION = 1

    private const val ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789"
    private const val ID_LENGTH = 12
    private val factory = JsonNodeFactory.instance
    private val random = SecureRandom()

    fun of(
        title: String?,
        root: ObjectNode,
        state: ObjectNode = factory.objectNode(),
        computed: ObjectNode = factory.objectNode(),
        entities: ObjectNode = factory.objectNode(),
    ): ObjectNode = factory.objectNode().apply {
        put("v", VERSION)
        put("id", newId())
        title?.let { put("title", it) }
        set<JsonNode>("state", state)
        set<JsonNode>("computed", computed)
        set<JsonNode>("root", root)
        set<JsonNode>("entities", entities)
    }

    private fun newId(): String = "w_" + (1..ID_LENGTH).map { ID_CHARS[random.nextInt(ID_CHARS.length)] }.joinToString("")
}
