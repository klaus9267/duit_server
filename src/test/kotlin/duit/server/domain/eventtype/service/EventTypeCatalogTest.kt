package duit.server.domain.eventtype.service

import duit.server.domain.eventtype.entity.EventType
import duit.server.domain.eventtype.repository.EventTypeRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

@DisplayName("행사 유형 목록 캐시")
class EventTypeCatalogTest {

    private val repository = mockk<EventTypeRepository>()

    /** DB 의 유형 목록. 바꾸면 다음 읽기부터 보인다 */
    private var rows: List<EventType> = listOf(type("CONFERENCE", 10), type("ETC", 110))
    private var databaseDown = false

    private var now = 1_000_000_000L
    private val queued = ArrayDeque<Runnable>()
    private val catalog = EventTypeCatalog(repository, mockk<PlatformTransactionManager>(relaxed = true), queued::addLast) { now }

    init {
        every { repository.findAllOrdered() } answers {
            if (databaseDown) throw DataAccessResourceFailureException("DB 연결 실패")
            rows
        }
    }

    @AfterEach
    fun clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization()
    }

    private fun type(code: String, order: Int, name: String = "$code 이름") =
        EventType(code = code, name = name, description = "$code 설명", displayOrder = order)

    private fun codes() = catalog.snapshot().types.map { it.code }

    private fun runQueued() {
        while (queued.isNotEmpty()) queued.removeFirst().run()
    }

    @Test
    fun `처음 읽은 목록을 TTL 동안 그대로 쓴다`() {
        assertThat(codes()).containsExactly("CONFERENCE", "ETC")
        rows = rows + type("INTERNSHIP", 95)
        now += EventTypeCatalog.TTL_NANOS - 1

        assertThat(codes()).containsExactly("CONFERENCE", "ETC")
        assertThat(queued).isEmpty()
        verify(exactly = 1) { repository.findAllOrdered() }
    }

    @Nested
    @DisplayName("TTL 이 지나면")
    inner class Expired {

        @Test
        fun `요청은 직전 목록을 바로 받고, 다시 읽기는 뒤에서 한 번만 돈다`() {
            codes()
            rows = rows + type("INTERNSHIP", 95)
            now += EventTypeCatalog.TTL_NANOS

            assertThat(codes()).containsExactly("CONFERENCE", "ETC")
            assertThat(codes()).containsExactly("CONFERENCE", "ETC")
            assertThat(queued).hasSize(1)

            runQueued()

            assertThat(codes()).containsExactly("CONFERENCE", "INTERNSHIP", "ETC")
            verify(exactly = 2) { repository.findAllOrdered() }
        }

        @Test
        fun `뒤에서 읽다 실패하면 직전 목록을 쓰고 5초 뒤 다시 읽는다`() {
            codes()
            now += EventTypeCatalog.TTL_NANOS
            databaseDown = true
            codes()
            runQueued()

            now += EventTypeCatalog.RETRY_AFTER_FAILURE_NANOS - 1
            assertThat(codes()).containsExactly("CONFERENCE", "ETC")
            assertThat(queued).isEmpty()

            databaseDown = false
            rows = rows + type("INTERNSHIP", 95)
            now += 1
            codes()
            runQueued()

            assertThat(codes()).containsExactly("CONFERENCE", "INTERNSHIP", "ETC")
        }
    }

    @Nested
    @DisplayName("이 서버에서 유형을 바꾸면")
    inner class Invalidated {

        @Test
        fun `바로 다음 요청이 새 목록을 읽는다`() {
            codes()
            rows = rows + type("INTERNSHIP", 95)

            catalog.invalidate()

            assertThat(codes()).containsExactly("CONFERENCE", "INTERNSHIP", "ETC")
            assertThat(queued).isEmpty()
        }

        @Test
        fun `트랜잭션 안에서는 커밋된 뒤에 버린다`() {
            codes()
            rows = rows + type("INTERNSHIP", 95)
            TransactionSynchronizationManager.initSynchronization()

            catalog.invalidateAfterCommit()
            assertThat(codes()).containsExactly("CONFERENCE", "ETC")

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit)
            assertThat(codes()).containsExactly("CONFERENCE", "INTERNSHIP", "ETC")
        }

        @Test
        fun `롤백되면 버리지 않는다`() {
            codes()
            TransactionSynchronizationManager.initSynchronization()

            catalog.invalidateAfterCommit()
            TransactionSynchronizationManager.getSynchronizations()
                .forEach { it.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK) }
            codes()

            verify(exactly = 1) { repository.findAllOrdered() }
        }

        @Test
        fun `새로 읽다 실패하면 직전 목록을 주고, 다음 요청이 다시 읽는다`() {
            codes()
            catalog.invalidate()
            databaseDown = true

            assertThat(codes()).containsExactly("CONFERENCE", "ETC")

            databaseDown = false
            rows = rows + type("INTERNSHIP", 95)
            assertThat(codes()).containsExactly("CONFERENCE", "INTERNSHIP", "ETC")
        }
    }

    @Nested
    @DisplayName("목록에 없는 코드")
    inner class MissingCode {

        @Test
        fun `읽은 지 1초가 넘었으면 바로 다시 읽어 찾는다`() {
            codes()
            rows = rows + type("INTERNSHIP", 95, name = "인턴십·수련")
            now += EventTypeCatalog.MISS_RELOAD_INTERVAL_NANOS

            val snapshot = catalog.snapshotContaining(listOf("INTERNSHIP", "CONFERENCE"))

            assertThat(snapshot.nameOf("INTERNSHIP")).isEqualTo("인턴십·수련")
        }

        @Test
        fun `1초 안에는 다시 읽지 않는다 (없는 코드가 계속 와도 DB 를 두드리지 않는다)`() {
            codes()
            rows = rows + type("INTERNSHIP", 95)
            now += EventTypeCatalog.MISS_RELOAD_INTERVAL_NANOS - 1

            repeat(3) { assertThat(catalog.snapshotContaining(listOf("INTERNSHIP")).contains("INTERNSHIP")).isFalse() }

            verify(exactly = 1) { repository.findAllOrdered() }
        }

        @Test
        fun `다시 읽다 실패하면 있는 목록을 준다`() {
            codes()
            now += EventTypeCatalog.MISS_RELOAD_INTERVAL_NANOS
            databaseDown = true

            assertThat(catalog.snapshotContaining(listOf("INTERNSHIP")).types.map { it.code }).containsExactly("CONFERENCE", "ETC")
        }
    }

    @Nested
    @DisplayName("처음 읽기")
    inner class FirstLoad {

        @Test
        fun `실패하면 오류를 내고, 다음 요청이 다시 읽는다`() {
            databaseDown = true
            assertThatThrownBy { catalog.snapshot() }.isInstanceOf(DataAccessResourceFailureException::class.java)

            databaseDown = false
            assertThat(codes()).containsExactly("CONFERENCE", "ETC")
        }

        @Test
        fun `유형이 하나도 없으면 409 가 아니라 서버 오류다`() {
            rows = emptyList()

            assertThatThrownBy { catalog.snapshot() }
                .isNotInstanceOf(IllegalStateException::class.java)
                .isNotInstanceOf(IllegalArgumentException::class.java)
                .hasMessageContaining("event_types")
        }

        @Test
        fun `warmUp 이 실패해도 애플리케이션 시작을 막지 않는다`() {
            databaseDown = true

            catalog.warmUp()

            databaseDown = false
            assertThat(codes()).containsExactly("CONFERENCE", "ETC")
        }
    }
}
