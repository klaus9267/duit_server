package duit.server.domain.assistant.service

import duit.server.application.common.ErrorCode
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.entity.AssistantControl
import duit.server.domain.assistant.entity.AssistantDailyBudget
import duit.server.domain.assistant.entity.AssistantDailyUsage
import duit.server.domain.assistant.entity.TurnUsage
import duit.server.domain.assistant.repository.AssistantControlRepository
import duit.server.domain.assistant.repository.AssistantDailyBudgetRepository
import duit.server.domain.assistant.repository.AssistantDailyUsageRepository
import duit.server.domain.plus.service.PlusPlanService
import duit.server.domain.user.repository.UserRepository
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.llm.LlmClient
import duit.server.infrastructure.external.llm.LlmErrorKind
import duit.server.infrastructure.external.llm.LlmUsage
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicReference

/**
 * 비서의 문지기: 지금 질문을 받을 수 있는지, 이 사용자가 오늘 더 물을 수 있는지, 쓴 만큼 기록한다.
 *
 * - 사용자 한도: 하루 질문 수(가입 첫날은 더 적게, 듀잇 플러스는 더 많이)와 하루 비용. 질문 전에 조건부 UPDATE 로 한 건을 예약한다.
 * - 서비스 한도: 하루·한 달 비용 상한. 넘으면 "앗.. 지금은 요청을 처리할 수 없어요" 로 닫는다. 듀잇 플러스는 막지 않고, 플러스가 쓴 비용도 세지 않는다.
 * - 공급자가 잔액 부족·예산 초과·인증 실패를 알리면 잠시 닫고 운영자에게 알린다 (다른 서버도 DB 로 같이 닫힌다).
 *
 * 모든 DB 작업은 짧은 트랜잭션이다 (모델 호출을 트랜잭션 안에서 하지 않는다).
 */
@Service
class AssistantUsageService(
    private val usageRepository: AssistantDailyUsageRepository,
    private val budgetRepository: AssistantDailyBudgetRepository,
    private val controlRepository: AssistantControlRepository,
    private val userRepository: UserRepository,
    private val plusPlanService: PlusPlanService,
    private val transactionTemplate: TransactionTemplate,
    private val properties: AssistantProperties,
    private val llmClient: LlmClient,
    private val discordService: DiscordService,
    private val clock: AssistantClock,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val budgetRowDate = AtomicReference<LocalDate?>()

    @Volatile
    private var cached: Snapshot? = null

    sealed interface Availability {
        data object Open : Availability

        data class Closed(val code: ErrorCode, val message: String, val retryAfterSeconds: Long?) : Availability {
            fun toException() = AssistantException(code, message, retryAfterSeconds)
        }
    }

    data class Quota(
        val limit: Int,
        val used: Int,
        val remaining: Int,
        /** 한도가 다시 차는 때 (한국 자정) */
        val resetsAt: LocalDateTime,
    )

    /** 지금 [userId] 의 질문을 받을 수 있는가. 서비스 상태는 DB 를 매번 읽지 않게 몇 초 동안 기억한다 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun availability(userId: Long): Availability {
        if (!properties.enabled || !llmClient.isConfigured) return closed(ErrorCode.ASSISTANT_UNAVAILABLE, null)
        val now = clock.now()
        val snapshot = snapshot(now)
        return when {
            snapshot.paused -> Availability.Closed(
                ErrorCode.ASSISTANT_PAUSED,
                snapshot.pauseMessage?.takeIf(String::isNotBlank) ?: ErrorCode.ASSISTANT_PAUSED.message,
                null,
            )
            snapshot.blockedUntil?.isAfter(now) == true ->
                closed(ErrorCode.ASSISTANT_UNAVAILABLE, Duration.between(now, snapshot.blockedUntil).seconds)
            else -> budgetClosed(snapshot, now)?.takeUnless { plusPlanService.planOf(userId).isPlus } ?: Availability.Open
        }
    }

    /** 서비스 전체 비용 상한을 넘어 닫혔으면 그 까닭 */
    private fun budgetClosed(snapshot: Snapshot, now: LocalDateTime): Availability.Closed? {
        val limits = properties.limits
        val reopensOn = when {
            snapshot.dailyCostMicros >= micros(limits.globalDailyCostUsd) -> now.toLocalDate().plusDays(1)
            snapshot.monthlyCostMicros >= micros(limits.globalMonthlyCostUsd) -> now.toLocalDate().withDayOfMonth(1).plusMonths(1)
            else -> return null
        }
        return closed(ErrorCode.ASSISTANT_UNAVAILABLE, Duration.between(now, reopensOn.atStartOfDay()).seconds)
    }

    /**
     * 질문 한 건을 예약한다.
     * @return 사용량을 기록할 날짜 (차례가 자정을 넘겨도 시작한 날에 센다)
     * @throws AssistantException 오늘 한도를 다 썼다
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun reserve(userId: Long): LocalDate {
        val date = clock.today()
        val allowance = allowance(userId, date)
        ensureUsageRow(userId, date)
        val reserved = transactionTemplate.execute {
            usageRepository.reserveMessage(userId, date, allowance.messages, allowance.costMicros)
        } == 1
        if (!reserved) throw AssistantException(ErrorCode.ASSISTANT_DAILY_LIMIT, retryAfterSeconds = secondsUntilMidnight())
        return date
    }

    /** 아무것도 보여 주지 못하고 실패한 질문은 돌려준다 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun refund(userId: Long, date: LocalDate) {
        transactionTemplate.executeWithoutResult { usageRepository.refundMessage(userId, date) }
    }

    /**
     * 답을 주지 못한 질문을 세지 않는다. 일부러 그런 질문만 보내는 것을 막으려고 하루 [MAX_UNCOUNTED] 번까지만 한다.
     * @return 세지 않았으면 true
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun leaveUncounted(userId: Long, date: LocalDate): Boolean =
        transactionTemplate.execute { usageRepository.leaveUncounted(userId, date, MAX_UNCOUNTED) } == 1

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun quota(userId: Long): Quota {
        val date = clock.today()
        val allowance = allowance(userId, date)
        val usage = transactionTemplate.execute { usageRepository.findOwned(userId, date) }
        val used = usage?.messageCount ?: 0
        val costExhausted = (usage?.costMicros ?: 0) >= allowance.costMicros
        return Quota(
            limit = allowance.messages,
            used = used,
            remaining = if (costExhausted) 0 else (allowance.messages - used).coerceAtLeast(0),
            resetsAt = date.plusDays(1).atStartOfDay(),
        )
    }

    /**
     * 모델 호출 비용을 기록한다 (사용자 하루 사용량 + 서비스 하루 비용).
     * @param userId 사용자 몫으로 셀 때 (압축도 그 사용자의 대화라 사용자 몫이다)
     * @param completedMessages 서비스 통계에 더할 답한 질문 수
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun record(userId: Long?, date: LocalDate, usage: TurnUsage, completedMessages: Int = 0) {
        if (usage == TurnUsage.ZERO && completedMessages == 0) return
        ensureBudgetRow(date)
        if (userId != null) ensureUsageRow(userId, date)
        val plusCostMicros = if (userId != null && plusPlanService.planOf(userId).isPlus) usage.costMicros else 0
        transactionTemplate.executeWithoutResult {
            if (userId != null) {
                usageRepository.addUsage(userId, date, usage.costMicros, usage.promptTokens, usage.completionTokens)
            }
            budgetRepository.addUsage(
                date, completedMessages, usage.modelCalls, usage.costMicros, plusCostMicros, usage.promptTokens, usage.cachedTokens, usage.completionTokens,
            )
        }
        val capped = usage.costMicros - plusCostMicros
        cached = cached?.let { it.copy(dailyCostMicros = it.dailyCostMicros + capped, monthlyCostMicros = it.monthlyCostMicros + capped) }
    }

    /** 모델 호출 한 번의 비용 (게이트웨이가 알려 주면 그 값, 없으면 단가로 계산) */
    fun usageOf(usage: LlmUsage?): TurnUsage {
        if (usage == null) return TurnUsage(modelCalls = 1)
        val prices = properties.llm
        // 백만 토큰당 USD × 토큰 수 = 마이크로 USD
        val costMicros = usage.costUsd?.multiply(MILLION) ?: run {
            val uncached = (usage.promptTokens - usage.cachedTokens).coerceAtLeast(0)
            BigDecimal.valueOf(uncached).multiply(prices.promptPricePerMillion)
                .add(BigDecimal.valueOf(usage.cachedTokens).multiply(prices.cachedPromptPricePerMillion))
                .add(BigDecimal.valueOf(usage.completionTokens).multiply(prices.completionPricePerMillion))
        }
        return TurnUsage(
            modelCalls = 1,
            promptTokens = usage.promptTokens,
            cachedTokens = usage.cachedTokens,
            completionTokens = usage.completionTokens,
            costMicros = costMicros.setScale(0, RoundingMode.CEILING).toLong(),
        )
    }

    /**
     * 공급자가 우리 쪽 문제(잔액·예산·키)로 거절했다. 모든 서버가 잠시 질문을 받지 않게 하고 운영자에게 한 번 알린다.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun blockProvider(kind: LlmErrorKind, retryAfter: Duration?) {
        val now = clock.now()
        val cooldown = listOfNotNull(properties.limits.providerBudgetCooldown, retryAfter).max()
        val until = now.plus(cooldown)
        val wasBlocked = transactionTemplate.execute {
            val control = controlRepository.findById(AssistantControl.GLOBAL).orElseGet { controlRepository.save(AssistantControl()) }
            val before = control.isProviderBlocked(now)
            control.providerBlockedUntil = until
            control.providerBlockReason = kind.name
            control.updatedBy = "system"
            before
        } ?: false
        cached = null
        log.warn("AI 비서 공급자 거절({}) — {} 까지 질문을 받지 않습니다", kind, until)
        if (!wasBlocked) {
            discordService.sendAssistantAlert(
                "AI 비서가 잠시 닫혔습니다",
                "공급자 거절: ${kind.name}\n다시 여는 시각: $until (한국 시각)\n잔액·예산·API 키를 확인하세요. 관리자 API 로 바로 열 수도 있습니다.",
            )
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun control(): AssistantControl? = transactionTemplate.execute { controlRepository.findById(AssistantControl.GLOBAL).orElse(null) }

    /** 관리자 스위치: 멈추거나 다시 연다. 다시 열면 공급자 차단도 푼다 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun updateControl(paused: Boolean, pauseMessage: String?, clearProviderBlock: Boolean, updatedBy: String): AssistantControl {
        require((pauseMessage?.length ?: 0) <= 200) { "안내 문구는 200자 이하여야 합니다" }
        val control = transactionTemplate.execute {
            val control = controlRepository.findById(AssistantControl.GLOBAL).orElseGet { controlRepository.save(AssistantControl()) }
            control.paused = paused
            control.pauseMessage = pauseMessage?.trim()?.takeIf(String::isNotEmpty)
            if (clearProviderBlock) {
                control.providerBlockedUntil = null
                control.providerBlockReason = null
            }
            control.updatedBy = updatedBy.take(60)
            control
        } ?: throw EntityNotFoundException("비서 설정을 찾을 수 없습니다")
        cached = null
        return control
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun budgets(from: LocalDate, to: LocalDate): List<AssistantDailyBudget> {
        require(!to.isBefore(from)) { "기간이 올바르지 않습니다" }
        require(Duration.between(from.atStartOfDay(), to.atStartOfDay()).toDays() <= MAX_REPORT_DAYS) { "기간은 ${MAX_REPORT_DAYS}일까지입니다" }
        return transactionTemplate.execute { budgetRepository.findBetween(from, to) } ?: emptyList()
    }

    private fun snapshot(now: LocalDateTime): Snapshot {
        cached?.takeIf { System.nanoTime() - it.readAt < SNAPSHOT_TTL_NANOS }?.let { return it }
        val today = now.toLocalDate()
        val snapshot = transactionTemplate.execute {
            val control = controlRepository.findById(AssistantControl.GLOBAL).orElse(null)
            Snapshot(
                readAt = System.nanoTime(),
                paused = control?.paused ?: false,
                pauseMessage = control?.pauseMessage,
                blockedUntil = control?.providerBlockedUntil,
                dailyCostMicros = budgetRepository.sumCappedCostMicros(today, today),
                monthlyCostMicros = budgetRepository.sumCappedCostMicros(today.withDayOfMonth(1), today),
            )
        }!!
        cached = snapshot
        return snapshot
    }

    /** 이 사용자가 [date] 하루에 쓸 수 있는 만큼 */
    private fun allowance(userId: Long, date: LocalDate): Allowance {
        val limits = properties.limits
        val plan = plusPlanService.planOf(userId)
        if (plan.isPlus) return Allowance(plan.dailyQuestions, micros(limits.plusDailyCostUsd))
        val joinedOn = transactionTemplate.execute { userRepository.findById(userId).map { it.createdAt.toLocalDate() }.orElse(null) }
            ?: throw EntityNotFoundException("사용자를 찾을 수 없습니다")
        return Allowance(if (joinedOn == date) limits.newUserDailyMessages else plan.dailyQuestions, micros(limits.dailyCostPerUserUsd))
    }

    private fun ensureUsageRow(userId: Long, date: LocalDate) {
        if (transactionTemplate.execute { usageRepository.findOwned(userId, date) } != null) return
        try {
            transactionTemplate.executeWithoutResult {
                usageRepository.saveAndFlush(AssistantDailyUsage(user = userRepository.getReferenceById(userId), usageDate = date))
            }
        } catch (_: DataIntegrityViolationException) {
            // 같은 사용자의 다른 요청이 먼저 만들었다
        }
    }

    private fun ensureBudgetRow(date: LocalDate) {
        if (budgetRowDate.get() == date) return
        if (transactionTemplate.execute { budgetRepository.existsById(date) } != true) {
            try {
                transactionTemplate.executeWithoutResult { budgetRepository.saveAndFlush(AssistantDailyBudget(usageDate = date)) }
            } catch (_: DataIntegrityViolationException) {
                // 다른 서버가 먼저 만들었다
            }
        }
        budgetRowDate.set(date)
    }

    private fun closed(code: ErrorCode, retryAfterSeconds: Long?) = Availability.Closed(code, code.message, retryAfterSeconds)

    private fun secondsUntilMidnight(): Long = clock.now().let { Duration.between(it, it.toLocalDate().plusDays(1).atStartOfDay()).seconds }

    private data class Allowance(val messages: Int, val costMicros: Long)

    private data class Snapshot(
        val readAt: Long,
        val paused: Boolean,
        val pauseMessage: String?,
        val blockedUntil: LocalDateTime?,
        /** 서비스 전체 상한에 세는 비용 (듀잇 플러스가 쓴 것은 뺐다) */
        val dailyCostMicros: Long,
        val monthlyCostMicros: Long,
    )

    companion object {
        private val MILLION: BigDecimal = BigDecimal.valueOf(1_000_000)
        private val SNAPSHOT_TTL_NANOS = Duration.ofSeconds(5).toNanos()
        private const val MAX_REPORT_DAYS = 92L

        /** 하루에 세지 않는 질문 수 */
        const val MAX_UNCOUNTED = 10

        fun micros(usd: BigDecimal): Long = usd.multiply(MILLION).setScale(0, RoundingMode.DOWN).toLong()
    }
}
