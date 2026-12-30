package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.dto.AssistantSuggestion
import duit.server.domain.assistant.service.AssistantUserScope
import duit.server.domain.assistant.ui.EntityRef
import duit.server.domain.assistant.ui.ServerActionSpec
import java.time.LocalDateTime

/**
 * 비서가 부를 수 있는 도구 하나.
 *
 * 인자에 사용자 ID 를 두지 않는다 (AssistantToolIsolationTest 가 막는다). 누구의 일인지는 [ToolContext.scope] 가 정한다.
 */
interface AssistantTool {
    val name: String
    val description: String

    /** 인자 JSON Schema (object) */
    val parameters: ObjectNode

    /** 사용자의 것을 바꾸지 않는다. 스크립트에서도 부를 수 있다 */
    val readOnly: Boolean

    /** 도구가 도는 동안 화면에 보일 상태 문구 */
    fun status(args: ToolArgs): String

    /** 잘못된 인자 등 모델이 고칠 수 있는 실패는 [ToolFailure] 로 알린다 */
    fun execute(args: ToolArgs, context: ToolContext): ToolOutput
}

/** 도구 결과. [data] 는 모델에게 JSON 으로 간다 */
data class ToolOutput(
    val data: JsonNode,
    /** 결과에 나온 항목. 위젯이 이 항목을 쓰면 서버가 최신 정보로 채운다 */
    val refs: Set<EntityRef> = emptySet(),
    /** 근무표를 보고 만든 것. 이번 답까지만 쓰고 다음 대화와 요약, 기억에는 남기지 않는다 */
    val fromDuties: Boolean = false,
)

/** 모델이 고칠 수 있는 실패 (인자 오류, 없는 항목). 메시지가 그대로 모델에게 간다 */
class ToolFailure(message: String) : RuntimeException(message)

/** 도구가 차례에 남기는 것 (화면 출력, 서버 버튼) */
interface ToolTurnOutput {
    /** 이 답에 위젯을 더 띄울 수 있는지 */
    val hasRoomForWidget: Boolean

    /** 검증한 위젯을 화면에 보낸다 */
    fun emitWidget(widget: ObjectNode, fallbackText: String)

    /** 사용자 확인이 필요한 일을 버튼으로 보낸다 (지우기 등) */
    fun emitConfirmation(text: String, actions: List<ConfirmAction>)

    /**
     * 사용자가 대답해야 이어서 할 수 있는 것을 묻고 답을 여기서 멈춘다. 멈춘 질문은 하루 횟수에 세지 않는다.
     * 사용자가 좋다고 하면 같은 질문에 처음부터 다시 답한다
     */
    fun askAndWait(text: String, yes: ConfirmAction, no: ConfirmAction)

    /** 위젯 버튼이 서버에서 할 일을 등록하고 버튼 ID 를 받는다 */
    fun mintAction(spec: ServerActionSpec): String

    /** 이 질문을 사용자의 하루 횟수에서 뺀다 */
    fun leaveUncounted()

    /** 답이 끝나면 이어서 물을 만한 말을 그 아래에 붙인다 */
    fun suggest(items: List<AssistantSuggestion>)

    companion object {
        val NONE = object : ToolTurnOutput {
            override val hasRoomForWidget = false
            override fun emitWidget(widget: ObjectNode, fallbackText: String) = Unit
            override fun emitConfirmation(text: String, actions: List<ConfirmAction>) = Unit
            override fun askAndWait(text: String, yes: ConfirmAction, no: ConfirmAction): Unit = throw ToolFailure("이 자리에서는 사용자에게 물을 수 없습니다")
            override fun mintAction(spec: ServerActionSpec): String = throw ToolFailure("이 자리에서는 버튼을 만들 수 없습니다")
            override fun leaveUncounted() = Unit
            override fun suggest(items: List<AssistantSuggestion>) = Unit
        }
    }
}

data class ConfirmAction(
    val label: String,
    val actionId: String,
    val style: String = "danger",
)

class ToolContext(
    val scope: AssistantUserScope,
    val turnId: Long,
    /** 한국 시각 */
    val now: LocalDateTime,
    val output: ToolTurnOutput = ToolTurnOutput.NONE,
    /** 스크립트 안에서 불렀다 (읽기 도구만) */
    val viaScript: Boolean = false,
    /** 모델이 이 차례에서 근무표를 이미 보았다. 그 뒤로 모델이 쓰는 말에는 근무표에서 나온 것이 섞여 있을 수 있다 */
    val afterDuties: Boolean = false,
)
