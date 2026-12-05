package duit.server.domain.job.service

import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.job.JobFetcher
import org.slf4j.LoggerFactory
import org.springframework.cache.annotation.CacheEvict
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * 출처별로 수집하고 [JobSyncWriter] 로 반영한다.
 * 외부 API 호출(수 분)과 Discord 알림은 트랜잭션 밖에서 하고, DB 반영만 출처마다 짧은 트랜잭션으로 묶는다.
 * 한 출처가 실패해도 다른 출처는 반영된다.
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class JobSyncService(
    fetchers: List<JobFetcher>,
    private val jobSyncWriter: JobSyncWriter,
    private val discordService: DiscordService,
) {
    // 우선 출처를 먼저 반영해야 뒤 출처의 새 공고가 중복인지 알림 전에 판정된다
    private val fetchers = fetchers.sortedBy { it.sourceType }

    private val log = LoggerFactory.getLogger(javaClass)

    // 달력 캐시는 수집 결과만 바뀌므로 수집이 끝나면 비운다. 트랜잭션 밖이라 커넥션을 쥔 채 Redis 를 부르지 않는다
    @CacheEvict(cacheNames = [JobPostingQueryService.CALENDAR_CACHE], allEntries = true)
    fun syncAll() {
        val createdIds = fetchers.flatMap(::sync)

        val duplicates = runCatching { jobSyncWriter.refreshDuplicates() }
            .onSuccess { log.info("출처 간 중복 공고: {}건", it.size) }
            .onFailure { report("JOB_SYNC_DUPLICATE_ERROR", "JobSync/duplicates", it) }
            .getOrDefault(emptyMap())

        runCatching { jobSyncWriter.notifyCreated(createdIds, duplicates) }
            .onFailure { report("JOB_SYNC_NOTIFY_ERROR", "JobSync/notify", it) }
    }

    private fun sync(fetcher: JobFetcher): List<Long> = runCatching {
        val snapshotStartedAt = LocalDateTime.now()
        val batch = fetcher.fetchAll()
        log.info("Fetched {} job postings from {}", batch.postings.size, fetcher.sourceType)

        val outcome = jobSyncWriter.write(fetcher.sourceType, batch, snapshotStartedAt)
        outcome.snapshotDrop?.let { drop ->
            val message = "active snapshot 급감 감지: snapshot=${drop.snapshotSize}, " +
                "missingActive=${drop.missingActiveCount}, currentActive=${drop.currentActiveCount}"
            report("JOB_SYNC_SNAPSHOT_DROP", "JobSync/${fetcher.sourceType}/active-snapshot", IllegalStateException(message))
        }
        outcome.createdIds
    }.getOrElse {
        report("JOB_SYNC_ERROR", "JobSync/${fetcher.sourceType}", it)
        emptyList()
    }

    private fun report(errorCode: String, path: String, e: Throwable) {
        log.error("{} 실패", path, e)
        discordService.sendServerErrorNotification(
            errorCode = errorCode,
            message = e.message ?: "Unknown error",
            path = path,
            timestamp = LocalDateTime.now(),
            exception = e as? Exception ?: RuntimeException(e),
        )
    }
}
