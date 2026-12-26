package duit.server.domain.diary

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.diary.DiaryApi.Companion.change
import duit.server.domain.diary.service.DiarySyncService

/**
 * 일지를 열어 둔 폰. 앱이 지킬 규칙(`rules/duty-space.md` 의 "잠근 일지")을 그대로 옮긴 것이고, 서버와는 API 로만 말한다.
 * 한 장의 글은 줄의 목록이고, 겹친 두 글은 이어 붙여 합친다
 */
class DiaryPhone(
    private val api: DiaryApi,
    private val cipher: DiaryCipher,
    private val maxChanges: Int = DiarySyncService.MAX_CHANGES,
) {
    /** 요청이 가는 길에서 일어나는 일 */
    enum class Network { OK, LOSES_REQUEST, LOSES_RESPONSE }

    /**
     * [lines] 가 null 이면 지운 장이다. [version] 은 이 글을 마지막으로 맞춘 서버의 version 이고, 맞춘 적이 없으면 0.
     * version 은 언제나 그 version 의 글과 함께 바꾼다. 글을 보지 않고 version 만 받아 적으면 다음에 보낼 때 그 글을 덮는다
     */
    private class Page(var lines: List<String>?, var version: Int = 0, var unsent: Boolean = false)

    /** 보냈지만 답을 받지 못한 장. 서버가 저장했는지 모르므로 다시 보낼 때는 잠근 글까지 그대로 보낸다 */
    private class Sent(val id: String, val baseVersion: Int, val lines: List<String>?, val body: ByteArray?)

    private val pages = HashMap<String, Page>()
    private var cursor: String? = null
    private var unanswered: List<Sent> = emptyList()

    /** 두 글을 이어 붙인 횟수 */
    var mergeCount = 0
        private set

    /** 화면에 보이는 일지 */
    fun diary(): Map<String, List<String>> = pages.mapNotNull { (id, page) -> page.lines?.let { id to it } }.toMap()

    fun linesOf(id: String): List<String> = pages[id]?.lines.orEmpty()

    /** 폰에 먼저 저장한다. [lines] 가 null 이면 그 장을 지운다 */
    fun write(id: String, lines: List<String>?) {
        val page = pages.getOrPut(id) { Page(lines) }
        page.lines = lines
        page.unsent = true
    }

    /** 보낼 것도 받을 것도 없을 때까지 맞춘다. 끊기면 그만두고 다음에 이어서 한다 */
    fun sync(whileWaiting: () -> Unit = {}, network: () -> Network = { Network.OK }) {
        repeat(MAX_REQUESTS) {
            if (unanswered.isEmpty()) unanswered = lockUnsent()
            val answered = request(network(), whileWaiting) ?: return
            if (!apply(answered)) return
        }
        error("요청을 ${MAX_REQUESTS}번 보내고도 맞추지 못했다")
    }

    private fun lockUnsent(): List<Sent> = pages.entries.filter { it.value.unsent }.take(maxChanges).map { (id, page) ->
        Sent(id, page.version, page.lines, page.lines?.let { cipher.lockEntry(id, it.joinToString("\n")) })
    }

    private fun request(network: Network, whileWaiting: () -> Unit): JsonNode? {
        val response = if (network == Network.LOSES_REQUEST) null
        else api.sync(
            unanswered.map { change(it.id, it.baseVersion, it.body) },
            cursor,
            more = pages.values.count { it.unsent } > unanswered.size,
        )
        whileWaiting()
        return response.takeIf { network == Network.OK }
    }

    /** 답을 폰에 적는다. 이어서 보내거나 받을 것이 있으면 true */
    private fun apply(response: JsonNode): Boolean {
        val sent = unanswered.associateBy { it.id }
        unanswered = emptyList()
        if (response["reset"].booleanValue() && cursor != null) {
            startOver()
            return true
        }

        check(response["rejected"].isEmpty) { "받지 않은 장: ${response["rejected"]}" }
        response["saved"].forEach { saved ->
            val id = saved["id"].textValue()
            val page = pages.getValue(id)
            page.version = saved["version"].intValue()
            // 기다리는 사이에 또 고쳤으면 아직 보낼 것이다
            page.unsent = page.lines != sent.getValue(id).lines
        }
        response["conflicts"].forEach(::receive)
        response["entries"].forEach(::receive)
        cursor = response["cursor"].textValue()
        return response["more"].booleanValue() || pages.values.any { it.unsent }
    }

    /** 다른 기기가 쓴 장. 아직 보내지 않은 글이 있으면 합친다 */
    private fun receive(entry: JsonNode) {
        val id = entry["id"].textValue()
        val version = entry["version"].intValue()
        val theirs = entry["body"].takeUnless { it.isNull }?.let { cipher.unlockEntry(id, it.binaryValue()).lines() }

        val page = pages.getOrPut(id) { Page(theirs) }
        if (page.version == version) return
        page.lines = if (page.unsent) merge(theirs, page.lines) else theirs
        page.version = version
        page.unsent = page.lines != theirs
    }

    /** 서버가 [cursor] 를 모른다. 폰에 있는 장을 모두 처음 보내는 것처럼 다시 보낸다 */
    private fun startOver() {
        cursor = null
        pages.values.removeIf { it.lines == null }
        pages.values.forEach {
            it.version = 0
            it.unsent = true
        }
    }

    private fun merge(theirs: List<String>?, mine: List<String>?): List<String>? = when {
        // 한쪽이 지웠으면 글이 있는 쪽을 남긴다
        mine == null -> theirs
        theirs == null -> mine
        mine.containsInOrder(theirs) -> mine
        theirs.containsInOrder(mine) -> theirs
        else -> (theirs + (mine - theirs.toSet())).also { mergeCount++ }
    }

    private fun List<String>.containsInOrder(part: List<String>): Boolean {
        val rest = iterator()
        return part.all { line -> rest.asSequence().any { it == line } }
    }

    companion object {
        private const val MAX_REQUESTS = 200
    }
}
