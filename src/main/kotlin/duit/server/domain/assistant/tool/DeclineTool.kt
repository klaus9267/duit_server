package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.service.AssistantSuggestions
import org.springframework.stereotype.Component

/** 답을 주지 못한 질문은 하루 횟수에서 뺀다. 무엇이 그런 질문인지는 모델이 정하고, 빼는 일과 하루에 빼 주는 횟수는 서버가 정한다 */
@Component
class DeclineAnswerTool(private val objectMapper: ObjectMapper) : AssistantTool {
    override val name = "decline_answer"
    override val description = "답을 줄 수 없는 질문일 때, 그렇다고 쓰기 전에 한 번 부른다. 이 질문을 사용자의 하루 질문 횟수에서 뺀다"
    override val readOnly = false
    override val parameters: ObjectNode = JsonSchema.obj(
        "reason" to JsonSchema.string(
            "no_answer: 찾아봐도 답이 없다, medical: 환자에게 줄 약 용량·처치를 정해 달라고 한다, pay: 사용자가 받는 급여·수당을 묻는다, out_of_scope: 도울 수 없는 일이다",
            enum = listOf("no_answer", MEDICAL, "pay", "out_of_scope"),
        ),
        required = listOf("reason"),
    )

    override fun status(args: ToolArgs) = "답을 정리하고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        context.output.leaveUncounted()
        if (args.string("reason") == MEDICAL) context.output.suggest(listOf(AssistantSuggestions.IV_CALCULATOR))
        return ToolOutput(objectMapper.createObjectNode().put("done", true))
    }

    companion object {
        private const val MEDICAL = "medical"
    }
}
