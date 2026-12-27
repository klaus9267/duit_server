package duit.server.domain.assistant.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.assistant.dto.AssistantWidgetInputsRequest
import duit.server.domain.assistant.dto.AssistantWidgetInputsResponse
import duit.server.domain.assistant.dto.AssistantWidgetInputsState
import duit.server.domain.assistant.entity.AssistantTurnStatus
import duit.server.domain.assistant.entity.AssistantWidgetInput
import duit.server.domain.assistant.repository.AssistantTurnRepository
import duit.server.domain.assistant.repository.AssistantWidgetInputRepository
import duit.server.domain.assistant.repository.TurnPartsView
import duit.server.domain.assistant.runtime.AssistantLiveHub
import duit.server.domain.assistant.runtime.TurnHub
import duit.server.domain.assistant.ui.WidgetInputs
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime

/** 질문 앞에 붙일 [위젯 입력] 글과, 그 차례가 대화에 남으면 알린 것으로 표시할 행 (위젯 입력 id → revision) */
data class WidgetNote(val text: String?, val reported: Map<Long, Int>) {
    companion object {
        val NONE = WidgetNote(null, emptyMap())
    }
}

/**
 * 사용자가 답 위젯에 넣은 값을 받아 두고, 다른 기기에 알리고, 다음 질문에서 비서에게 알린다.
 *
 * - 저장: 위젯 하나의 값을 통째로 바꾸고 revision 을 올린다. 처음 저장할 때만 그 차례에 그 위젯이 있는지 본다 (이후는 행이 있다는 것이 증거다).
 * - 알림: 커밋한 뒤 이 사용자의 실시간 연결 모두에 widget_inputs 를 보낸다. 보낸 기기는 deviceId 로 자기 것을 알아본다.
 * - 비서: 질문을 받을 때 아직 알리지 않은 값을 [위젯 입력] 글로 만들어 그 차례에 붙이고(widget_note),
 *   차례가 다음 대화에 남게 저장되면 알린 것으로 표시한다 (AssistantRunner). 실패한 차례면 다음 질문에 다시 붙는다.
 */
@Service
class AssistantWidgetInputService(
    private val repository: AssistantWidgetInputRepository,
    private val turnRepository: AssistantTurnRepository,
    private val userRepository: UserRepository,
    private val hub: TurnHub,
    private val liveHub: AssistantLiveHub,
    private val objectMapper: ObjectMapper,
    private val transactionTemplate: TransactionTemplate,
    private val clock: AssistantClock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /**
     * @throws IllegalArgumentException 형식이 틀렸다
     * @throws EntityNotFoundException 내 차례가 아니거나 그 차례에 그 위젯이 없다
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun save(userId: Long, turnId: Long, widgetId: String, request: AssistantWidgetInputsRequest): AssistantWidgetInputsResponse {
        require(WIDGET_ID.matches(widgetId)) { "위젯 ID 형식이 올바르지 않습니다" }
        val deviceId = request.deviceId?.trim()?.takeIf(String::isNotEmpty)
        require(deviceId == null || DEVICE_ID.matches(deviceId)) { "deviceId 는 영문·숫자·-_ 로 64자 이하여야 합니다" }
        val inputs = WidgetInputs.normalize(request.inputs, objectMapper)
        val json = objectMapper.writeValueAsString(inputs)
        require(json.toByteArray(Charsets.UTF_8).size <= WidgetInputs.MAX_BYTES) { "위젯 입력이 너무 커요 (${WidgetInputs.MAX_BYTES / 1024}KB 까지)" }

        val saved = try {
            write(userId, turnId, widgetId, json)
        } catch (e: DataIntegrityViolationException) {
            // 다른 기기가 같은 위젯의 첫 값을 동시에 넣었다: 이제 있는 행을 고친다
            write(userId, turnId, widgetId, json)
        }
        if (saved.changed) {
            val event = objectMapper.createObjectNode().apply {
                put("turnId", turnId)
                put("widgetId", widgetId)
                set<JsonNode>("inputs", inputs)
                put("revision", saved.revision)
                put("updatedAt", saved.updatedAt.toString())
                deviceId?.let { put("deviceId", it) }
            }
            liveHub.publish(userId, "widget_inputs", event)
        }
        return AssistantWidgetInputsResponse(turnId, widgetId, saved.revision, saved.updatedAt)
    }

    /** 기록 화면의 차례들에 넣은 값: 차례 id → 위젯 id → 값 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun forTurns(userId: Long, turnIds: Collection<Long>): Map<Long, Map<String, AssistantWidgetInputsState>> {
        if (turnIds.isEmpty()) return emptyMap()
        val rows = transactionTemplate.execute { repository.findRowsForTurns(userId, turnIds) }.orEmpty()
        return rows.groupBy { it.turnId }.mapValues { (_, list) ->
            list.mapNotNull { row ->
                val inputs = runCatching { objectMapper.readTree(row.inputsJson) }.getOrNull() ?: return@mapNotNull null
                row.widgetId to AssistantWidgetInputsState(inputs, row.revision, row.updatedAt)
            }.toMap()
        }
    }

    /**
     * 비서에게 아직 알리지 않은 위젯 입력을 [위젯 입력] 글로 (최근에 고친 위젯부터 [MAX_NOTE_WIDGETS] 개).
     * 질문을 받을 때 차례 잠금을 잡은 뒤 부른다. 글로 만들 수 없는 값(위젯이 없거나 말할 것이 없음)도 알린 것으로 친다.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun pendingNote(userId: Long): WidgetNote {
        val rows = transactionTemplate.execute { repository.findUnreported(userId, PageRequest.of(0, MAX_NOTE_WIDGETS)) }.orEmpty()
        if (rows.isEmpty()) return WidgetNote.NONE
        val turns = transactionTemplate.execute { turnRepository.findPartsViews(userId, rows.map { it.turnId }.distinct()) }
            .orEmpty().associateBy { it.id }
        val body = StringBuilder()
        val reported = LinkedHashMap<Long, Int>()
        rows.forEach { row ->
            val entry = turns[row.turnId]?.let { view -> describe(userId, view, row.widgetId, row.inputsJson, row.id) }
            if (entry != null) {
                // 자리가 없으면 다음 질문에 붙인다
                if (NOTE_HEADER.length + body.length + entry.length + 1 > MAX_NOTE_CHARS) return@forEach
                body.append('\n').append(entry)
            }
            reported[row.id] = row.revision
        }
        return WidgetNote(body.takeIf { it.isNotEmpty() }?.let { NOTE_HEADER + it }, reported)
    }

    /** 한 답의 위젯들에 넣은 값을 글로 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun noteOf(userId: Long, view: TurnPartsView): String? {
        val rows = transactionTemplate.execute { repository.findRowsForTurns(userId, listOf(view.id)) }.orEmpty()
        return rows.mapNotNull { describe(userId, view, it.widgetId, it.inputsJson, it.id) }.joinToString("\n").takeIf(String::isNotEmpty)
    }

    private fun describe(userId: Long, view: TurnPartsView, widgetId: String, inputsJson: String, inputId: Long): String? {
        val widget = widgetsOf(userId, view)[widgetId] ?: return null
        return try {
            WidgetInputs.describe(widget, objectMapper.readTree(inputsJson), view.userText, MAX_WIDGET_NOTE_CHARS)
        } catch (e: Exception) {
            log.warn("AI 비서 위젯 입력을 글로 만들지 못했습니다: input={}", inputId, e)
            null
        }
    }

    private fun write(userId: Long, turnId: Long, widgetId: String, json: String): Saved = transactionTemplate.execute {
        val now = clock.now()
        val existing = repository.findForUpdate(userId, turnId, widgetId)
        if (existing != null) {
            val changed = existing.replace(json, now)
            Saved(existing.revision, existing.updatedAt, changed)
        } else {
            val view = turnRepository.findPartsViews(userId, listOf(turnId)).firstOrNull()
                ?: throw EntityNotFoundException("대화를 찾을 수 없습니다")
            if (!hasWidget(userId, view, widgetId)) throw EntityNotFoundException("위젯을 찾을 수 없습니다")
            val row = repository.saveAndFlush(
                AssistantWidgetInput(
                    user = userRepository.getReferenceById(userId),
                    turn = turnRepository.getReferenceById(turnId),
                    widgetId = widgetId,
                    inputsJson = json,
                    updatedAt = now,
                )
            )
            Saved(row.revision, row.updatedAt, changed = true)
        }
    }!!

    /** 그 차례에 그 위젯이 있는가. 다른 서버가 돌리는 차례(배포 중)는 볼 수 없으니 받아 둔다 */
    private fun hasWidget(userId: Long, view: TurnPartsView, widgetId: String): Boolean {
        if (view.status == AssistantTurnStatus.RUNNING && hub.find(userId, view.id) == null) return true
        return widgetId in widgetsOf(userId, view)
    }

    /** 차례의 위젯 (위젯 id → 문서). 도는 차례는 이 서버의 채널에서, 끝난 차례는 저장된 조각에서 */
    private fun widgetsOf(userId: Long, view: TurnPartsView): Map<String, JsonNode> {
        val parts = hub.find(userId, view.id)?.takeIf { view.status == AssistantTurnStatus.RUNNING }?.parts()
            ?: TurnParts.fromJson(view.partsJson, objectMapper)
        return parts.filterIsInstance<WidgetPart>().associate { it.widget.path("id").asText() to it.widget }
    }

    private class Saved(val revision: Int, val updatedAt: LocalDateTime, val changed: Boolean)

    companion object {
        private val WIDGET_ID = Regex("^[A-Za-z0-9_-]{1,${AssistantWidgetInput.MAX_WIDGET_ID_LENGTH}}$")
        private val DEVICE_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        private const val MAX_NOTE_WIDGETS = 5
        private const val MAX_WIDGET_NOTE_CHARS = 1_200
        private const val MAX_NOTE_CHARS = 3_000
        const val NOTE_HEADER = "[위젯 입력: 이 질문 전에 사용자가 지난 답의 위젯에 넣은 값, 앱이 붙임]"
    }
}
