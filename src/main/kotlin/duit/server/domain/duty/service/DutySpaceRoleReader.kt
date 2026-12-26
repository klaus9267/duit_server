package duit.server.domain.duty.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import duit.server.domain.sync.repository.SyncDocumentRepository
import duit.server.domain.sync.service.SyncKeys
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/** 근무 공간에서 고른 역할 (간호사, 간호학생, 입사를 기다리는 사람) */
@Component
class DutySpaceRoleReader(
    private val syncDocumentRepository: SyncDocumentRepository,
    private val objectMapper: ObjectMapper,
) {

    /** 아직 고르지 않은 회원은 빠진다 */
    @Transactional(readOnly = true)
    fun read(userIds: Collection<Long>): Map<Long, DutySpaceRole> {
        if (userIds.isEmpty()) return emptyMap()
        return syncDocumentRepository.findBodies(userIds, DutyDocuments.SETTINGS, SyncKeys.ONLY)
            .mapNotNull { (userId, body) -> objectMapper.readValue<DutySpaceSettings>(body).role?.let { userId to it } }
            .toMap()
    }
}
