package duit.server.domain.common.limit

import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/** [count] 개의 스레드가 한꺼번에 [action] 을 한다 */
internal fun <T> together(count: Int, action: () -> T): List<T> {
    val start = CountDownLatch(1)
    val executor = Executors.newFixedThreadPool(count)
    return try {
        val results = List(count) { executor.submit(Callable { start.await(); action() }) }
        start.countDown()
        results.map { it.get() }
    } finally {
        executor.shutdownNow()
    }
}
