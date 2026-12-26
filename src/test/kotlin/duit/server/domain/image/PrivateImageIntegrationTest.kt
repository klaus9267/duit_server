package duit.server.domain.image

import duit.server.domain.image.service.PrivateImageService
import duit.server.domain.sync.dto.SyncChangeRequest
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.service.SyncLedger
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.security.MessageDigest
import java.time.LocalDateTime
import java.util.HexFormat

@DisplayName("/api/v1/my-images - 올린 사람만 볼 수 있는 그림")
class PrivateImageIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var privateImageService: PrivateImageService

    @Autowired
    private lateinit var syncLedger: SyncLedger

    private var userId: Long = 0

    @BeforeEach
    fun setUp() {
        userId = createUser()
    }

    @Test
    fun `올린 그림을 그대로 받고, 여러 번 올려도 한 장이다`() {
        val image = webp("고양이")
        repeat(2) { upload(image).andExpect(status().isNoContent) }

        download(hashOf(image))
            .andExpect(status().isOk)
            .andExpect(content().contentType("image/webp"))
            .andExpect(content().bytes(image))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=31536000, private, immutable"))
        assertThat(countImages()).isEqualTo(1)
    }

    @Test
    fun `다른 사람은 해시를 알아도 볼 수 없다`() {
        val image = webp("고양이")
        upload(image)

        download(hashOf(image), createUser()).andExpect(status().isNotFound)
        mockMvc.perform(get("/api/v1/my-images/${hashOf(image)}")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `webp 가 아니거나, 너무 크거나, 내용이 해시와 다르면 400`() {
        upload("GIF89a 그림".toByteArray()).andExpectMessage("webp 그림만 올릴 수 있습니다")
        upload(webp("가".repeat(PrivateImageService.MAX_BYTES))).andExpectMessage("그림은 200KB까지 올릴 수 있습니다")
        upload(webp("고양이"), hash = hashOf(webp("강아지"))).andExpectMessage("그림의 내용이 주소의 해시와 다릅니다")
        upload(webp("고양이"), hash = "a").andExpectMessage("그림의 해시가 아닙니다")
        assertThat(countImages()).isZero()
    }

    @Test
    fun `정해진 수를 넘으면 409, 이미 있는 그림은 다시 올릴 수 있다`() {
        val images = List(PrivateImageService.MAX_IMAGES) { webp("그림 $it") }
        images.forEach { upload(it).andExpect(status().isNoContent) }

        upload(webp("한 장 더")).andExpect(status().isConflict)
        upload(images.first()).andExpect(status().isNoContent)
    }

    @Test
    fun `쓰는 줄이 없는 그림만 7일 뒤에 지운다`() {
        val used = webp("쓰는 사진")
        val unused = webp("바꾸기 전 사진")
        listOf(used, unused).forEach { upload(it) }
        useAsDDayPhoto(used)

        deleteUnusedAfter(days = 6)
        assertThat(countImages()).isEqualTo(2)

        deleteUnusedAfter(days = 8)
        download(hashOf(used)).andExpect(status().isOk)
        download(hashOf(unused)).andExpect(status().isNotFound)
    }

    @Test
    fun `오래 쓴 그림도 그만 쓴 날부터 7일 동안 남는다`() {
        val image = webp("고양이")
        upload(image)
        useAsDDayPhoto(image)
        transactionTemplate.execute {
            entityManager.createQuery("UPDATE PrivateImage i SET i.lastUsedAt = :time WHERE i.id.userId = :userId")
                .setParameter("time", LocalDateTime.now().minusMonths(1)).setParameter("userId", userId).executeUpdate()
        }

        useAsDDayPhoto(null)

        deleteUnusedAfter(days = 6)
        assertThat(countImages()).isEqualTo(1)
        deleteUnusedAfter(days = 8)
        assertThat(countImages()).isZero()
    }

    private fun deleteUnusedAfter(days: Long) = privateImageService.deleteUnused(LocalDateTime.now().plusDays(days))

    private fun useAsDDayPhoto(image: ByteArray?) {
        val now = System.currentTimeMillis()
        val value = image?.let { objectMapper.readTree("""{"date":"2027-01-15","name":"여행","image":"${hashOf(it)}"}""") }
            ?: objectMapper.nullNode()
        val change = SyncChangeRequest("main", changedAt = now, value = value)
        syncLedger.exchange(userId, deviceId = 1, SyncRequest(sentAt = now, changes = mapOf("dDays" to listOf(change))))
    }

    private fun upload(image: ByteArray, hash: String = hashOf(image)): ResultActions = mockMvc.perform(
        put("/api/v1/my-images/$hash").header("Authorization", authHeader(userId))
            .contentType(MediaType.parseMediaType("image/webp")).content(image)
    )

    private fun download(hash: String, user: Long = userId): ResultActions =
        mockMvc.perform(get("/api/v1/my-images/$hash").header("Authorization", authHeader(user)))

    private fun ResultActions.andExpectMessage(message: String) =
        andExpect(status().isBadRequest).andExpect(jsonPath("$.message").value(message))

    private fun countImages(): Long =
        entityManager.createQuery("SELECT COUNT(i) FROM PrivateImage i WHERE i.id.userId = :userId", Long::class.javaObjectType)
            .setParameter("userId", userId).singleResult

    /** 앞부분만 webp 인 그림. 서버는 그림을 펼쳐 보지 않는다 */
    private fun webp(body: String): ByteArray = "RIFF0000WEBPVP8L$body".toByteArray()

    private fun hashOf(content: ByteArray): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content))
}
