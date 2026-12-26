package duit.server.domain.diary.service

import duit.server.domain.common.extensions.runAfterCommit
import duit.server.domain.diary.dto.DiaryChangeRequest
import duit.server.domain.diary.dto.DiaryEntryResponse
import duit.server.domain.diary.dto.DiaryRejectionResponse
import duit.server.domain.diary.dto.DiarySavedResponse
import duit.server.domain.diary.dto.DiarySyncRequest
import duit.server.domain.diary.dto.DiarySyncResponse
import duit.server.domain.diary.entity.DiaryContent
import duit.server.domain.diary.entity.DiaryEntry
import duit.server.domain.diary.entity.DiaryEntryId
import duit.server.domain.diary.entity.DiaryVault
import duit.server.domain.diary.repository.DiaryEntryRepository
import duit.server.domain.diary.repository.DiaryPhotoRepository
import duit.server.domain.sync.dto.SyncCursor
import duit.server.domain.sync.service.SyncPushNotifier
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 한 사람의 잠근 일지를 기기끼리 맞춘다. 서버는 글을 읽을 수 없어 두 기기의 글을 합치지도 고르지도 못한다. 그 일은 폰이 한다.
 *
 * - **보낸 기기가 보지 못한 변경 위에 덮어쓰지 않는다.** 폰은 받아 본 version 을 함께 보내고, 저장된 version 과 다르면 저장하지 않고
 *   저장된 장을 돌려준다(conflicts). 폰이 두 글을 합쳐 다시 보낸다
 * - 저장된 것이 보낸 것과 완전히 같으면 응답을 받지 못해 다시 보낸 것이다. 번호를 올리지 않고 저장했다고 답한다
 * - revision, epoch, cursor 의 뜻은 [duit.server.domain.sync.service.SyncLedger] 와 같다
 */
@Service
class DiaryLedger(
    private val diaryVaultAccess: DiaryVaultAccess,
    private val diaryEntryRepository: DiaryEntryRepository,
    private val diaryPhotoRepository: DiaryPhotoRepository,
    private val syncPushNotifier: SyncPushNotifier,
) {

    /** 다른 기기에서 바뀐 장만 가져간다 */
    @Transactional(readOnly = true)
    fun pull(userId: Long, deviceId: Long, vaultId: String, cursor: SyncCursor?): DiarySyncResponse {
        val vault = diaryVaultAccess.findOpened(userId, deviceId, vaultId)
        return respond(vault, vault.seenBy(cursor), vault.revision)
    }

    /** 보낸 장을 적고 다른 기기에서 바뀐 장을 가져간다 */
    fun exchange(
        userId: Long,
        deviceId: Long,
        request: DiarySyncRequest,
        now: LocalDateTime = LocalDateTime.now(),
    ): DiarySyncResponse = diaryVaultAccess.write(userId, deviceId, request.vaultId) { vault ->
        val seen = vault.seenBy(SyncCursor.parseOrNull(request.cursor))
        val revisionBefore = vault.revision

        // 시각은 밀리초로 주고받는다. 저장할 때부터 맞춰 두면 다시 물어도 같은 값이 나간다
        val writer = Writer(vault, knowsVersions = seen != null, now.truncatedTo(ChronoUnit.MILLIS))
        writer.writeAll(request.changes)
        if (vault.revision > revisionBefore) runAfterCommit { syncPushNotifier.changed(userId, deviceId) }

        // 나눠 보내는 중이면 받을 장은 마지막 요청에 한꺼번에 준다. 받을 장이 없으면 cursor 만 앞으로 옮긴다
        val response = if (request.more && (seen ?: 0) < revisionBefore) {
            DiarySyncResponse(SyncCursor(vault.epoch, seen ?: 0).toString(), reset = seen == null, more = true)
        } else {
            respond(vault, seen, revisionBefore, except = writer.answeredIds())
        }
        response.copy(saved = writer.saved, conflicts = writer.conflicts, rejected = writer.rejected)
    }

    /** 이 기기가 받은 마지막 번호. 지금 번호들로 셀 수 없는 cursor 면 null 이고, 처음부터 다시 준다 */
    private fun DiaryVault.seenBy(cursor: SyncCursor?): Long? =
        cursor?.takeIf { it.epoch == epoch && it.revision <= revision }?.revision

    /** [seen] 번 뒤로 [upTo] 번까지 바뀐 장. 그 뒤는 이번 요청이 방금 적은 것이라 돌려주지 않는다 */
    private fun respond(vault: DiaryVault, seen: Long?, upTo: Long, except: Set<String> = emptySet()): DiarySyncResponse {
        val after = seen ?: 0
        val entries = if (after == upTo) emptyList()
        else diaryEntryRepository.findChanged(vault.userId!!, after, upTo, Limit.of(PAGE_SIZE + 1))
        val page = firstPageOf(entries)
        val more = entries.size > page.size
        return DiarySyncResponse(
            cursor = SyncCursor(vault.epoch, if (more) page.last().revision else vault.revision).toString(),
            reset = seen == null,
            more = more,
            entries = page.filterNot { it.entryId in except }.map(DiaryEntryResponse::from),
        )
    }

    /** 장 수와 함께 크기로도 자른다. 긴 장이 많아도 느린 통신에서 한 번에 받고 다음으로 넘어갈 수 있게 한다 */
    private fun firstPageOf(entries: List<DiaryEntry>): List<DiaryEntry> {
        var bytes = 0
        return entries.take(PAGE_SIZE).takeWhile { entry ->
            bytes += entry.body?.size ?: 0
            bytes <= PAGE_BYTES
        }
    }

    private class Sent(val id: String, val baseVersion: Int, val content: DiaryContent)

    /**
     * 한 기기가 보낸 장을 적는다.
     *
     * [knowsVersions] 가 false 면 이 기기가 아는 version 은 지금 번호들의 것이 아니다. 백업에서 되살린 뒤에는 같은 version 이 다른 글일 수 있어,
     * 숫자가 맞아도 덮어쓰지 않고 저장된 장을 먼저 보게 한다
     */
    private inner class Writer(private val vault: DiaryVault, private val knowsVersions: Boolean, private val now: LocalDateTime) {
        val saved = mutableListOf<DiarySavedResponse>()
        val conflicts = mutableListOf<DiaryEntryResponse>()
        val rejected = mutableListOf<DiaryRejectionResponse>()

        private val userId = vault.userId!!
        private val entries = HashMap<String, DiaryEntry>()
        private var missingPhotos: Set<String> = emptySet()
        private val storedCount by lazy { diaryEntryRepository.countByUserId(userId) }
        private var createdCount = 0

        fun answeredIds(): Set<String> = saved.map { it.id }.toSet() + conflicts.map { it.id }

        fun writeAll(changes: List<DiaryChangeRequest>) {
            val valid = changes.mapNotNull { change ->
                orReject(change.id) {
                    DiaryEntry.requireValidId(change.id)
                    Sent(change.id, change.baseVersion, change.content())
                }
            }
            if (valid.isEmpty()) return

            diaryEntryRepository.findAllByEntryIds(userId, valid.map { it.id }).associateByTo(entries) { it.entryId }
            missingPhotos = touchPhotos(valid.filter { it.content.photoHash != entries[it.id]?.photoHash })
            valid.forEach { orReject(it.id) { write(it) } }
        }

        private fun write(sent: Sent) {
            val stored = entries[sent.id]
            when {
                stored == null -> saved += DiarySavedResponse.from(create(sent))
                // 응답을 받지 못해 다시 보낸 것이다
                stored.has(sent.content) -> saved += DiarySavedResponse.from(stored)
                !knowsVersions || sent.baseVersion != stored.version -> conflicts += DiaryEntryResponse.from(stored)
                else -> saved += DiarySavedResponse.from(rewrite(stored, sent))
            }
        }

        private fun create(sent: Sent): DiaryEntry {
            requirePhoto(sent)
            require(storedCount + createdCount < MAX_ENTRIES) { "일지는 ${MAX_ENTRIES}장까지 저장할 수 있습니다" }
            createdCount++
            val entry = DiaryEntry(DiaryEntryId(userId, sent.id), vault.user, sent.content, vault.nextRevision(now), now)
            return diaryEntryRepository.save(entry).also { entries[sent.id] = it }
        }

        private fun rewrite(stored: DiaryEntry, sent: Sent): DiaryEntry {
            requirePhoto(sent)
            return stored.apply { rewrite(sent.content, vault.nextRevision(now), now) }
        }

        private fun requirePhoto(sent: Sent) =
            require(sent.content.photoHash !in missingPhotos) { "사진이 없습니다. 사진을 먼저 올려 주세요" }

        /**
         * 장에 새로 붙이거나 장에서 떼는 사진의 시각을 바꾼다. 쓰지 않는 사진을 지우는 작업이 붙이는 사진을 지금 지우지 않고, 뗀 사진도 그때부터 센다.
         * 붙이려는 사진 가운데 계정에 없는 것을 준다
         */
        private fun touchPhotos(changes: List<Sent>): Set<String> {
            val attached = changes.mapNotNullTo(HashSet()) { it.content.photoHash }
            val photoHashes = attached + changes.mapNotNull { entries[it.id]?.photoHash }
            if (photoHashes.isEmpty()) return emptySet()

            val foundAll = diaryPhotoRepository.touch(userId, photoHashes, now) == photoHashes.size
            return if (foundAll || attached.isEmpty()) emptySet() else attached - diaryPhotoRepository.findTouched(userId, attached, now)
        }

        /** 잘못된 것 하나 때문에 나머지까지 막히지 않게, 받을 수 없는 장만 이유와 함께 돌려준다 */
        private fun <T : Any> orReject(id: String, action: () -> T): T? =
            try {
                action()
            } catch (e: IllegalArgumentException) {
                rejected += DiaryRejectionResponse(id, e.message ?: "받을 수 없는 장입니다")
                null
            }
    }

    companion object {
        /** 한 번에 주는 장 수. 넘으면 나눠 준다 */
        const val PAGE_SIZE = 100

        /** 한 번에 주는 글의 크기. 한 장의 한도보다 커야 언제나 앞으로 나아간다 */
        const val PAGE_BYTES = 1024 * 1024

        /** 한 사람이 저장할 수 있는 장 수. 지운 장까지 센다 */
        const val MAX_ENTRIES = 10_000
    }
}
