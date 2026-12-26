package duit.server.domain.wake

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import duit.server.domain.sync.repository.SyncDocumentRepository
import duit.server.domain.sync.service.SyncKeys
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

@Component
class WakeAlarmSettingsReader(
    private val syncDocumentRepository: SyncDocumentRepository,
    private val objectMapper: ObjectMapper,
) {

    /** 한 번도 고치지 않아 앱의 기본값을 쓰는 회원은 빠진다 */
    @Transactional(readOnly = true)
    fun read(userIds: Collection<Long>): Map<Long, WakeAlarmSettings> {
        if (userIds.isEmpty()) return emptyMap()
        return syncDocumentRepository.findBodies(userIds, WakeAlarmDocuments.SETTINGS, SyncKeys.ONLY)
            .associate { (userId, body) -> userId to objectMapper.readValue(body) }
    }
}
