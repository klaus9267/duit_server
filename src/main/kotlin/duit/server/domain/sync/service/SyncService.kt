package duit.server.domain.sync.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.device.service.LoginDeviceService
import duit.server.domain.sync.dto.SyncCursor
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.dto.SyncResponse
import org.springframework.stereotype.Service

@Service
class SyncService(
    private val syncLedger: SyncLedger,
    private val loginDeviceService: LoginDeviceService,
    private val securityUtil: SecurityUtil,
) {

    fun sync(request: SyncRequest): SyncResponse {
        val userId = securityUtil.getCurrentUserId()
        val deviceId = securityUtil.getCurrentDevice().deviceId
        val changes: List<Any?> = request.changes.values.flatten()
        require(null !in changes) { "changes 에 null 이 있습니다" }
        require(changes.size <= MAX_CHANGES) { "한 번에 ${MAX_CHANGES}건까지 보낼 수 있습니다" }

        if (request.opened) loginDeviceService.markOpened(deviceId)
        return if (request.changes.isEmpty()) syncLedger.pull(userId, SyncCursor.parseOrNull(request.cursor))
        else syncLedger.exchange(userId, deviceId, request)
    }

    companion object {
        const val MAX_CHANGES = 1_000
    }
}
