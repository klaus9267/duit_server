package duit.server.domain.common.quota

import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * 외부 API 일일 한도. 부르기 전에 [tryReserve] 로 한 건을 예약하고, 예산([ExternalApi.budget])을 다 쓰면 그날은 더 부르지 않는다.
 * 공급자가 한도 초과로 거절하면([block]) 우리 셈과 달라도 자정까지 멈춘다.
 *
 * 예약은 호출마다 짧은 트랜잭션이다 (수집은 트랜잭션 밖에서 외부 API 를 부른다).
 */
@Service
class ExternalApiQuota(
    private val repository: ExternalApiDailyUsageRepository,
    private val transactionTemplate: TransactionTemplate,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** 그날 행을 만든 API (날마다 한 번만 확인한다) */
    private val ensured = ConcurrentHashMap<ExternalApi, LocalDate>()

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun tryReserve(api: ExternalApi, now: LocalDateTime = LocalDateTime.now(ZONE)): Boolean {
        val date = now.toLocalDate()
        ensureRow(api, date)
        return transactionTemplate.execute { repository.reserve(api, date, api.budget, now) } == 1
    }

    /** 공급자가 한도 초과라고 했다. 한국 자정까지 부르지 않는다 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun block(api: ExternalApi, now: LocalDateTime = LocalDateTime.now(ZONE)) {
        val date = now.toLocalDate()
        ensureRow(api, date)
        transactionTemplate.executeWithoutResult { repository.block(api, date, date.plusDays(1).atStartOfDay()) }
        log.warn("{} 일일 한도 초과 응답 — 자정까지 호출을 멈춥니다", api.displayName)
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun usageOn(date: LocalDate): Map<ExternalApi, ExternalApiDailyUsage> =
        transactionTemplate.execute { repository.findAllByUsageDate(date).associateBy { it.api } } ?: emptyMap()

    private fun ensureRow(api: ExternalApi, date: LocalDate) {
        if (ensured[api] == date) return
        if (transactionTemplate.execute { repository.findByApiAndUsageDate(api, date) } == null) {
            try {
                transactionTemplate.executeWithoutResult { repository.saveAndFlush(ExternalApiDailyUsage(api = api, usageDate = date)) }
            } catch (_: DataIntegrityViolationException) {
                // 다른 서버가 먼저 만들었다
            }
        }
        ensured[api] = date
    }

    companion object {
        val ZONE: ZoneId = ZoneId.of("Asia/Seoul")
    }
}
