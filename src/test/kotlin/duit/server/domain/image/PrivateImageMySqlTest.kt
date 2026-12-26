package duit.server.domain.image

import duit.server.domain.image.repository.PrivateImageRepository
import duit.server.support.MySqlIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.Limit
import java.time.LocalDateTime

@DisplayName("올린 그림 (MySQL)")
class PrivateImageMySqlTest : MySqlIntegrationTestSupport() {

    @Autowired
    private lateinit var privateImageRepository: PrivateImageRepository

    @Test
    fun `큰 그림도 그대로 저장하고, 같은 그림을 한꺼번에 올려도 한 장이다`() {
        val userId = createUser()
        val hash = "ab".repeat(32)
        val content = ByteArray(200 * 1024) { it.toByte() }

        concurrently(4) { transactionTemplate.execute { privateImageRepository.upsert(userId, hash, content, LocalDateTime.now()) } }
            .forEach { it.getOrThrow() }

        assertThat(privateImageRepository.countByUserId(userId)).isEqualTo(1)
        assertThat(privateImageRepository.findAll().single { it.id.userId == userId }.content).isEqualTo(content)
    }

    @Test
    fun `쓰지 않는 그림을 찾고, 그사이 다시 올린 그림은 지우지 않는다`() {
        val userId = createUser()
        val yesterday = LocalDateTime.now().minusDays(1)
        listOf("aa", "bb").forEach { hash ->
            transactionTemplate.execute { privateImageRepository.upsert(userId, hash.repeat(32), ByteArray(1), yesterday.minusHours(1)) }
        }

        val unused = privateImageRepository.findUnused(yesterday, setOf("dDays"), Limit.of(1_000)).filter { it.userId == userId }
        assertThat(unused).hasSize(2)

        transactionTemplate.execute { privateImageRepository.upsert(userId, "aa".repeat(32), ByteArray(1), LocalDateTime.now()) }
        val deleted = transactionTemplate.execute { unused.sumOf { privateImageRepository.deleteUnused(it, yesterday) } }

        assertThat(deleted).isEqualTo(1)
        assertThat(privateImageRepository.countByUserId(userId)).isEqualTo(1)
    }
}
