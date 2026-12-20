package duit.server.domain.assistant.script

import java.time.Duration

/**
 * AI 비서가 직접 짠 자바스크립트를 격리된 곳에서 돌린다. 스크립트가 할 수 있는 일은 [ScriptHost] 로 넘긴 함수 호출과 계산뿐이다
 * (파일·네트워크·자바 객체에 닿지 못한다). 호출마다 새 엔진을 만든다 — 사용자 사이에 상태가 남지 않는다.
 */
interface ScriptSandbox {
    /**
     * @param code 함수 본문. 마지막에 `return` 한 값(JSON 으로 바꿀 수 있는 값)이 결과다
     * @param functions 스크립트에서 `duit.<이름>(args)` 로 부를 함수 이름들 (영문 camelCase)
     */
    fun run(code: String, functions: List<String>, host: ScriptHost, limits: ScriptLimits = ScriptLimits()): ScriptOutcome
}

/**
 * 스크립트의 `duit.<function>(args)` 호출을 받는다. 인자와 결과는 JSON 문자열이다.
 * 실패를 스크립트에 알리려면 [ScriptHostException] 을 던진다 (스크립트에서는 Error 로 잡힌다).
 * 구현은 호출한 사용자 범위에 묶여 있어야 한다 — 스크립트가 사용자를 고를 방법은 없다.
 */
fun interface ScriptHost {
    fun call(function: String, argsJson: String): String
}

class ScriptHostException(message: String) : RuntimeException(message)

data class ScriptLimits(
    /** 실행 시간 (컴파일 포함) */
    val timeout: Duration = Duration.ofSeconds(3),
    /** 스크립트 엔진(WASM) 메모리 상한 */
    val memoryBytes: Long = 48L * 1024 * 1024,
    /** 한 번 실행에서 [ScriptHost] 를 부를 수 있는 횟수 */
    val maxHostCalls: Int = 40,
    val maxCodeChars: Int = 12_000,
    /** 결과 JSON 길이 상한. 넘으면 실패로 돌려 모델이 결과를 줄이게 한다 */
    val maxResultChars: Int = 24_000,
    /** console.log 로 남긴 글 상한. 넘친 부분은 자른다 */
    val maxLogChars: Int = 4_000,
)

sealed interface ScriptOutcome {
    val logs: String
    val hostCalls: Int
    val elapsedMillis: Long

    data class Success(
        /** `return` 한 값의 JSON. 반환값이 없으면 `null` */
        val resultJson: String,
        override val logs: String,
        override val hostCalls: Int,
        override val elapsedMillis: Long,
    ) : ScriptOutcome

    data class Failure(
        val kind: ScriptFailureKind,
        /** 모델이 고칠 수 있게 쓴 설명 (줄 번호가 있으면 담는다). 서버 내부 정보는 담지 않는다 */
        val message: String,
        override val logs: String,
        override val hostCalls: Int,
        override val elapsedMillis: Long,
    ) : ScriptOutcome
}

enum class ScriptFailureKind {
    CODE_TOO_LARGE,
    SYNTAX,
    RUNTIME,
    TIMEOUT,
    MEMORY,
    HOST_CALL_LIMIT,
    RESULT_TOO_LARGE,

    /** 엔진을 띄우지 못했거나 실행 슬롯이 없다 (잠시 뒤 다시) */
    UNAVAILABLE,
}
