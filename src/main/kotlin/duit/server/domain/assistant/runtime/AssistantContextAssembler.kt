package duit.server.domain.assistant.runtime

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.assistant.dto.AssistantScreenContext
import duit.server.domain.assistant.entity.AssistantMemory
import duit.server.domain.assistant.entity.AssistantTurn
import duit.server.domain.assistant.prompt.AssistantPrompts
import duit.server.domain.assistant.repository.AssistantMemoryRepository
import duit.server.domain.assistant.repository.AssistantThreadRepository
import duit.server.domain.assistant.repository.AssistantTurnRepository
import duit.server.domain.assistant.service.TokenEstimator
import duit.server.domain.assistant.tool.AssistantToolRegistry
import duit.server.infrastructure.external.llm.ChatMessage
import duit.server.infrastructure.external.llm.ChatRole
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime

/**
 * 모델에게 보낼 대화를 만든다: [시스템 프롬프트 + 사용자 문맥(기억·요약)] + 아직 접히지 않은 지난 차례 + 이번 질문.
 *
 * 앞부분이 매번 같아야 공급자 캐시가 맞는다: 시스템 프롬프트는 모두에게 같고, 지난 차례는 저장된 메시지와 저장된 시각·화면으로 똑같이 다시 만든다.
 * 지난 차례의 생각(reasoning)은 기본으로 빼고 보낸다 (모델이 새 질문에서는 쓰지 않는다). 이번 차례의 생각은 도구 호출 사이에 그대로 돌려준다.
 */
@Component
class AssistantContextAssembler(
    private val prompts: AssistantPrompts,
    private val registry: AssistantToolRegistry,
    private val threadRepository: AssistantThreadRepository,
    private val turnRepository: AssistantTurnRepository,
    private val memoryRepository: AssistantMemoryRepository,
    private val tokenEstimator: TokenEstimator,
    private val objectMapper: ObjectMapper,
    private val transactionTemplate: TransactionTemplate,
) {
    data class Conversation(
        val system: ChatMessage,
        val history: List<ChatMessage>,
        val systemTokens: Int,
        val historyTokens: Int,
        val toolTokens: Int,
        val summaryThroughTurnId: Long,
        val memoryEnabled: Boolean,
        val retainedTurns: Int,
    ) {
        /** 이번 질문 전까지의 프롬프트 토큰 추정치 (도구 정의 포함) */
        val tokens: Int get() = systemTokens + historyTokens + toolTokens

        val messages: List<ChatMessage> get() = listOf(system) + history
    }

    fun load(userId: Long, currentTurnId: Long, includePastReasoning: Boolean): Conversation {
        val loaded = transactionTemplate.execute {
            val thread = threadRepository.findByUserId(userId)
            val through = thread?.summaryThroughTurnId ?: 0
            val memoryEnabled = thread?.memoryEnabled ?: true
            val ids = turnRepository.findSizesAfter(userId, through)
                .filter { it.id != currentTurnId && it.status.isFinished && it.tokenEstimate > 0 }
                .map { it.id }
            Loaded(
                summary = thread?.summary,
                through = through,
                memoryEnabled = memoryEnabled,
                memories = if (memoryEnabled) memoryRepository.findAllOwned(userId) else emptyList(),
                turns = ids.chunked(IN_CLAUSE_CHUNK).flatMap { turnRepository.findOwnedIn(userId, it) }.sortedBy { it.id },
            )
        }!!
        val system = ChatMessage(
            ChatRole.SYSTEM,
            prompts.systemPrompt + "\n\n" + prompts.userContext(loaded.memories, loaded.memoryEnabled, loaded.summary),
        )
        val history = loaded.turns.flatMap { render(it, includePastReasoning) }
        return Conversation(
            system = system,
            history = history,
            systemTokens = tokenEstimator.estimateMessage(system),
            historyTokens = tokenEstimator.estimateMessages(history),
            toolTokens = tokenEstimator.estimateTools(registry.definitions),
            summaryThroughTurnId = loaded.through,
            memoryEnabled = loaded.memoryEnabled,
            retainedTurns = loaded.turns.size,
        )
    }

    /** 저장된 차례를 프롬프트 메시지로 (질문 머리말은 그때의 시각·화면·위젯 입력으로) */
    fun render(turn: AssistantTurn, includeReasoning: Boolean): List<ChatMessage> {
        val messages = ChatMessage.listFromJson(turn.messagesJson, objectMapper)
        if (messages.isEmpty()) return emptyList()
        val user = userMessage(
            turn.userText,
            turn.createdAt ?: LocalDateTime.now(),
            AssistantScreenContext.fromJson(turn.contextJson, objectMapper),
            turn.widgetNote,
        )
        return listOf(user) + if (includeReasoning) messages else messages.map { it.copy(reasoningContent = null) }
    }

    /** 질문 메시지. [widgetNote] 는 질문할 때 붙여 차례에 저장한 [위젯 입력] (지난 차례도 같은 글로 다시 만든다) */
    fun userMessage(text: String, sentAt: LocalDateTime, screen: AssistantScreenContext?, widgetNote: String? = null): ChatMessage =
        ChatMessage(ChatRole.USER, prompts.userMessage(text, sentAt, screen?.label, widgetNote))

    /** 다음 차례들에서 이 차례가 차지할 토큰 (생각은 빼고 보내므로 빼고 센다) */
    fun estimateTurn(user: ChatMessage, messages: List<ChatMessage>): Int =
        tokenEstimator.estimateMessage(user) + messages.sumOf { tokenEstimator.estimateMessage(it.copy(reasoningContent = null)) }

    private class Loaded(
        val summary: String?,
        val through: Long,
        val memoryEnabled: Boolean,
        val memories: List<AssistantMemory>,
        val turns: List<AssistantTurn>,
    )

    companion object {
        private const val IN_CLAUSE_CHUNK = 200
    }
}
