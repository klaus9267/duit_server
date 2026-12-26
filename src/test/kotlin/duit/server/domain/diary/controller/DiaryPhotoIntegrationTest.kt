package duit.server.domain.diary.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.application.security.DeviceSession
import duit.server.domain.diary.DiaryApi
import duit.server.domain.diary.DiaryApi.Companion.change
import duit.server.domain.diary.DiaryApi.Companion.hashOf
import duit.server.domain.diary.DiaryCipher
import duit.server.domain.diary.repository.DiaryPhotoRepository
import duit.server.domain.diary.service.DiaryPhotoService
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.Limit
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

@DisplayName("/api/v1/diary/photos - 잠근 일지 사진")
class DiaryPhotoIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var diaryPhotoService: DiaryPhotoService

    @Autowired
    private lateinit var diaryPhotoRepository: DiaryPhotoRepository

    private val cipher = DiaryCipher(VAULT_ID)
    private val pageId = cipher.entryId("NURSE", "2026-12-26")

    private var userId: Long = 0
    private lateinit var phoneDevice: DeviceSession
    private lateinit var phone: DiaryApi

    @BeforeEach
    fun setUp() {
        userId = createUser()
        phoneDevice = createDevice(userId)
        phone = diaryOf(userId, phoneDevice).apply { turnOn().andExpect(status().isCreated) }
    }

    @Test
    fun `올린 사진을 일지를 연 다른 기기가 그대로 받고, 여러 번 올려도 한 장이다`() {
        val photo = photo("바다")
        repeat(2) { phone.putPhoto(photo).andExpect(status().isNoContent) }

        diaryOf(userId, createDevice(userId)).apply { open() }.getPhoto(hashOf(photo))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
            .andExpect(content().bytes(photo))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=31536000, private, immutable"))
        assertThat(countPhotos()).isEqualTo(1)
    }

    @Test
    fun `다른 회원은 해시를 알아도 404, 일지가 잠긴 기기는 409`() {
        val photo = photo("바다")
        phone.putPhoto(photo)

        val otherUserId = createUser()
        val other = diaryOf(otherUserId, createDevice(otherUserId)).apply { turnOn() }
        other.getPhoto(hashOf(photo)).andExpect(status().isNotFound)

        val locked = diaryOf(userId, createDevice(userId))
        locked.getPhoto(hashOf(photo)).andExpect(status().isConflict).andExpect(jsonPath("$.code").value("DIARY_LOCKED"))
        locked.putPhoto(photo).andExpect(status().isConflict).andExpect(jsonPath("$.code").value("DIARY_LOCKED"))
    }

    @Test
    fun `잠그지 않았거나, 너무 크거나, 내용이 해시와 다르면 400`() {
        phone.putPhoto("RIFF0000WEBPVP8L 잠그지 않은 사진".toByteArray()).andExpectBadRequest("앱에서 잠근 내용이 아닙니다")
        phone.putPhoto(cipher.lockPhoto(ByteArray(200 * 1024 + 1))).andExpectBadRequest("사진은 200KB까지 올릴 수 있습니다")
        phone.putPhoto(photo("바다"), hash = hashOf(photo("산"))).andExpectBadRequest("사진의 내용이 주소의 해시와 다릅니다")
        phone.putPhoto(photo("바다"), hash = "a").andExpectBadRequest("사진의 해시가 아닙니다")
        assertThat(countPhotos()).isZero()

        phone.putPhoto(cipher.lockPhoto(ByteArray(200 * 1024))).andExpect(status().isNoContent)
    }

    @Test
    fun `그림 형식으로 보내면 415`() {
        val photo = photo("바다")

        mockMvc.perform(
            put("/api/v1/diary/photos/${hashOf(photo)}").header("Authorization", authHeader(userId, phoneDevice))
                .contentType(MediaType.parseMediaType("image/webp")).content(photo)
        ).andExpect(status().isUnsupportedMediaType).andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"))
        assertThat(countPhotos()).isZero()
    }

    @Test
    fun `잠근 사진의 형식만 받겠다고 해도 오류는 JSON 으로 알린다`() {
        val hash = hashOf(photo("바다"))
        val locked = diaryOf(userId, createDevice(userId))

        locked.getPhoto(hash, accept = MediaType.APPLICATION_OCTET_STREAM).andExpect(status().isConflict)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON)).andExpect(jsonPath("$.code").value("DIARY_LOCKED"))
        phone.getPhoto(hash, accept = MediaType.APPLICATION_OCTET_STREAM).andExpect(status().isNotFound)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON)).andExpect(jsonPath("$.code").value("NOT_FOUND"))
    }

    @Test
    fun `1,000장을 넘으면 409, 이미 있는 사진은 다시 올릴 수 있다`() {
        val photos = List(DiaryPhotoService.MAX_PHOTOS) { photo("사진 $it") }
        photos.forEach { phone.putPhoto(it).andExpect(status().isNoContent) }

        phone.putPhoto(photo("한 장 더")).andExpect(status().isConflict)
            .andExpect(jsonPath("$.message").value("일지 사진은 1000장까지 저장할 수 있습니다"))
        phone.putPhoto(photos.first()).andExpect(status().isNoContent)
    }

    @Test
    fun `어느 장도 쓰지 않은 지 7일이 지난 사진만 지운다`() {
        val used = photo("붙인 사진")
        val unused = photo("바꾸기 전 사진")
        listOf(used, unused).forEach { phone.putPhoto(it) }
        val cursor = phone.sync(change(pageId, 0, cipher.lockEntry(pageId, "첫 야간"), hashOf(used))).cursor()
        val now = LocalDateTime.now()

        diaryPhotoService.deleteUnused(now.plusDays(7).minusHours(1))
        assertThat(countPhotos()).isEqualTo(2)

        diaryPhotoService.deleteUnused(now.plusDays(7).plusHours(1))
        phone.getPhoto(hashOf(used)).andExpect(status().isOk)
        phone.getPhoto(hashOf(unused)).andExpect(status().isNotFound)

        phone.sync(change(pageId, 1, null), cursor = cursor)
        diaryPhotoService.deleteUnused(now.plusDays(7).plusHours(1))
        assertThat(countPhotos()).isZero()
    }

    @Test
    fun `오래전에 올린 사진도 장에서 떼거나 장을 지우면 그때부터 7일은 남긴다`() {
        val otherPageId = cipher.entryId("NURSE", "2026-12-27")
        val (replaced, deleted) = listOf(photo("바꾸기 전 사진"), photo("지운 장의 사진")).onEach { phone.putPhoto(it) }
        val cursor = phone.sync(
            change(pageId, 0, cipher.lockEntry(pageId, "첫 야간"), hashOf(replaced)),
            change(otherPageId, 0, cipher.lockEntry(otherPageId, "둘째 야간"), hashOf(deleted)),
        ).cursor()
        ageAllPhotos()

        phone.sync(change(pageId, 1, cipher.lockEntry(pageId, "첫 야간")), change(otherPageId, 1, null), cursor = cursor)
        val now = LocalDateTime.now()

        diaryPhotoService.deleteUnused(now.plusDays(7).minusHours(1))
        assertThat(countPhotos()).isEqualTo(2)
        diaryPhotoService.deleteUnused(now.plusDays(7).plusHours(1))
        assertThat(countPhotos()).isZero()
    }

    @Test
    fun `지울 사진을 찾은 뒤에 장에 붙인 사진은 지우지 않는다`() {
        val photo = photo("바다")
        phone.putPhoto(photo)
        ageAllPhotos()
        val before = LocalDateTime.now().minusDays(7)
        val found = transactionTemplate.execute { diaryPhotoRepository.findUnused(before, Limit.unlimited()) }!!.filter { it.userId == userId }
        assertThat(found).hasSize(1)

        phone.sync(change(pageId, 0, cipher.lockEntry(pageId, "첫 야간"), hashOf(photo)))

        assertThat(transactionTemplate.execute { diaryPhotoRepository.deleteUnused(found.single(), before) }).isZero()
        phone.getPhoto(hashOf(photo)).andExpect(status().isOk)
    }

    @Test
    fun `붙어 있던 사진은 계정에 없어도 글을 고칠 수 있다`() {
        val photo = photo("바다")
        phone.putPhoto(photo)
        val cursor = phone.sync(change(pageId, 0, cipher.lockEntry(pageId, "첫 야간"), hashOf(photo))).cursor()
        transactionTemplate.executeWithoutResult {
            entityManager.createQuery("DELETE FROM DiaryPhoto p WHERE p.id.userId = :userId").setParameter("userId", userId).executeUpdate()
        }

        val response = phone.sync(change(pageId, 1, cipher.lockEntry(pageId, "첫 야간, 고침"), hashOf(photo)), cursor = cursor)

        assertThat(response["saved"].single()["version"].intValue()).isEqualTo(2)
    }

    /** 여드레 전에 올린 것으로 바꾼다 */
    private fun ageAllPhotos() = transactionTemplate.executeWithoutResult {
        entityManager.createQuery("UPDATE DiaryPhoto p SET p.lastUsedAt = :at WHERE p.id.userId = :userId")
            .setParameter("at", LocalDateTime.now().minusDays(8)).setParameter("userId", userId).executeUpdate()
    }

    private fun countPhotos(): Long =
        entityManager.createQuery("SELECT COUNT(p) FROM DiaryPhoto p WHERE p.id.userId = :userId", Long::class.javaObjectType)
            .setParameter("userId", userId).singleResult

    private fun photo(name: String): ByteArray = cipher.lockPhoto(name.toByteArray(), nonce = ByteArray(12))

    private fun diaryOf(user: Long, device: DeviceSession) = DiaryApi(mockMvc, objectMapper, authHeader(user, device), VAULT_ID)

    private fun JsonNode.cursor(): String = this["cursor"].textValue()

    private fun ResultActions.andExpectBadRequest(message: String) =
        andExpect(status().isBadRequest).andExpect(jsonPath("$.message").value(message))

    companion object {
        private const val VAULT_ID = "0f8fad5b-d9cb-469f-a165-70867728950e"
    }
}
