package duit.server.domain.diary.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.diary.dto.DiarySyncRequest
import duit.server.domain.diary.dto.DiarySyncResponse
import duit.server.domain.sync.dto.SyncCursor
import org.springframework.stereotype.Service

@Service
class DiarySyncService(
    private val diaryLedger: DiaryLedger,
    private val securityUtil: SecurityUtil,
) {

    fun sync(request: DiarySyncRequest): DiarySyncResponse {
        val userId = securityUtil.getCurrentUserId()
        val deviceId = securityUtil.getCurrentDevice().deviceId
        require(request.changes.size <= MAX_CHANGES) { "한 번에 ${MAX_CHANGES}장까지 보낼 수 있습니다" }

        return if (request.changes.isEmpty()) diaryLedger.pull(userId, deviceId, request.vaultId, SyncCursor.parseOrNull(request.cursor))
        else diaryLedger.exchange(userId, deviceId, request)
    }

    companion object {
        const val MAX_CHANGES = 100
    }
}
