package duit.server.domain.sync.service

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.JsonMappingException
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.common.extensions.runAfterCommit
import duit.server.domain.device.repository.LoginDeviceRepository
import duit.server.domain.sync.dto.SyncChangeRequest
import duit.server.domain.sync.dto.SyncChangeResponse
import duit.server.domain.sync.dto.SyncConflictResponse
import duit.server.domain.sync.dto.SyncCursor
import duit.server.domain.sync.dto.SyncRejectionCode
import duit.server.domain.sync.dto.SyncRejectionResponse
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.dto.SyncResponse
import duit.server.domain.sync.dto.SyncSide
import duit.server.domain.sync.entity.SyncState
import duit.server.domain.sync.entity.SyncValue
import duit.server.domain.sync.entity.SyncedRow
import duit.server.domain.sync.repository.SyncStateRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.Limit
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import kotlin.math.abs

/**
 * 한 사람의 기기들을 맞춘다. 앱이 보낸 변경을 적고, 그 기기가 아직 받지 않은 변경을 준다.
 *
 * - 변경마다 번호를 매기고([SyncState]), 기기는 마지막으로 받은 번호(cursor) 뒤의 것만 가져간다
 * - 이미 받아 본 값을 고친 것이면 보낸 값을 쓴다. 기기 시계가 틀려도 그렇다
 * - 아직 받지 않은 다른 기기의 변경과 겹치면 나중에 바꾼 쪽을 쓰고, 남지 않은 쪽을 앱에 알려 되돌릴 수 있게 한다
 * - 서버가 고친 것([edit])과 겹치면 언제 고쳤든 사람이 고친 칸을 쓴다
 * - 같은 요청이 다시 와도 결과가 같다. 값이 그대로면 번호를 올리지 않는다
 */
@Service
@Transactional(readOnly = true)
class SyncLedger(
    private val syncStateRepository: SyncStateRepository,
    private val loginDeviceRepository: LoginDeviceRepository,
    private val syncPushNotifier: SyncPushNotifier,
    private val objectMapper: ObjectMapper,
    private val stores: List<SyncStore<*, *>>,
) {
    private val storeByCollection: Map<String, SyncStore<*, *>> =
        stores.flatMap { store -> store.collections.map { it to store } }.toMap()

    /** 다른 기기에서 바뀐 것만 가져간다. 바뀐 것이 없으면 한 줄만 읽고 끝난다 */
    fun pull(userId: Long, cursor: SyncCursor?): SyncResponse {
        val state = syncStateRepository.findByIdOrNull(userId) ?: return NOTHING_STORED
        return respond(state, state.seenBy(cursor), state.revision)
    }

    /** 기기가 [cursor] 까지 받았다고 할 때 그 번호. 지금의 번호들로 셀 수 없는 cursor 면 null */
    fun revisionOf(userId: Long, cursor: SyncCursor?): Long? = syncStateRepository.findByIdOrNull(userId)?.seenBy(cursor)

    /** 보낸 변경을 적고 다른 기기에서 바뀐 것을 가져간다 */
    @Transactional
    fun exchange(userId: Long, deviceId: Long, request: SyncRequest, now: Long = System.currentTimeMillis()): SyncResponse {
        val state = lock(userId, now)
        val seen = state.seenBy(SyncCursor.parseOrNull(request.cursor))
        val revisionBefore = state.revision

        val writer = Writer(state, deviceId, seen ?: 0)
        request.changes.forEach { (collection, changes) ->
            writer.writeAll(collection, changes.map { it.copy(changedAt = correctClock(it.changedAt, request.sentAt, now)) })
        }
        if (state.revision > revisionBefore) runAfterCommit { syncPushNotifier.changed(userId, deviceId) }

        // 나눠 보내는 중이면 받을 것은 마지막 요청에 한꺼번에 준다. 받을 것이 없으면 cursor 만 앞으로 옮긴다
        val response = if (request.more && (seen ?: 0) < revisionBefore) {
            NOTHING_STORED.copy(cursor = seen?.let { request.cursor }, reset = seen == null, more = true)
        } else {
            respond(state, seen, revisionBefore, writer.mergedRows)
        }
        return response.copy(conflicts = writer.conflicts(), rejected = writer.rejected)
    }

    /**
     * 기기가 아니라 서버가 그 사람의 값을 고친다. [action] 이 고친 줄마다 [SyncEdit.mark] 를 부르면 모든 기기에 알린다.
     * 그 사람을 잠근 뒤에 읽은 것만 믿을 수 있으므로 트랜잭션 밖에서 부르고, 읽는 일도 [action] 안에서 한다
     *
     * @throws EntityNotFoundException 그사이 탈퇴했다
     */
    @Transactional
    fun edit(userId: Long, now: Long = System.currentTimeMillis(), action: (SyncEdit) -> Unit) {
        val state = lock(userId, now)
        val revisionBefore = state.revision
        action(SyncEdit(state))
        if (state.revision > revisionBefore) runAfterCommit { syncPushNotifier.changed(userId, deviceId = null) }
    }

    private fun lock(userId: Long, now: Long): SyncState = try {
        syncStateRepository.insertIfAbsent(userId, epoch = now)
        syncStateRepository.findForUpdate(userId)
    } catch (_: DataIntegrityViolationException) {
        null
    } ?: throw EntityNotFoundException("사용자를 찾을 수 없습니다: $userId") // 그사이 탈퇴했다

    /** 이 기기가 받은 마지막 번호. 이 번호들로 셀 수 없는 cursor 면 null 이고, 처음부터 다시 준다 */
    private fun SyncState.seenBy(cursor: SyncCursor?): Long? =
        cursor?.takeIf { it.epoch == epoch && it.revision <= revision }?.revision

    /** [seen] 번 뒤로 [upTo] 번까지 바뀐 것. 그 뒤는 이번 요청이 방금 적은 것이라 보낸 값과 다를 수 있는 [mergedRows] 만 준다 */
    private fun respond(state: SyncState, seen: Long?, upTo: Long, mergedRows: Collection<SyncedRow<*>> = emptyList()): SyncResponse {
        val after = seen ?: 0
        val rows = if (after == upTo) emptyList() else {
            stores.flatMap { it.findChanged(state.userId!!, after, upTo, Limit.of(PAGE_SIZE + 1)) }
                .sortedBy { it.stamp.revision }
        }
        val page = rows.take(PAGE_SIZE)
        val more = rows.size > page.size
        // 더 받을 것이 남았으면 합친 줄도 그때 차례가 온다
        val given = if (more) page else page + mergedRows
        return SyncResponse(
            cursor = SyncCursor(state.epoch, if (more) page.last().stamp.revision else state.revision).toString(),
            reset = seen == null,
            more = more,
            changes = given
                // 이전 버전 서버로 되돌린 동안에는 모르는 종류의 줄이 있을 수 있다. 나머지는 그대로 준다
                .filter { it.collection in storeByCollection }
                .groupBy({ it.collection }) { SyncChangeResponse(it.key, it.stamp.changedAt, storeOf(it.collection)!!.readOrNull(it)) },
            conflicts = emptyList(),
            rejected = emptyList(),
        )
    }

    @Suppress("UNCHECKED_CAST") // 종류마다 값과 줄의 타입이 정해져 있고, 언제나 그 종류의 저장소에만 넘긴다
    private fun storeOf(collection: String): SyncStore<SyncValue, SyncedRow<*>>? =
        storeByCollection[collection] as SyncStore<SyncValue, SyncedRow<*>>?

    private fun SyncStore<SyncValue, SyncedRow<*>>.readOrNull(row: SyncedRow<*>): SyncValue? =
        if (row.stamp.deleted) null else read(row)

    /** 기기 시계가 많이 틀렸으면 그만큼 고치고, 앞선 시각은 지금으로 자른다. 시계가 앞선 기기가 늘 이기지 않게 한다 */
    private fun correctClock(changedAt: Long, sentAt: Long, now: Long): Long {
        val skew = now - sentAt
        return (if (abs(skew) > TOLERATED_SKEW_MILLIS) changedAt + skew else changedAt).coerceIn(0, now)
    }

    /** 한 기기가 보낸 변경을 적는다. [seen] 번 뒤에 바뀐 줄은 이 기기가 모르는 변경이다 */
    private inner class Writer(private val state: SyncState, private val deviceId: Long, private val seen: Long) {
        val rejected = mutableListOf<SyncRejectionResponse>()

        /** 이 기기가 모르던 값에 합쳐 적은 줄 */
        val mergedRows = LinkedHashSet<SyncedRow<*>>()
        private val conflicts = mutableListOf<Conflict>()

        fun writeAll(collection: String, changes: List<SyncChangeRequest>) {
            val store = storeOf(collection)
            val valid = changes.filter { change ->
                orReject(collection, change.key) {
                    requireNotNull(store) { "이 서버가 모르는 종류입니다" }.requireValidKey(collection, change.key)
                }
            }
            if (store == null || valid.isEmpty()) return

            val rows = store.find(state.userId!!, collection, valid.map { it.key }).associateByTo(HashMap()) { it.key }
            // 자리가 꽉 찼을 때 하나를 지우고 새로 만든 것이 함께 와도 받게 지운 것부터 적는다
            val (deletions, others) = valid.partition { it.value?.isNull == true }
            (deletions + others).forEach { change -> orReject(collection, change.key) { write(store, collection, change, rows) } }
        }

        private fun write(
            store: SyncStore<SyncValue, SyncedRow<*>>,
            collection: String,
            change: SyncChangeRequest,
            rows: MutableMap<String, SyncedRow<*>>,
        ) {
            val row = rows[change.key]
            val stored = row?.let { store.readOrNull(it) }
            val sent = parse(change, stored, store.valueType(collection))
            if (row != null && sent == stored) {
                if (change.changedAt > row.stamp.changedAt) row.stamp.touch(change.changedAt, deviceId)
                return
            }
            val unseen = row?.stamp?.takeIf { it.changedRevision > seen }
            val keepsSent = unseen == null || change.changedAt > unseen.changedAt
            if (keepsSent && sent != null && stored == null) store.requireRoom(state.userId!!, collection)
            if (unseen != null) {
                val changedBy = unseen.changedBy
                // 이 기기가 바꿨던 것이면 앞선 응답을 받지 못했을 뿐이고, 시각이 같으면 받았던 것을 처음부터 다시 보낸 것이다
                if (changedBy != deviceId && change.changedAt != unseen.changedAt) {
                    conflicts += if (keepsSent) Conflict(collection, change.key, SyncSide.SENT, stored, changedBy)
                    else Conflict(collection, change.key, SyncSide.STORED, sent, changedBy)
                }
                if (!keepsSent) return
            }
            if (row != null && row.stamp.revision > seen) mergedRows += row

            val target = row ?: store.create(state.user, collection, change.key).also { rows[change.key] = it }
            store.write(target, sent)
            target.stamp.mark(
                revision = state.nextRevision(),
                changedAt = maxOf(change.changedAt, target.stamp.changedAt + 1),
                changedBy = deviceId,
                deleted = sent == null,
            )
        }

        /**
         * 사람이 고친 칸만 저장된 값에 덮어쓴다. 다른 기기의 새 앱이 쓰는 칸을 옛 앱이 지우지 않는다.
         * 저장된 값이 없거나 그사이 지워졌으면 보낸 칸을 모두 적는다
         */
        private fun parse(change: SyncChangeRequest, stored: SyncValue?, type: Class<out SyncValue>): SyncValue? {
            val sent = requireNotNull(change.value) { "value 가 없습니다. 지우려면 null 을 보내 주세요" }
            if (sent.isNull) return null
            require(sent is ObjectNode) { "value 는 객체여야 합니다" }

            val merged = stored?.let { objectMapper.valueToTree<ObjectNode>(it) } ?: objectMapper.createObjectNode()
            val changedFields = change.changedFields?.takeIf { stored != null }
            if (changedFields == null) merged.setAll<ObjectNode>(sent)
            else merged.fieldNames().asSequence().filter { it in changedFields }.toList().forEach { merged.set<ObjectNode>(it, sent[it]) }
            merged.remove(merged.fieldNames().asSequence().filter { merged[it].isNull }.toList())
            return objectMapper.treeToValue(merged, type).also { it.requireValid() }
        }

        /** 잘못된 것 하나 때문에 나머지까지 막히지 않게, 받을 수 없는 것만 이유와 함께 돌려준다 */
        private fun orReject(collection: String, key: String, action: () -> Unit): Boolean =
            try {
                action()
                true
            } catch (e: IllegalArgumentException) {
                val code = if (e is SyncFullException) SyncRejectionCode.FULL else SyncRejectionCode.INVALID
                rejected += SyncRejectionResponse(collection, key, code, e.message ?: UNREADABLE)
                false
            } catch (e: JsonProcessingException) {
                // 예외 메시지에는 보낸 글이 섞여 있어 어느 칸인지만 알린다
                val field = (e as? JsonMappingException)?.path?.mapNotNull { it.fieldName }?.joinToString(".")
                val message = if (field.isNullOrEmpty()) UNREADABLE else "$field: $UNREADABLE"
                rejected += SyncRejectionResponse(collection, key, SyncRejectionCode.INVALID, message)
                false
            }

        fun conflicts(): List<SyncConflictResponse> {
            val deviceNames = conflicts.mapNotNullTo(HashSet()) { it.changedBy }
                .takeIf { it.isNotEmpty() }
                ?.let(loginDeviceRepository::findAllById)
                .orEmpty()
                .associate { it.id to it.name }
            return conflicts.map { SyncConflictResponse(it.collection, it.key, it.kept, it.other, deviceNames[it.changedBy]) }
        }
    }

    private class Conflict(val collection: String, val key: String, val kept: SyncSide, val other: SyncValue?, val changedBy: Long?)

    companion object {
        /** 한 번에 주는 줄 수. 넘으면 나눠 준다 */
        const val PAGE_SIZE = 1_000

        /** 이만큼은 요청이 오는 시간과 흔한 시계 오차로 보고 고치지 않는다 */
        private const val TOLERATED_SKEW_MILLIS = 60_000L

        private const val UNREADABLE = "값을 읽을 수 없습니다"

        /** 아직 아무것도 저장하지 않은 회원에게 주는 답 */
        private val NOTHING_STORED = SyncResponse(
            cursor = null, reset = true, more = false, changes = emptyMap(), conflicts = emptyList(), rejected = emptyList(),
        )
    }
}
