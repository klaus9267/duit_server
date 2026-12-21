package duit.server.domain.assistant.script

import io.roastedroot.quickjs4j.core.Builtins
import io.roastedroot.quickjs4j.core.Engine
import io.roastedroot.quickjs4j.core.GuestException
import io.roastedroot.quickjs4j.core.HostFunction
import org.slf4j.LoggerFactory
import run.endive.runtime.ByteArrayMemory
import run.endive.runtime.WasmInterruptedException
import run.endive.runtime.WasmRuntimeException
import run.endive.wasm.WasmEngineException
import run.endive.wasm.types.MemoryLimits
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import run.endive.log.Logger as EndiveLogger

/**
 * 스크립트 한 번의 실행. 엔진·로그·호출 수는 이 실행에만 속하고 끝나면 엔진째 버린다.
 * [run] 은 샌드박스 전용 스레드에서, [abort]·[awaitStart] 는 기다리는 쪽 스레드에서 부른다.
 */
internal class ScriptExecution(
    code: String,
    functions: List<String>,
    private val host: ScriptHost,
    val limits: ScriptLimits,
) {
    private val functions = functions.toSet()
    private val source = ScriptSource(code, functions, limits)
    private val logs = ScriptLogs(limits.maxLogChars)
    private val engineErrors = BoundedOutput(ENGINE_OUTPUT_BYTES)
    private val hostCalls = AtomicInteger()
    private val started = CountDownLatch(1)

    private val lock = Any()
    private var worker: Thread? = null
    private var finished = false

    @Volatile
    private var abortKind: ScriptFailureKind? = null

    @Volatile
    private var hostLimitHit = false

    @Volatile
    private var report: Report? = null

    private var compiling = false
    private var lineOffset = 0

    fun run(): ScriptOutcome {
        var engine: Engine? = null
        return try {
            val buildStartedAt = System.nanoTime()
            engine = newEngine()
            log.debug("스크립트 엔진 준비 {}ms", Duration.ofNanos(System.nanoTime() - buildStartedAt).toMillis())
            lineOffset = engine.jsPreludeLineCount() + source.preludeLines
            begin()
            compiling = true
            val compiled = engine.compile(source.text)
            compiling = false
            engine.exec(compiled)
            completed()
        } catch (t: Throwable) {
            failed(t)
        } finally {
            end()
            engine?.let { runCatching { it.close() } }
        }
    }

    /** 시간을 재는 구간(컴파일·실행)이 시작되거나, 그 전에 끝나면 true */
    fun awaitStart(timeout: Duration): Boolean = started.await(timeout.toMillis(), TimeUnit.MILLISECONDS)

    /** 실행을 멈춘다. 이미 끝났으면 결과에 영향이 없다 */
    fun abort(kind: ScriptFailureKind) {
        synchronized(lock) {
            if (abortKind == null) abortKind = kind
            if (!finished) worker?.interrupt()
        }
    }

    fun unavailable() = failure(ScriptFailureKind.UNAVAILABLE)

    fun timedOut() = failure(ScriptFailureKind.TIMEOUT)

    private fun begin() {
        synchronized(lock) {
            abortKind?.let { throw ScriptAbort(it) }
            worker = Thread.currentThread()
        }
        started.countDown()
    }

    private fun end() {
        synchronized(lock) {
            finished = true
            worker = null
        }
        // abort 가 남긴 인터럽트가 다음 작업으로 새지 않게 지운다
        Thread.interrupted()
        started.countDown()
    }

    private fun newEngine(): Engine = Engine.builder()
        .addBuiltins(
            Builtins.builder(ScriptSource.HOST_MODULE)
                .add(hostFunction("call", 2, RawJson::class.java) { call(it[0], it[1]) })
                .add(hostFunction("log", 2) { logs.add(it[0], it[1]) })
                .add(hostFunction("done", 1) { settle(Report.Done(it[0])) })
                .add(hostFunction("fail", 3) { settle(Report.Thrown(it[0], it[1], it[2])) })
                .add(hostFunction("tooLarge", 1) { settle(Report.TooLarge(it[0].toIntOrNull() ?: 0)) })
                .add(hostFunction("unserializable", 1) { settle(Report.Unserializable(it[0])) })
                .build()
        )
        .withJsonCodec(ScriptJsonCodec)
        .withMemoryFactory { declared -> ByteArrayMemory(capped(declared)) }
        .withStdout(BoundedOutput(ENGINE_OUTPUT_BYTES))
        .withStderr(engineErrors)
        .withLogger(QuietLogger)
        .build()

    private fun capped(declared: MemoryLimits): MemoryLimits {
        val pages = (limits.memoryBytes / WASM_PAGE_BYTES)
            .coerceIn(declared.initialPages().toLong(), declared.maximumPages().toLong())
        return MemoryLimits(declared.initialPages(), pages.toInt())
    }

    private fun call(function: String, argsJson: String): RawJson {
        checkAbort()
        if (hostCalls.get() >= limits.maxHostCalls) {
            // 한 번은 JS 예외로 알리고, 그걸 잡고 또 부르면 실행을 끝낸다. 어느 쪽이든 결과는 HOST_CALL_LIMIT 다
            if (hostLimitHit) throw ScriptAbort(ScriptFailureKind.HOST_CALL_LIMIT)
            hostLimitHit = true
            return ScriptJsonCodec.failure("duit 함수는 한 번 실행에 ${limits.maxHostCalls}번까지만 부를 수 있어요")
        }
        if (function !in functions) return ScriptJsonCodec.failure("duit.$function 은(는) 없는 함수예요")
        hostCalls.incrementAndGet()
        val value = try {
            host.call(function, argsJson)
        } catch (e: ScriptHostException) {
            checkAbort()
            return ScriptJsonCodec.failure(e.message ?: "요청을 처리하지 못했어요")
        } catch (e: InterruptedException) {
            checkAbort()
            Thread.currentThread().interrupt()
            throw ScriptAbort(ScriptFailureKind.UNAVAILABLE)
        } catch (e: Exception) {
            checkAbort()
            log.warn("스크립트의 duit.{} 호출을 처리하지 못했습니다", function, e)
            return ScriptJsonCodec.failure(internalError(function))
        }
        checkAbort()
        return ScriptJsonCodec.success(value) ?: run {
            log.warn("duit.{} 이(가) JSON 이 아닌 값을 돌려줬습니다", function)
            ScriptJsonCodec.failure(internalError(function))
        }
    }

    private fun checkAbort() {
        abortKind?.let { throw ScriptAbort(it) }
    }

    private fun settle(result: Report) {
        if (report == null) report = result
    }

    private fun completed(): ScriptOutcome {
        abortKind?.let { return failure(it) }
        if (hostLimitHit) return failure(ScriptFailureKind.HOST_CALL_LIMIT)
        return when (val result = report) {
            is Report.Done -> when {
                result.json.length > limits.maxResultChars -> resultTooLarge(result.json.length)
                else -> ScriptOutcome.Success(result.json, logs.text(), hostCalls.get(), 0)
            }
            is Report.TooLarge -> resultTooLarge(result.length)
            is Report.Unserializable -> failure(
                ScriptFailureKind.RUNTIME,
                "return 한 값을 JSON 으로 바꾸지 못했어요 (${result.message}). 순환 참조·BigInt 없이 객체·배열·문자열·숫자로 돌려주세요.",
            )
            is Report.Thrown -> thrown(result)
            null -> failure(ScriptFailureKind.RUNTIME, PENDING_MESSAGE)
        }
    }

    private fun thrown(error: Report.Thrown): ScriptOutcome = when {
        error.name == "InternalError" && error.message == "out of memory" -> failure(ScriptFailureKind.MEMORY)
        error.message.contains("stack overflow") -> failure(ScriptFailureKind.RUNTIME, STACK_MESSAGE)
        else -> {
            val description = listOf(error.name, error.message).filter { it.isNotBlank() }.joinToString(": ")
                .ifEmpty { "알 수 없는 오류" }
            // QuickJS 는 return 식 안의 오류를 앞 문장 줄로 알리기도 해서 '근처'라고 쓴다
            val line = userLineOf(error.stack)?.let { " (${it}번째 줄 근처)" } ?: ""
            failure(ScriptFailureKind.RUNTIME, description + line)
        }
    }

    private fun failed(t: Throwable): ScriptOutcome {
        val kind = abortKind
            ?: t.causes().filterIsInstance<ScriptAbort>().firstOrNull()?.kind
            ?: ScriptFailureKind.HOST_CALL_LIMIT.takeIf { hostLimitHit }
        if (kind != null) return failure(kind)
        return when {
            t.isStackExhausted() -> failure(ScriptFailureKind.RUNTIME, STACK_MESSAGE)
            t is OutOfMemoryError || engineErrors.text().let { "out of memory" in it || "memory allocation" in it } ->
                failure(ScriptFailureKind.MEMORY)
            compiling && t is IllegalArgumentException -> syntaxError()
            t is WasmInterruptedException -> unavailable()
            t is GuestException || t is WasmEngineException -> {
                val detail = PANIC_VALUE.find(engineErrors.text())?.groupValues?.get(1)?.trim()
                failure(ScriptFailureKind.RUNTIME, detail?.let { "실행 중 오류: $it" } ?: "실행 중 오류가 났어요")
            }
            else -> {
                log.warn("스크립트 실행 중 예상하지 못한 오류", t)
                unavailable()
            }
        }
    }

    private fun syntaxError(): ScriptOutcome {
        val text = engineErrors.text()
        val message = PANIC_VALUE.find(text)?.groupValues?.get(1)?.trim()
            ?.removePrefix("SyntaxError: ")?.removePrefix("Error: ")
            ?: return failure(ScriptFailureKind.SYNTAX, "문법 오류가 있어요. 괄호·따옴표 짝과 문법을 확인해 주세요.")
        // QuickJS 가 주는 칸 번호는 믿을 수 없어 줄 번호만 쓴다
        val line = STACK_FRAME.find(text)?.groupValues?.get(2)?.toInt()?.minus(lineOffset)
        val location = when {
            line == null || line < 1 -> ""
            line > source.userLines -> " (코드 끝)"
            else -> " (${line}번째 줄)"
        }
        val hint = if (line != null && line > source.userLines) " — 괄호·중괄호·따옴표 짝이 맞는지 확인해 주세요" else ""
        return failure(ScriptFailureKind.SYNTAX, "문법 오류$location: $message$hint")
    }

    /** 스택에서 사용자 코드에 속한 첫 줄 번호 (eval 로 만든 코드의 줄은 건너뛴다) */
    private fun userLineOf(stack: String): Int? = STACK_FRAME.findAll(stack)
        .filterNot { it.groupValues[1].startsWith("<") }
        .map { it.groupValues[2].toInt() - lineOffset }
        .firstOrNull { it in 1..source.userLines }

    private fun resultTooLarge(length: Int) = failure(
        ScriptFailureKind.RESULT_TOO_LARGE,
        "결과가 너무 커요 (${length}자, 최대 ${limits.maxResultChars}자). 필요한 필드만 남기거나 개수를 줄여서 return 해 주세요.",
    )

    private fun failure(kind: ScriptFailureKind, message: String = defaultMessage(kind)) =
        ScriptOutcome.Failure(kind, message, logs.text(), hostCalls.get(), 0)

    private fun defaultMessage(kind: ScriptFailureKind): String = when (kind) {
        ScriptFailureKind.TIMEOUT ->
            "실행 시간이 ${limits.timeout.toKoreanSeconds()}를 넘어 멈췄어요. 끝나지 않는 반복이 없는지 보고, 불러오는 데이터나 계산을 줄여 주세요."
        ScriptFailureKind.MEMORY ->
            "메모리 한도(${limits.memoryBytes / (1024 * 1024)}MB)를 넘었어요. 큰 배열·문자열을 만들지 말고 필요한 데이터만 골라 다뤄 주세요."
        ScriptFailureKind.HOST_CALL_LIMIT ->
            "duit 함수 호출이 한 번 실행 한도(${limits.maxHostCalls}회)를 넘었어요. 앞서 받은 결과를 다시 쓰거나 조건을 넓혀 호출 수를 줄여 주세요."
        ScriptFailureKind.UNAVAILABLE -> "지금은 스크립트를 실행할 수 없어요. 잠시 뒤 다시 하거나 스크립트 없이 답해 주세요."
        else -> "스크립트를 실행하지 못했어요."
    }

    private sealed interface Report {
        data class Done(val json: String) : Report
        data class Thrown(val name: String, val message: String, val stack: String) : Report
        data class TooLarge(val length: Int) : Report
        data class Unserializable(val message: String) : Report
    }

    /** 실행을 끝내는 신호. 호스트 함수에서 던지면 JS 가 잡지 못하고 엔진 밖으로 나온다 */
    private class ScriptAbort(val kind: ScriptFailureKind) : RuntimeException(kind.name, null, false, false)

    private object QuietLogger : EndiveLogger {
        override fun log(level: EndiveLogger.Level, msg: String?, throwable: Throwable?) = Unit
        override fun isLoggable(level: EndiveLogger.Level) = false
    }

    companion object {
        private val log = LoggerFactory.getLogger(ScriptExecution::class.java)

        private const val WASM_PAGE_BYTES = 64 * 1024L
        private const val ENGINE_OUTPUT_BYTES = 64 * 1024

        /** 엔진이 stderr 에 남기는 Rust panic 문구 중 오류 내용 (`… on an `Err` value: <내용>`) */
        private val PANIC_VALUE = Regex("""`Err` value: (.*)""")
        private val STACK_FRAME = Regex("""(?m)^\s+at (?:[^\n(]*\()?([^\s()]+):(\d+):(\d+)\)?\s*$""")

        private const val STACK_MESSAGE = "호출이 너무 깊어요 (재귀가 끝나지 않거나 너무 깊어요). 재귀 대신 반복문을 써 주세요."
        private const val PENDING_MESSAGE =
            "끝나지 않는 Promise 를 기다리다 멈췄어요. setTimeout·fetch 같은 비동기 API 는 없고, duit.* 함수는 값을 바로 돌려줘요."

        private fun internalError(function: String) = "내부 오류로 duit.$function 을(를) 처리하지 못했어요"

        private fun hostFunction(
            name: String,
            arity: Int,
            returnType: Class<*> = Void::class.java,
            body: (List<String>) -> Any?,
        ) = HostFunction(name, List(arity) { String::class.java }, returnType) { args ->
            body(args.map { it as? String ?: "" })
        }

        private fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { it.cause }

        private fun Throwable.isStackExhausted() = causes().any {
            it is StackOverflowError ||
                (it is WasmEngineException && it.message?.contains("call stack exhausted") == true) ||
                // 큰 스레드 스택에서는 WASM 스택(선형 메모리 앞부분)이 먼저 넘쳐 0 아래 주소를 건드린다
                (it is WasmRuntimeException && it.message?.contains("out of bounds memory access") == true)
        }

        private fun Duration.toKoreanSeconds(): String =
            if (toMillis() % 1000 == 0L) "${toSeconds()}초" else "${toMillis() / 100 / 10.0}초"
    }
}

/** console.* 로 남긴 글. 상한을 넘으면 자르고 표시를 붙인다 */
internal class ScriptLogs(private val maxChars: Int) {
    private val text = StringBuilder()
    private var truncated = false

    @Synchronized
    fun add(level: String, line: String) {
        if (truncated) return
        val entry = buildString {
            if (text.isNotEmpty()) append('\n')
            LEVEL_PREFIX[level]?.let(::append)
            append(line)
        }
        val room = maxChars - text.length
        if (entry.length <= room) {
            text.append(entry)
        } else {
            text.append(entry, 0, room.coerceAtLeast(0))
            truncated = true
        }
    }

    @Synchronized
    fun text(): String = if (truncated) "$text\n…(로그가 ${maxChars}자를 넘어 나머지는 잘랐어요)" else text.toString()

    private companion object {
        val LEVEL_PREFIX = mapOf("warn" to "[warn] ", "error" to "[error] ")
    }
}

/** 상한까지만 담는 출력 버퍼. 엔진의 stdout·stderr 가 JVM 힙을 마구 쓰지 못하게 한다 */
internal class BoundedOutput(private val limit: Int) : ByteArrayOutputStream() {

    @Synchronized
    override fun write(b: Int) {
        if (count < limit) super.write(b)
    }

    @Synchronized
    override fun write(b: ByteArray, off: Int, len: Int) {
        super.write(b, off, len.coerceAtMost(limit - count).coerceAtLeast(0))
    }

    fun text(): String = toString(Charsets.UTF_8)
}
