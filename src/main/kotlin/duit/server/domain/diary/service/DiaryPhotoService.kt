package duit.server.domain.diary.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.sha256Hex
import duit.server.domain.diary.entity.DiaryEnvelope
import duit.server.domain.diary.entity.DiaryPhoto
import duit.server.domain.diary.entity.DiaryPhotoId
import duit.server.domain.diary.repository.DiaryPhotoRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.data.domain.Limit
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime

/** 일지에 붙이는 잠근 사진. 사진을 붙인 장보다 먼저 올린다. 일지를 열어 둔 기기만 올리고 받는다 */
@Service
class DiaryPhotoService(
    private val diaryPhotoRepository: DiaryPhotoRepository,
    private val diaryVaultAccess: DiaryVaultAccess,
    private val securityUtil: SecurityUtil,
) {

    @Transactional(readOnly = true)
    fun getContent(photoHash: String): ByteArray {
        val userId = securityUtil.getCurrentUserId()
        diaryVaultAccess.findOpened(userId, securityUtil.getCurrentDevice().deviceId)
        return diaryPhotoRepository.findByIdOrNull(DiaryPhotoId(userId, photoHash))?.content
            ?: throw EntityNotFoundException("사진을 찾을 수 없습니다")
    }

    /** 같은 사진을 다시 올려도 된다 */
    fun save(photoHash: String, content: ByteArray, now: LocalDateTime = LocalDateTime.now()) {
        DiaryPhoto.requireValidHash(photoHash)
        require(content.size <= MAX_BYTES) { "사진은 ${MAX_BYTES / 1024}KB까지 올릴 수 있습니다" }
        DiaryEnvelope.requireLocked(content)
        require(content.sha256Hex() == photoHash) { "사진의 내용이 주소의 해시와 다릅니다" }

        val userId = securityUtil.getCurrentUserId()
        // 일지를 끄는 요청과 겹쳐도 지운 뒤에 사진이 남지 않게 일지를 잠그고 적는다
        diaryVaultAccess.write(userId, securityUtil.getCurrentDevice().deviceId) {
            val hasRoom = diaryPhotoRepository.existsById(DiaryPhotoId(userId, photoHash)) ||
                diaryPhotoRepository.countByUserId(userId) < MAX_PHOTOS
            check(hasRoom) { "일지 사진은 ${MAX_PHOTOS}장까지 저장할 수 있습니다" }
            diaryPhotoRepository.upsert(userId, photoHash, content, now)
        }
    }

    /** 어느 장도 쓰지 않는 사진을 [CLEANUP_BATCH] 장까지 지운다. 지운 장은 되돌릴 수 있고, 되돌리는 기기에 사진이 없을 수도 있어 [UNUSED_RETENTION] 동안 남긴다. 지운 수를 준다 */
    @Transactional
    fun deleteUnused(now: LocalDateTime = LocalDateTime.now()): Int {
        val before = now.minus(UNUSED_RETENTION)
        return diaryPhotoRepository.findUnused(before, Limit.of(CLEANUP_BATCH)).sumOf { diaryPhotoRepository.deleteUnused(it, before) }
    }

    companion object {
        /** 200KB 까지의 webp 를 잠근 크기 */
        const val MAX_BYTES = 200 * 1024 + DiaryEnvelope.OVERHEAD_BYTES

        const val MAX_PHOTOS = 1_000

        /** 한 트랜잭션이 지우는 수. 사진이 커서 많이 지우면 오래 걸린다 */
        const val CLEANUP_BATCH = 100
        private val UNUSED_RETENTION: Duration = Duration.ofDays(7)
    }
}
