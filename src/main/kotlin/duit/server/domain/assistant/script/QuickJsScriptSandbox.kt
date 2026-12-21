package duit.server.domain.assistant.script

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

/**
 * QuickJS 를 WASM 으로, 다시 JVM 바이트코드로 옮긴 엔진(quickjs4j)으로 스크립트를 돌린다.
 *
 * 실행마다 새 엔진을 만들고(선형 메모리 상한 [ScriptLimits.memoryBytes]) 끝나면 버린다. 엔진에는 파일·네트워크·자바 객체가 없고,
 * 바깥과 닿는 길은 `duit.*` 호출 하나뿐이다 — 그 호출은 사용자 범위에 묶인 [ScriptHost] 가 받는다.
 * 실행은 이 컴포넌트의 전용 스레드에서 하고, 부른 스레드는 시간 제한을 지키며 기다리다 넘으면 실행 스레드를 끊는다.
 */
@Component
class QuickJsScriptSandbox(
    @Value("\${assistant.script.max-concurrency:4}") maxConcurrency: Int,
    /** 0 이면 대기열 없이 빈 실행 슬롯이 없을 때 바로 UNAVAILABLE */
    @Value("\${assistant.script.queue-capacity:8}") queueCapacity: Int,
) : ScriptSandbox, DisposableBean {

    private val log = LoggerFactory.getLogger(QuickJsScriptSandbox::class.java)
    private val threadNumber = AtomicInteger()

    private val executor = ThreadPoolExecutor(
        maxConcurrency,
        maxConcurrency,
        IDLE_THREAD_SECONDS,
        TimeUnit.SECONDS,
        if (queueCapacity > 0) ArrayBlockingQueue(queueCapacity) else SynchronousQueue(),
        { task ->
            Thread(null, task, "assistant-script-${threadNumber.incrementAndGet()}", WORKER_STACK_BYTES)
                .apply { isDaemon = true }
        },
        ThreadPoolExecutor.AbortPolicy(),
    ).apply { allowCoreThreadTimeOut(true) }

    override fun run(code: String, functions: List<String>, host: ScriptHost, limits: ScriptLimits): ScriptOutcome {
        val startedAt = System.nanoTime()
        functions.forEach { require(FUNCTION_NAME.matches(it)) { "스크립트 함수 이름은 영문 camelCase 여야 합니다: $it" } }
        val outcome = when {
            code.length > limits.maxCodeChars -> ScriptOutcome.Failure(
                ScriptFailureKind.CODE_TOO_LARGE,
                "코드가 너무 길어요 (${code.length}자, 최대 ${limits.maxCodeChars}자). 꼭 필요한 계산만 남겨 주세요.",
                logs = "",
                hostCalls = 0,
                elapsedMillis = 0,
            )
            else -> execute(ScriptExecution(code, functions, host, limits))
        }
        return outcome.withElapsed(Duration.ofNanos(System.nanoTime() - startedAt).toMillis())
    }

    override fun destroy() {
        executor.shutdownNow()
    }

    private fun execute(execution: ScriptExecution): ScriptOutcome {
        val task = try {
            executor.submit(Callable { execution.run() })
        } catch (e: RejectedExecutionException) {
            return execution.unavailable()
        }
        return try {
            if (execution.awaitStart(START_TIMEOUT)) {
                await(task, execution)
            } else {
                giveUp(task, execution)
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            giveUp(task, execution)
        }
    }

    private fun giveUp(task: Future<ScriptOutcome>, execution: ScriptExecution): ScriptOutcome {
        execution.abort(ScriptFailureKind.UNAVAILABLE)
        task.cancel(true)
        // 취소한 작업이 대기열 자리를 차지하지 않게 바로 뺀다
        executor.purge()
        return execution.unavailable()
    }

    private fun await(task: Future<ScriptOutcome>, execution: ScriptExecution): ScriptOutcome = try {
        task.get(execution.limits.timeout.toMillis(), TimeUnit.MILLISECONDS)
    } catch (e: TimeoutException) {
        execution.abort(ScriptFailureKind.TIMEOUT)
        try {
            task.get(ABORT_GRACE.toMillis(), TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            // 호스트 호출이 인터럽트를 무시하고 붙잡고 있다 — 슬롯은 그 호출이 끝나야 돌아온다
            task.cancel(true)
            execution.timedOut()
        }
    } catch (e: ExecutionException) {
        log.error("스크립트 실행 작업이 예외로 끝났습니다", e.cause)
        execution.unavailable()
    }

    private fun ScriptOutcome.withElapsed(millis: Long): ScriptOutcome = when (this) {
        is ScriptOutcome.Success -> copy(elapsedMillis = millis)
        is ScriptOutcome.Failure -> copy(elapsedMillis = millis)
    }

    companion object {
        private val FUNCTION_NAME = Regex("^[a-z][A-Za-z0-9]{0,40}$")

        /** 대기열에서 기다리고 엔진을 띄우는 데 쓸 수 있는 시간. 넘으면 UNAVAILABLE */
        private val START_TIMEOUT: Duration = Duration.ofSeconds(5)

        /** 시간 제한을 넘겨 실행 스레드를 끊은 뒤 정리를 기다리는 시간 */
        private val ABORT_GRACE: Duration = Duration.ofSeconds(1)

        private const val IDLE_THREAD_SECONDS = 60L

        /**
         * 실행 스레드 스택. 기본(1MB)이면 깊이 1,000 정도의 재귀에서 JVM 스택이 먼저 넘친다.
         * 넉넉히 주면 WASM 쪽 스택(약 1MB)이 먼저 넘쳐 엔진 안에서 끝나고, 재귀 깊이도 수천까지 된다.
         */
        private const val WORKER_STACK_BYTES = 16L * 1024 * 1024
    }
}
