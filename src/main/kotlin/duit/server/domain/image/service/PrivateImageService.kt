package duit.server.domain.image.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.image.entity.PrivateImage
import duit.server.domain.image.entity.PrivateImageId
import duit.server.domain.image.repository.PrivateImageRepository
import duit.server.domain.sync.service.SyncDocumentStore
import duit.server.infrastructure.external.file.ImageFormat
import jakarta.persistence.EntityNotFoundException
import org.springframework.data.domain.Limit
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.time.Duration
import java.time.LocalDateTime
import java.util.HexFormat

/** 올린 사람만 볼 수 있는 그림. 그림을 쓰는 값([duit.server.domain.sync.entity.SyncImageValue])보다 먼저 올린다 */
@Service
@Transactional(readOnly = true)
class PrivateImageService(
    private val privateImageRepository: PrivateImageRepository,
    private val syncDocumentStore: SyncDocumentStore,
    private val securityUtil: SecurityUtil,
) {

    fun getContent(imageHash: String): ByteArray =
        privateImageRepository.findByIdOrNull(PrivateImageId(securityUtil.getCurrentUserId(), imageHash))?.content
            ?: throw EntityNotFoundException("그림을 찾을 수 없습니다")

    /** 같은 그림을 다시 올려도 된다 */
    @Transactional
    fun save(imageHash: String, content: ByteArray, now: LocalDateTime = LocalDateTime.now()) {
        PrivateImage.requireValidHash(imageHash)
        require(content.size <= MAX_BYTES) { "그림은 ${MAX_BYTES / 1024}KB까지 올릴 수 있습니다" }
        require(ImageFormat.detect(content) == ImageFormat.WEBP) { "webp 그림만 올릴 수 있습니다" }
        require(sha256(content) == imageHash) { "그림의 내용이 주소의 해시와 다릅니다" }

        val userId = securityUtil.getCurrentUserId()
        val hasRoom = privateImageRepository.existsById(PrivateImageId(userId, imageHash)) ||
            privateImageRepository.countByUserId(userId) < MAX_IMAGES
        check(hasRoom) { "올린 그림이 너무 많습니다. 내일 다시 시도해 주세요." }
        privateImageRepository.upsert(userId, imageHash, content, now)
    }

    /** 쓰는 줄이 없는 그림을 지운다. 바꾸거나 지운 것은 되돌릴 수 있고, 되돌리는 기기에 그림이 없을 수도 있어 [UNUSED_RETENTION] 동안 남긴다 */
    @Transactional
    fun deleteUnused(now: LocalDateTime = LocalDateTime.now()): Int {
        val before = now.minus(UNUSED_RETENTION)
        return privateImageRepository.findUnused(before, syncDocumentStore.imageCollections, Limit.of(MAX_DELETIONS))
            .sumOf { privateImageRepository.deleteUnused(it, before) }
    }

    private fun sha256(content: ByteArray): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content))

    companion object {
        const val MAX_BYTES = 200 * 1024

        /** 한 사람이 쓰는 그림은 스무 장 남짓이다. 나머지는 바꾸고 지운 것이 한동안 남는 자리다 */
        const val MAX_IMAGES = 100

        private const val MAX_DELETIONS = 1_000
        private val UNUSED_RETENTION: Duration = Duration.ofDays(7)
    }
}
