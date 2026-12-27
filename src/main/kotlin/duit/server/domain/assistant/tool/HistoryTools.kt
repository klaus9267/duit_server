package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.entity.AssistantTurnStatus
import duit.server.domain.assistant.repository.AssistantTurnRepository
import duit.server.domain.assistant.service.TurnParts
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Component
import java.time.format.DateTimeFormatter

@Component
class SearchConversationTool(
    private val turnRepository: AssistantTurnRepository,
    private val objectMapper: ObjectMapper,
) : AssistantTool {
    override val name = "search_conversation"
    override val description = "이 사용자와 나눈 예전 대화에서 말을 찾는다. 요약에 없는 세부 내용(예전에 추천한 병원 이름 등)이 필요할 때. " +
        "근무표를 보고 한 답은 나오지 않는다"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj(
        "query" to JsonSchema.string("찾을 말 (2자 이상)", 50),
        "limit" to JsonSchema.integer("가져올 차례 수 (기본 3)", 1, 5),
        required = listOf("query"),
    )

    override fun status(args: ToolArgs) = "예전 대화를 찾아보고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val query = args.requiredString("query", 50).replace(Regex("[%_\\\\]"), " ").trim().lowercase()
        if (query.length < 2) throw ToolFailure("query 는 2자 이상이어야 합니다")
        val turns = turnRepository.searchOwned(
            context.scope.userId, "%$query%", AssistantTurnStatus.COMPLETED, PageRequest.of(0, args.int("limit", 3, 1..5)),
        )
        val items = turns.filter { it.id != context.turnId }.map { turn ->
            objectMapper.createObjectNode().apply {
                put("turnId", turn.id!!)
                turn.createdAt?.let { put("date", it.format(DATE)) }
                put("user", snippet(turn.userText, query))
                put("assistant", snippet(TurnParts.plainText(turn.partsJson, objectMapper), query))
            }
        }
        return ToolOutput(objectMapper.createObjectNode().apply {
            put("count", items.size)
            putArray("items").apply { items.forEach(::add) }
        })
    }

    private fun snippet(text: String, query: String): String {
        val at = text.lowercase().indexOf(query)
        if (text.length <= SNIPPET) return text
        val start = (if (at < 0) 0 else at - SNIPPET / 3).coerceIn(0, text.length - SNIPPET)
        return (if (start > 0) "…" else "") + text.substring(start, start + SNIPPET) + (if (start + SNIPPET < text.length) "…" else "")
    }

    companion object {
        private const val SNIPPET = 360
        private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    }
}
