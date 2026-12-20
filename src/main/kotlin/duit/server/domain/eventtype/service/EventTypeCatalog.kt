package duit.server.domain.eventtype.service

import duit.server.domain.eventtype.repository.EventTypeRepository
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

/**
 * 행사 유형 목록을 메모리에 두고 나눠 주는 곳. 행사 응답·요청 검증·필터·알림 문구가 모두 여기서 유형을 읽는다.
 *
 * - 목록은 [TTL_NANOS] 동안 쓴다. 지나면 직전 목록을 그대로 주면서 뒤에서 다시 읽는다 (요청은 DB 를 기다리지 않는다)
 * - 이 서버에서 유형을 바꾸면 커밋 뒤 목록을 버리고([invalidateAfterCommit]) 다음 요청이 새 목록을 읽는다.
 *   다른 요청이 새 목록을 읽는 중이면 잠깐([RELOAD_WAIT_MILLIS]) 기다려 그 목록을 받는다: 바꾼 뒤의 응답에 버린 목록이 섞이지 않게
 * - 다른 서버(blue-green 의 상대)에서 바꾼 것은 TTL 안에 따라온다. 목록에 없는 코드를 만나면([snapshotContaining])
 *   1초에 한 번까지 바로 다시 읽는다: 방금 만든 유형의 행사가 기타 이름으로 나가지 않게
 * - 다시 읽기는 언제나 새 읽기 전용 트랜잭션이다. 바깥 트랜잭션의 커밋 전 변경이나 오래된 스냅숏이 목록에 섞이지 않는다
 * - DB 가 잠깐 안 되면 직전 목록으로 버티고 [RETRY_AFTER_FAILURE_NANOS] 뒤 다시 읽는다
 * - 기다림에는 모두 끝이 있다. 처음 읽기도 [FIRST_LOAD_WAIT_MILLIS] 안에 못 끝나면 그 요청은 실패한다 (요청이 커넥션을 쥔 채 줄 서지 않게)
 */
@Component
class EventTypeCatalog internal constructor(
    private val eventTypeRepository: EventTypeRepository,
    transactionManager: PlatformTransactionManager,
    private val refreshExecutor: Executor,
    private val nanoTime: () -> Long,
    private val firstLoadWaitMillis: Long = FIRST_LOAD_WAIT_MILLIS,
    private val reloadWaitMillis: Long = RELOAD_WAIT_MILLIS,
) {
    @Autowired
    constructor(eventTypeRepository: EventTypeRepository, transactionManager: PlatformTransactionManager) :
        this(eventTypeRepository, transactionManager, newRefreshExecutor(), System::nanoTime)

    private val log = LoggerFactory.getLogger(javaClass)

    private val readTransaction = TransactionTemplate(transactionManager).apply {
        propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
        isReadOnly = true
    }

    private class State(val snapshot: EventTypeSnapshot, val loadedAtNanos: Long, val expiresAtNanos: Long, val generation: Long)

    @Volatile
    private var state: State? = null

    /** 이 서버에서 유형을 바꿀 때마다 오른다. 이전 값으로 읽은 목록은 버린 목록이다 */
    private val generation = AtomicLong()

    private val reloadLock = ReentrantLock()

    private val backgroundRefreshQueued = AtomicBoolean(false)

    /** 지금 쓸 목록 */
    fun snapshot(): EventTypeSnapshot {
        val current = state
        if (current == null || current.generation != generation.get()) return reloadNow(current)
        if (nanoTime() - current.expiresAtNanos >= 0) refreshInBackground()
        return current.snapshot
    }

    /**
     * [codes] 가 모두 들어 있는 목록. 없는 코드가 있으면 목록을 읽은 지 1초가 넘었을 때 한 번 다시 읽는다.
     * 그래도 없으면(지워졌거나 잘못된 코드) 있는 목록을 그대로 준다
     */
    fun snapshotContaining(codes: Collection<String>): EventTypeSnapshot {
        val current = snapshot()
        if (current.containsAll(codes)) return current
        return reloadIfOlderThan(MISS_RELOAD_INTERVAL_NANOS) ?: current
    }

    /** 유형 목록을 바꾼 트랜잭션이 커밋되면 목록을 버린다. 롤백되면 그대로 둔다 */
    fun invalidateAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidate()
            return
        }
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = invalidate()
        })
    }

    fun invalidate() {
        generation.incrementAndGet()
    }

    /** 첫 요청이 목록을 기다리지 않게 미리 읽는다. 실패해도 첫 요청이 다시 읽는다 */
    @EventListener(ApplicationReadyEvent::class)
    fun warmUp() {
        runCatching { snapshot() }.onFailure { log.warn("행사 유형 목록을 미리 읽지 못했습니다. 첫 요청에서 다시 읽습니다", it) }
    }

    @PreDestroy
    fun shutdown() {
        (refreshExecutor as? ExecutorService)?.shutdownNow()
    }

    /**
     * 처음이거나 이 서버에서 목록을 바꾼 뒤: 새 목록을 읽어 준다. 다른 요청이 읽는 중이면 그 읽기를 기다린다.
     * 바꾼 뒤라면 [reloadWaitMillis] 까지 기다리고 그래도 안 끝나면 직전 목록을 쓴다.
     * 보여 줄 목록이 아직 없으면(보통은 [warmUp] 이 끝내 두었다) [firstLoadWaitMillis] 까지 기다리고 그래도 안 되면 실패한다
     */
    private fun reloadNow(current: State?): EventTypeSnapshot {
        val waitMillis = if (current == null) firstLoadWaitMillis else reloadWaitMillis
        if (!reloadLock.tryLock(waitMillis, TimeUnit.MILLISECONDS)) {
            return current?.snapshot ?: throw EventTypeCatalogUnavailableException()
        }
        try {
            val latest = state
            if (latest != null && latest !== current && latest.generation == generation.get()) return latest.snapshot
            return load().snapshot
        } catch (e: RuntimeException) {
            if (current == null) throw e
            keepAfterFailure(current, e)
            return current.snapshot
        } finally {
            reloadLock.unlock()
        }
    }

    /** TTL 이 지난 목록을 뒤에서 다시 읽는다. 한 번에 하나만 */
    private fun refreshInBackground() {
        if (!backgroundRefreshQueued.compareAndSet(false, true)) return
        try {
            refreshExecutor.execute {
                try {
                    refreshExpired()
                } finally {
                    backgroundRefreshQueued.set(false)
                }
            }
        } catch (e: RejectedExecutionException) {
            backgroundRefreshQueued.set(false) // 종료 중
        }
    }

    private fun refreshExpired() {
        reloadLock.lock()
        try {
            val current = state ?: return
            if (nanoTime() - current.expiresAtNanos < 0) return // 그사이 다른 요청이 새로 읽었다
            try {
                load()
            } catch (e: RuntimeException) {
                keepAfterFailure(current, e)
            }
        } finally {
            reloadLock.unlock()
        }
    }

    private fun reloadIfOlderThan(maxAgeNanos: Long): EventTypeSnapshot? {
        if (!reloadLock.tryLock(reloadWaitMillis, TimeUnit.MILLISECONDS)) return null
        try {
            val latest = state
            if (latest != null && latest.generation == generation.get() && nanoTime() - latest.loadedAtNanos < maxAgeNanos) {
                return latest.snapshot
            }
            return load().snapshot
        } catch (e: RuntimeException) {
            log.warn("없는 행사 유형 코드를 확인하려고 목록을 다시 읽다가 실패했습니다", e)
            return null
        } finally {
            reloadLock.unlock()
        }
    }

    /** [reloadLock] 을 잡은 채로 부른다. 직전 목록을 [RETRY_AFTER_FAILURE_NANOS] 동안 더 쓴다 */
    private fun keepAfterFailure(current: State, e: RuntimeException) {
        log.warn("행사 유형 목록을 다시 읽지 못해 직전 목록을 씁니다", e)
        val generationNow = generation.get()
        // 이 서버에서 바꾼 뒤라면 버린 목록을 몇 초씩 더 쓰지 않는다: 다음 요청이 다시 읽는다
        if (current.generation != generationNow) return
        state = State(current.snapshot, current.loadedAtNanos, nanoTime() + RETRY_AFTER_FAILURE_NANOS, generationNow)
    }

    /** [reloadLock] 을 잡은 채로 부른다 */
    private fun load(): State {
        val loadingGeneration = generation.get()
        val types = readTransaction.execute { eventTypeRepository.findAllOrdered().map(EventTypeInfo::from) }.orEmpty()
        if (types.isEmpty()) throw EmptyEventTypeCatalogException()
        val now = nanoTime()
        return State(EventTypeSnapshot(types), now, now + TTL_NANOS, loadingGeneration).also { state = it }
    }

    /** 409 로 바뀌는 IllegalStateException 대신 500 으로 드러낸다: 요청이 아니라 서버 데이터의 문제다 */
    private class EmptyEventTypeCatalogException : RuntimeException("행사 유형이 하나도 없습니다 (event_types 마이그레이션 확인)")

    /** 처음 읽기가 [firstLoadWaitMillis] 안에 끝나지 않았다 (DB 가 느리거나 안 된다). 500 으로 드러낸다 */
    internal class EventTypeCatalogUnavailableException : RuntimeException("행사 유형 목록을 아직 읽지 못했습니다. 잠시 뒤 다시 시도해 주세요")

    companion object {
        internal val TTL_NANOS = TimeUnit.SECONDS.toNanos(30)
        internal val MISS_RELOAD_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(1)
        internal val RETRY_AFTER_FAILURE_NANOS = TimeUnit.SECONDS.toNanos(5)
        private const val FIRST_LOAD_WAIT_MILLIS = 5_000L
        private const val RELOAD_WAIT_MILLIS = 2_000L

        private fun newRefreshExecutor(): ExecutorService =
            Executors.newSingleThreadExecutor { Thread(it, "event-type-catalog-refresh").apply { isDaemon = true } }
    }
}
