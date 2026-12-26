package duit.server.domain.diary.service

import com.fasterxml.jackson.databind.JsonNode
import duit.server.application.security.DeviceSession
import duit.server.domain.diary.DiaryApi
import duit.server.domain.diary.DiaryApi.Companion.change
import duit.server.domain.diary.DiaryApi.Companion.hashOf
import duit.server.domain.diary.DiaryApi.Companion.wrappedKey
import duit.server.domain.diary.DiaryCipher
import duit.server.domain.diary.DiaryPhone
import duit.server.domain.diary.entity.DiaryContent
import duit.server.support.MySqlIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime
import java.util.UUID

@DisplayName("잠근 일지 (MySQL) — 동시 요청")
class DiaryMySqlTest : MySqlIntegrationTestSupport() {

    @Autowired
    private lateinit var diaryPhotoService: DiaryPhotoService

    @Test
    fun `같은 장을 여러 기기가 한꺼번에 저장하면 하나만 저장하고 나머지는 그 글을 돌려받는다`() {
        repeat(5) {
            val owner = Owner(deviceCount = 6)
            // 처음 쓰는 장과 이미 있는 장을 모두 겨룬다
            for (version in 0..2) {
                val cursor = owner.devices.first().sync().cursor()
                val bodies = owner.devices.indices.map { owner.lock("${version}번 고친 뒤 기기 $it") }

                val responses = concurrently(bodies.size) { owner.devices[it].sync(change(owner.pageId, version, bodies[it]), cursor = cursor) }
                    .map { it.getOrThrow() }

                val winner = responses.indexOfFirst { it["saved"].size() == 1 }
                assertThat(responses.count { it["saved"].size() == 1 }).isEqualTo(1)
                assertThat(responses.filterIndexed { index, _ -> index != winner }).allSatisfy { response ->
                    val conflict = response["conflicts"].single()
                    assertThat(conflict["version"].intValue()).isEqualTo(version + 1)
                    assertThat(conflict["body"].binaryValue()).isEqualTo(bodies[winner])
                }
                assertThat(owner.storedPages().single()["body"].binaryValue()).isEqualTo(bodies[winner])
            }
        }
    }

    @Test
    fun `세 기기가 같은 장을 한꺼번에 이어 쓰고 합치기를 되풀이해도 쓴 글이 모두 남는다`() {
        val owner = Owner(deviceCount = 3)
        val phones = owner.devices.map { DiaryPhone(it, owner.cipher) }

        concurrently(phones.size) { index ->
            val phone = phones[index]
            repeat(LINES) { line ->
                phone.write(owner.pageId, phone.linesOf(owner.pageId) + "기기 $index 의 ${line}번째 글")
                phone.sync()
            }
        }.forEach { it.getOrThrow() }
        repeat(2) { phones.forEach { it.sync() } }

        val everything = phones.indices.flatMap { index -> List(LINES) { "기기 $index 의 ${it}번째 글" } }
        assertThat(phones.first().linesOf(owner.pageId)).containsExactlyInAnyOrderElementsOf(everything)
        assertThat(phones).allSatisfy { assertThat(it.diary()).isEqualTo(phones.first().diary()) }
        assertThat(phones.sumOf { it.mergeCount }).isPositive()
    }

    @Test
    fun `받는 요청과 보내는 요청이 겹쳐도 cursor 뒤에 빠지는 장이 없다`() {
        val owner = Owner(deviceCount = 2)
        val (writer, reader) = owner.devices
        val ids = List(60) { owner.cipher.entryId("NURSE", "day-$it") }
        val received = HashSet<String>()

        concurrently(2) { index ->
            if (index == 0) ids.forEach { writer.sync(change(it, 0, owner.lock("글"))) }
            else {
                var cursor: String? = null
                while (received.size < ids.size) {
                    val response = reader.sync(cursor = cursor)
                    response["entries"].mapTo(received) { it["id"].textValue() }
                    cursor = response.cursor()
                }
            }
        }.forEach { it.getOrThrow() }

        assertThat(received).containsExactlyInAnyOrderElementsOf(ids)
    }

    @Test
    fun `끄기와 저장이 겹쳐도 끈 뒤에 장과 사진이 남지 않는다`() {
        repeat(8) { round ->
            val owner = Owner(deviceCount = 4)
            owner.devices.first().sync(change(owner.pageId, 0, owner.lock("글")))

            val statuses = concurrently(owner.devices.size) { index ->
                val device = owner.devices[index]
                when (index) {
                    0 -> {
                        Thread.sleep(round * 3L)
                        listOf(device.turnOff())
                    }
                    1 -> List(10) { photo -> device.putPhoto(owner.cipher.lockPhoto("$round-$photo".toByteArray())) }
                    else -> List(10) { page ->
                        device.requestSync(listOf(change(owner.cipher.entryId("NURSE", "$index-$page"), 0, owner.lock("글"))))
                    }
                }.map { it.status() }
            }.map { it.getOrThrow() }

            assertThat(statuses.first()).containsExactly(204)
            assertThat(statuses.drop(1).flatten()).isSubsetOf(200, 204, 409)
            assertThat(owner.countRows()).isEqualTo(mapOf("DiaryVault" to 0L, "DiaryEntry" to 0L, "DiaryPhoto" to 0L))
        }
    }

    @Test
    fun `여러 기기가 한꺼번에 처음 켜면 하나만 켜지고 나머지는 이미 켰다고 안다`() {
        repeat(5) {
            val userId = createUser()
            val devices = List(6) { diaryOf(userId, createDevice(userId), UUID.randomUUID().toString()) }

            val statuses = concurrently(devices.size) { devices[it].turnOn(passwordKey = wrappedKey(it)).status() }.map { it.getOrThrow() }

            assertThat(statuses.sorted()).containsExactly(201, 409, 409, 409, 409, 409)
            val winner = statuses.indexOf(201)
            val vaults = devices.map { it.getVault().json() }
            assertThat(vaults.map { it["vaultId"].textValue() }.distinct()).hasSize(1)
            assertThat(vaults.map { it["open"].booleanValue() }).isEqualTo(devices.indices.map { it == winner })
            assertThat(vaults.first()["passwordKey"]["salt"].binaryValue()).isEqualTo(wrappedKey(winner)["salt"])
        }
    }

    @Test
    fun `응답을 기다리다 다시 보낸 켜기가 겹쳐도 모두 같은 일지를 받는다`() {
        val userId = createUser()
        val device = diaryOf(userId, createDevice(userId), UUID.randomUUID().toString())

        val statuses = concurrently(5) { device.turnOn().status() }.map { it.getOrThrow() }

        assertThat(statuses).containsOnly(201)
        assertThat(device.getVault().json()["keyVersion"].intValue()).isEqualTo(1)
    }

    @Test
    fun `여러 회원이 한꺼번에 켜고 쓰고 꺼도 서로 막지 않는다`() {
        val owners = List(8) { createUser().let { userId -> diaryOf(userId, createDevice(userId), UUID.randomUUID().toString()) } }

        val statuses = concurrently(owners.size) { index ->
            val device = owners[index]
            List(5) {
                listOf(
                    device.turnOn(),
                    device.requestSync(listOf(change("page-of-many-people", 0, ByteArray(100) { 1 }))),
                    device.turnOff(),
                ).map { it.status() }
            }
        }.map { it.getOrThrow() }

        assertThat(statuses).allSatisfy { rounds -> assertThat(rounds).containsOnly(listOf(201, 200, 204)) }
    }

    @Test
    fun `비밀번호를 여러 기기에서 한꺼번에 바꾸면 하나만 바뀐다`() {
        val owner = Owner(deviceCount = 5)

        val statuses = concurrently(5) { owner.devices[it].changeKeys(keyVersion = 1, passwordKey = wrappedKey(10 + it)).status() }
            .map { it.getOrThrow() }

        assertThat(statuses.sorted()).containsExactly(200, 409, 409, 409, 409)
        val vault = owner.devices.first().getVault().json()
        assertThat(vault["keyVersion"].intValue()).isEqualTo(2)
        assertThat(vault["passwordKey"]["salt"].binaryValue()).isEqualTo(wrappedKey(10 + statuses.indexOf(200))["salt"])
    }

    @Test
    fun `쓰지 않는 사진을 지우는 사이에 장에 붙인 사진은 지우지 않고, 먼저 지웠으면 붙이지 않는다`() {
        val owner = Owner(deviceCount = 1)
        val device = owner.devices.single()
        repeat(12) { round ->
            val photo = owner.cipher.lockPhoto("사진 $round".toByteArray())
            device.putPhoto(photo).andExpect(status().isNoContent)
            ageAllPhotos(owner.userId)
            val id = owner.cipher.entryId("NURSE", "$round")

            val (attached, _) = concurrently(3) { index ->
                if (index == 0) device.sync(change(id, 0, owner.lock("글"), hashOf(photo)))["saved"].size() == 1
                else diaryPhotoService.deleteUnused() >= 0
            }.map { it.getOrThrow() }

            assertThat(device.getPhoto(hashOf(photo)).status()).isEqualTo(if (attached) 200 else 404)
        }
    }

    @Test
    fun `가장 긴 장과 가장 큰 사진도 그대로 저장하고, 장의 ID 는 대소문자를 구분한다`() {
        val owner = Owner(deviceCount = 1)
        val device = owner.devices.single()
        val longest = ByteArray(DiaryContent.MAX_BODY_BYTES) { (it * 31).toByte() }.also { it[0] = 1 }
        val largest = ByteArray(DiaryPhotoService.MAX_BYTES) { (it * 17).toByte() }.also { it[0] = 1 }

        device.putPhoto(largest).andExpect(status().isNoContent)
        device.sync(change("a".repeat(43), 0, longest, hashOf(largest)), change("A".repeat(43), 0, owner.lock("다른 장")))

        assertThat(device.getPhoto(hashOf(largest)).andReturn().response.contentAsByteArray).isEqualTo(largest)
        val pages = device.sync()["entries"].associate { it["id"].textValue() to it["body"].binaryValue() }
        assertThat(pages).hasSize(2)
        assertThat(pages["a".repeat(43)]).isEqualTo(longest)
    }

    @Test
    fun `백업에서 되살린 뒤에 하는 SQL 을 돌리면 앞서 받은 cursor 를 쓰지 않고 처음부터 다시 맞춘다`() {
        val owner = Owner(deviceCount = 1)
        val device = owner.devices.single()
        val cursor = device.sync(change(owner.pageId, 0, owner.lock("글"))).cursor()
        assertThat(device.sync(cursor = cursor)["reset"].booleanValue()).isFalse()

        // rules/duty-space.md "잠근 일지 > 운영" 의 문장 그대로다
        transactionTemplate.executeWithoutResult {
            entityManager.createNativeQuery("UPDATE diary_vaults SET epoch = UNIX_TIMESTAMP(NOW(3)) * 1000 WHERE user_id = :userId")
                .setParameter("userId", owner.userId).executeUpdate()
        }

        val response = device.sync(cursor = cursor)
        assertThat(response["reset"].booleanValue()).isTrue()
        assertThat(response["entries"].single()["id"].textValue()).isEqualTo(owner.pageId)
        assertThat(response.cursor().substringBefore('.').toLong(36)).isCloseTo(System.currentTimeMillis(), within(60_000L))
    }

    /** 일지를 켜고 모든 기기에서 열어 둔 사람 */
    private inner class Owner(deviceCount: Int) {
        val userId = createUser()
        private val vaultId = UUID.randomUUID().toString()
        val cipher = DiaryCipher(vaultId)
        val pageId = cipher.entryId("NURSE", "2026-12-26")
        val devices = List(deviceCount) { diaryOf(userId, createDevice(userId), vaultId) }

        init {
            devices.first().turnOn().andExpect(status().isCreated)
            devices.drop(1).forEach { it.open().andExpect(status().isNoContent) }
        }

        fun lock(text: String): ByteArray = cipher.lockEntry(pageId, text)

        fun storedPages(): List<JsonNode> = devices.first().sync()["entries"].toList()

        fun countRows(): Map<String, Long> = listOf("DiaryVault", "DiaryEntry", "DiaryPhoto").associateWith { entity ->
            entityManager.createQuery("SELECT COUNT(e) FROM $entity e WHERE e.user.id = :userId", Long::class.javaObjectType)
                .setParameter("userId", userId).singleResult
        }
    }

    private fun ageAllPhotos(userId: Long) = transactionTemplate.executeWithoutResult {
        entityManager.createQuery("UPDATE DiaryPhoto p SET p.uploadedAt = :at WHERE p.id.userId = :userId")
            .setParameter("at", LocalDateTime.now().minusDays(2)).setParameter("userId", userId).executeUpdate()
    }

    private fun diaryOf(userId: Long, device: DeviceSession, vaultId: String) =
        DiaryApi(mockMvc, objectMapper, authHeader(userId, device), vaultId)

    private fun JsonNode.cursor(): String = this["cursor"].textValue()

    private fun ResultActions.status(): Int = andReturn().response.status

    companion object {
        private const val LINES = 15
    }
}
