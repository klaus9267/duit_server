package duit.server.domain.assistant.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.math.BigDecimal
import java.time.Duration

/**
 * AI 비서 설정 (`assistant.*`). 값의 근거는 rules/assistant.md.
 *
 * - 컨텍스트: 공급자는 256K 토큰을 넘는 요청에 긴 컨텍스트 요금을 매긴다. 요청(프롬프트 + 최대 출력)이 [Context.windowTokens] 를
 *   넘지 않게 대화를 압축한다. 압축 요청 자체도 같은 상한 안에서 나눠 보낸다.
 * - 한도: 무료 서비스라 사용자별 하루 질문 수·비용, 서비스 전체 하루·한 달 비용에 상한을 둔다.
 */
@ConfigurationProperties("assistant")
data class AssistantProperties(
    /** 꺼져 있으면 상태 API 가 "쉬는 중" 을 주고 질문을 받지 않는다 (키가 없는 환경의 기본값) */
    val enabled: Boolean = false,
    val persona: Persona = Persona(),
    val llm: Llm = Llm(),
    val context: Context = Context(),
    val limits: Limits = Limits(),
    val script: Script = Script(),
    val run: Run = Run(),
    val links: Links = Links(),
) {
    /** 값이 서로 어긋나면(압축 기준이 창보다 크다 등) 서버를 띄우지 않는다. 운영 중에 창을 넘는 요청이 나가는 것보다 낫다 */
    init {
        val budget = context.promptBudget(llm.maxCompletionTokens)
        require(budget > 0) { "assistant.context.window-tokens 는 최대 출력과 여유를 더한 값보다 커야 합니다" }
        require(context.compactTriggerTokens < budget) { "assistant.context.compact-trigger-tokens 는 프롬프트 예산($budget)보다 작아야 합니다" }
        require(context.retainRecentTokens < context.compactTriggerTokens) { "assistant.context.retain-recent-tokens 는 압축 기준보다 작아야 합니다" }
        require(context.maxToolResultTokens in 200..budget / 4) { "assistant.context.max-tool-result-tokens 는 프롬프트 예산의 1/4 이하여야 합니다" }
        val compactionRequest = context.compactionChunkTokens + context.summaryMaxTokens * 2 + llm.maintenanceMaxCompletionTokens + COMPACTION_PROMPT_RESERVE
        require(compactionRequest <= context.windowTokens) { "압축 요청($compactionRequest 토큰)이 창을 넘을 수 있습니다. compaction-chunk-tokens 를 줄이세요" }
        require(limits.maxModelCallsPerTurn in 2..20) { "assistant.limits.max-model-calls-per-turn 은 2~20 이어야 합니다" }
        require(limits.maxInputChars in 100..20_000) { "assistant.limits.max-input-chars 는 100~20000 이어야 합니다" }
        require(run.heartbeatInterval.multipliedBy(3) <= run.staleTurnAfter) { "assistant.run.stale-turn-after 는 하트비트 간격의 3배 이상이어야 합니다" }
    }

    data class Persona(
        val name: String = "듀잇 AI",
    )

    data class Llm(
        val baseUrl: String = "https://apis.opengateway.ai/v1",
        val apiKey: String = "",
        val model: String = "deepseek/deepseek-v4.1-flash-eco",
        /** 공급자 장애 때 게이트웨이가 차례로 시도할 모델 (주 모델 포함 3개까지) */
        val fallbackModels: List<String> = emptyList(),
        val reasoningEffort: String = "high",
        /** 압축처럼 사용자가 기다리지 않는 내부 호출의 생각 깊이 */
        val maintenanceReasoningEffort: String = "low",
        /** 한 번 호출의 최대 생성 토큰 (생각 + 답). 컨텍스트 예산에서 미리 뺀다 */
        val maxCompletionTokens: Int = 16_384,
        val maintenanceMaxCompletionTokens: Int = 8_192,
        val connectTimeout: Duration = Duration.ofSeconds(10),
        /** 스트림에서 이만큼 아무것도 오지 않으면 끊는다 */
        val idleTimeout: Duration = Duration.ofSeconds(90),
        /** 한 번 호출 전체 상한 */
        val requestTimeout: Duration = Duration.ofSeconds(240),
        /** 출력 전에 실패한 호출을 다시 시도하는 횟수 */
        val maxRetries: Int = 2,
        /** 사용자 식별을 게이트웨이에 가명으로 보낼 때 쓰는 키. 비면 보내지 않는다 */
        val userIdSalt: String = "",
        /** 응답에 비용이 없을 때 쓰는 단가 (USD / 1M 토큰) */
        val promptPricePerMillion: BigDecimal = BigDecimal("0.03"),
        val cachedPromptPricePerMillion: BigDecimal = BigDecimal("0.0006"),
        val completionPricePerMillion: BigDecimal = BigDecimal("0.12"),
    )

    data class Context(
        /** 요청 하나(프롬프트 + 최대 출력)의 상한. 공급자의 긴 컨텍스트 요금 구간(256K) 아래 */
        val windowTokens: Int = 256_000,
        /** 토큰 추정 오차에 대비한 여유 */
        val safetyMarginTokens: Int = 12_000,
        /** 차례를 시작할 때 프롬프트가 이보다 크면 오래된 대화를 압축한다 */
        val compactTriggerTokens: Int = 160_000,
        /** 압축 후 원문으로 남길 최근 대화 분량 */
        val retainRecentTokens: Int = 48_000,
        /** 압축 요약의 최대 분량 */
        val summaryMaxTokens: Int = 3_000,
        /** 압축 요청 한 번에 넣을 대화 분량 (이보다 크면 여러 번 나눠 접는다) */
        val compactionChunkTokens: Int = 90_000,
        /** 도구 결과 하나가 프롬프트에서 차지할 수 있는 최대 분량 */
        val maxToolResultTokens: Int = 6_000,
        /**
         * 지난 질문들의 생각(reasoning_content)도 프롬프트에 다시 넣을지. 같은 질문 안 도구 호출 사이의 생각은 늘 돌려준다.
         * 꺼 두어도 공급자가 생각을 요구하며 거절(400)하면 서버가 알아서 켜고 다시 보낸다
         */
        val keepPastReasoning: Boolean = false,
    ) {
        /** 프롬프트가 넘으면 안 되는 크기 */
        fun promptBudget(maxCompletionTokens: Int): Int = windowTokens - maxCompletionTokens - safetyMarginTokens
    }

    data class Limits(
        val dailyMessagesPerUser: Int = 30,
        /** 가입 첫날 사용자의 하루 질문 수 (여러 계정으로 한도를 늘리는 것을 막는다) */
        val newUserDailyMessages: Int = 10,
        /** 듀잇 플러스의 하루 질문 수. 줄여도 이미 결제한 기간에는 결제할 때의 수만큼 준다 */
        val plusDailyMessages: Int = 60,
        val dailyCostPerUserUsd: BigDecimal = BigDecimal("0.05"),
        val plusDailyCostUsd: BigDecimal = BigDecimal("0.20"),
        /** 서비스 전체 한도. 듀잇 플러스가 쓴 비용은 여기에 넣지 않는다 */
        val globalDailyCostUsd: BigDecimal = BigDecimal("0.60"),
        val globalMonthlyCostUsd: BigDecimal = BigDecimal("10.00"),
        val maxInputChars: Int = 2_000,
        /** 한 차례에서 모델을 부르는 최대 횟수 (도구 호출 반복) */
        val maxModelCallsPerTurn: Int = 8,
        /** 공급자가 예산 초과·잔액 부족을 알리면 이 시간 동안 질문을 받지 않는다 */
        val providerBudgetCooldown: Duration = Duration.ofMinutes(30),
    )

    data class Script(
        val enabled: Boolean = true,
        val timeout: Duration = Duration.ofSeconds(3),
        val memoryMb: Int = 48,
        val maxHostCalls: Int = 40,
    )

    data class Links(
        /** 위젯 항목의 웹 주소 (앱은 항목 종류와 ID 로 자기 화면을 연다) */
        val webBaseUrl: String = "https://www.dutyit.net",
    )

    data class Run(
        /** 동시에 돌릴 수 있는 차례 수 (서버 한 대) */
        val maxConcurrentTurns: Int = 12,
        /** 클라이언트 연결(SSE) 유지 시간 */
        val streamTimeout: Duration = Duration.ofMinutes(6),
        val heartbeatInterval: Duration = Duration.ofSeconds(15),
        /**
         * 도는 차례는 [heartbeatInterval] 마다 잠금을 늦춘다. 이만큼 늦추지 못한 잠금은 서버가 죽은 것으로 보고 다음 질문이 가져간다
         * (배포·장애 뒤 사용자가 오래 "아직 답하는 중" 에 갇히지 않게 짧게 둔다)
         */
        val staleTurnAfter: Duration = Duration.ofSeconds(90),
        /** 서버가 내려갈 때 도는 차례를 마무리할 시간. 넘으면 끊고 받은 데까지 저장한다 */
        val shutdownGrace: Duration = Duration.ofSeconds(20),
        /** 끝난 차례를 다시 붙을 수 있게 메모리에 두는 시간 */
        val replayRetention: Duration = Duration.ofMinutes(5),
        /** 실시간 알림 연결(대화 화면을 연 기기)을 한 번에 유지하는 시간. 지나면 닫고 앱이 다시 붙는다 */
        val liveTimeout: Duration = Duration.ofMinutes(30),
        /** 한 사용자가 동시에 붙일 수 있는 실시간 알림 연결 수. 넘으면 가장 오래된 연결을 닫는다 */
        val maxLiveConnectionsPerUser: Int = 6,
    )

    companion object {
        /** 압축 요청에서 대화 조각 말고 들어가는 것 (지시문·알고 있는 기억 40개·이전 요약 머리말) */
        private const val COMPACTION_PROMPT_RESERVE = 16_000
    }
}
