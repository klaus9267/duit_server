package duit.server.domain.volunteer.service

import duit.server.domain.common.lease.SchedulerLeaseService
import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
import duit.server.domain.volunteer.dto.source.VolunteerListingBatch
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerSyncTask
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.volunteer.v1365.V1365Client
import duit.server.infrastructure.external.volunteer.vms.VmsClient
import duit.server.infrastructure.external.volunteer.vms.VmsRecruitPageClient
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.io.InterruptedIOException
import java.nio.channels.ClosedByInterruptException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

/**
 * 봉사 수집. 외부 호출(수 분)은 트랜잭션 밖에서 하고, DB 반영만 조각마다 짧은 트랜잭션으로 묶는다 ([VolunteerSyncWriter]).
 * 여러 서버(블루그린 배포 중 두 컨테이너)가 함께 돌지 않게 DB 임대를 잡고 돈다.
 * 작업이 실패해도 다음 작업은 돈다. 실패와 이상 징후는 Discord 로 알린다 (같은 작업이 잇달아 실패하면 처음 한 번만).
 * 목록·센터를 빠짐없이 읽지 못한 실행은 실패다: 읽은 만큼은 반영하되 성공으로 남기지 않는다.
 * 성공 기록은 "출처 전체를 읽었다" 는 뜻으로 쓰인다 (알림 기준선, VMS 모집완료 이력 범위).
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class VolunteerSyncService(
    private val leaseService: SchedulerLeaseService,
    private val states: VolunteerSyncStates,
    private val writer: VolunteerSyncWriter,
    private val projector: VolunteerEventProjector,
    private val notifications: VolunteerNotificationService,
    private val enrichments: VolunteerEnrichmentService,
    private val v1365Client: V1365Client,
    private val vmsClient: VmsClient,
    private val vmsPageClient: VmsRecruitPageClient,
    private val discordService: DiscordService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /**
     * 때가 된 작업을 차례로 돈다. 다른 서버가 돌고 있으면 건너뛴다.
     * 처음 한 바퀴(전체 목록 + 상세)는 임대 기한보다 길 수 있어 작업마다 기한을 늘리고, 그새 다른 서버가 가져갔으면 멈춘다.
     */
    fun runDueTasks(now: LocalDateTime = LocalDateTime.now()): Boolean =
        leaseService.runExclusively(LEASE_NAME, LEASE_DURATION) {
            for (task in states.due(now)) {
                if (!leaseService.tryAcquire(LEASE_NAME, LEASE_DURATION)) break
                run(task)
            }
        }

    /** 작업 하나를 바로 돈다 (관리자 수동 실행). 다른 서버가 돌고 있으면 false */
    fun runNow(task: VolunteerSyncTask): Boolean =
        leaseService.runExclusively(LEASE_NAME, LEASE_DURATION) { run(task) }

    /** 내일 마감하는 북마크 카드를 알린다 (매일 아침). 수집과 따로 임대를 잡아 긴 수집에 밀리지 않는다 */
    fun remindBookmarks(now: LocalDateTime = LocalDateTime.now()): Boolean =
        leaseService.runExclusively(REMINDER_LEASE_NAME, REMINDER_LEASE_DURATION) {
            runCatching { notifications.remindClosingBookmarks(now.toLocalDate(), now) }
                .onSuccess { log.info("봉사 북마크 마감 알림 {}건", it) }
                .onFailure { report("VOLUNTEER_REMINDER_ERROR", "VolunteerSync/bookmark-reminder", it) }
        }

    private fun run(task: VolunteerSyncTask) {
        if (!configured(task) || !prerequisitesMet(task)) return
        val failingBefore = states.all()[task]?.lastRunFailed == true
        val startedAt = LocalDateTime.now()
        states.start(task, startedAt)
        runCatching { execute(task) }
            .onSuccess { summary ->
                states.succeed(task, LocalDateTime.now())
                log.info("봉사 수집 {} 완료 ({}초): {}", task, Duration.between(startedAt, LocalDateTime.now()).seconds, summary)
            }
            .onFailure { e ->
                states.fail(task, LocalDateTime.now(), e.message ?: e.javaClass.simpleName)
                when {
                    interrupted(e) -> {
                        log.info("봉사 수집 {} 중단 (서버 종료)", task)
                        Thread.currentThread().interrupt()
                    }
                    failingBefore -> log.warn("봉사 수집 {} 다시 실패: {}", task, e.message)
                    else -> report("VOLUNTEER_SYNC_ERROR", "VolunteerSync/$task", e)
                }
            }
    }

    /**
     * 알림은 두 출처 목록을 한 번씩 다 읽은 뒤에 시작한다. 처음 한 번은 그때까지 모은 카드를 알린 것으로만 둔다
     * (서비스를 켠 날 수천 건이 한꺼번에 "새 봉사" 가 되지 않게).
     */
    private fun prerequisitesMet(task: VolunteerSyncTask): Boolean {
        if (task != VolunteerSyncTask.NOTIFY) return true
        val succeeded = states.all().filterValues { it.lastSucceededAt != null }.keys
        return LIST_TASKS.filter(::configured).all(succeeded::contains)
    }

    private fun execute(task: VolunteerSyncTask): String {
        val now = LocalDateTime.now()
        return when (task) {
            VolunteerSyncTask.DUIT_EVENTS -> projector.project(now).toString()
            VolunteerSyncTask.V1365_LIST -> applyBatch(v1365Client.fetchListings(now.toLocalDate()), reconcile = true)
            VolunteerSyncTask.V1365_DETAIL -> readDetails(VolunteerSource.V1365) { v1365Client.fetchDetail(it) }
            VolunteerSyncTask.VMS_CENTERS -> syncCenters()
            VolunteerSyncTask.VMS_LIST -> applyBatch(vmsClient.fetchOpen(now.toLocalDate()), reconcile = true)
            VolunteerSyncTask.VMS_CLOSED -> applyBatch(vmsClient.fetchClosed(closedSince(now), now.toLocalDate()), reconcile = false)
            VolunteerSyncTask.VMS_DETAIL -> readDetails(VolunteerSource.VMS) { vmsPageClient.fetchDetail(it) }
            VolunteerSyncTask.STATUS -> "statusChanged=${writer.refreshStatuses(now)}, reclassified=${reclassifyOutdated(now)}, " +
                "orphanSummaries=${enrichments.deleteOrphans(now.minus(ORPHAN_SUMMARY_RETENTION))}"
            VolunteerSyncTask.NOTIFY ->
                if (states.all()[VolunteerSyncTask.NOTIFY]?.lastSucceededAt == null) "baseline=${notifications.baseline(now)}"
                else notifications.notifyOpenedPrograms(now).toString()
        }
    }

    private fun reclassifyOutdated(now: LocalDateTime): Int =
        generateSequence { writer.reclassifyOutdated(now).takeIf { it > 0 } }.take(RECLASSIFY_CHUNKS_PER_RUN).sum()

    /**
     * VMS 모집완료 공고를 등록일 기준 어디부터 읽을지. 처음엔 1년치(기관별 모집 이력), 그다음은 최근 한 달만
     * (그보다 오래된 공고가 마감하면 모집 중 목록에서 빠져 이미 마감 처리된다).
     */
    private fun closedSince(now: LocalDateTime) =
        states.all()[VolunteerSyncTask.VMS_CLOSED]?.lastSucceededAt
            ?.let { it.toLocalDate().minusDays(CLOSED_REFRESH_DAYS) }
            ?: now.toLocalDate().minusYears(CLOSED_HISTORY_YEARS)

    private fun configured(task: VolunteerSyncTask): Boolean = when (task) {
        VolunteerSyncTask.V1365_LIST, VolunteerSyncTask.V1365_DETAIL -> v1365Client.configured
        VolunteerSyncTask.VMS_CENTERS, VolunteerSyncTask.VMS_LIST, VolunteerSyncTask.VMS_CLOSED -> vmsClient.configured
        else -> true
    }

    /**
     * 목록을 조각마다 반영하고, 빠짐없이 읽었으면 목록에 없는 공고를 마감한다.
     * 다 읽지 못했으면 읽은 만큼만 반영하고 실패로 끝낸다 (마감 처리 없이, 30분 뒤 다시).
     * 목록이 지금 모집 중인 공고의 절반도 안 되면 마감하지 않고 알린다 (출처 장애로 피드가 비는 것을 막는다).
     */
    private fun applyBatch(batch: VolunteerListingBatch, reconcile: Boolean): String {
        val result = batch.listings.chunked(WRITE_CHUNK_SIZE)
            .map { writer.applyListings(it, LocalDateTime.now()) }
            .fold(ListingWriteResult(), ListingWriteResult::plus)
        if (!batch.complete) {
            throw VolunteerSyncIncompleteException("${batch.source} 목록을 다 읽지 못해 마감 처리를 건너뜀 (읽은 수 ${batch.listings.size}, $result)")
        }
        if (!reconcile) return result.toString()
        val reconciled = writer.closeMissing(batch.source, batch.listings.mapTo(mutableSetOf()) { it.sourceId }, LocalDateTime.now())
        if (reconciled.guarded) {
            report(
                "VOLUNTEER_SYNC_SNAPSHOT_DROP", "VolunteerSync/${batch.source}/snapshot",
                IllegalStateException("${batch.source} 목록이 ${batch.listings.size}건뿐이라 ${reconciled.missing}건을 마감하지 않았습니다"),
            )
        }
        return "$result, $reconciled"
    }

    /**
     * 때가 된 상세를 읽는다. 한 번에 [DETAIL_TIME_BUDGET] 동안만, 일일 한도에 닿으면 멈춘다.
     * 오류가 [OUTAGE_STREAK] 번 잇달아 나면 출처 장애로 보고 멈춘다. 그 오류들은 공고의 실패 횟수로 세지 않는다
     * (장애 동안 공고마다 실패가 쌓여 상세를 영영 포기하지 않게).
     */
    private fun readDetails(source: VolunteerSource, fetch: (String) -> VolunteerDetailResult): String {
        val deadline = Instant.now().plus(DETAIL_TIME_BUDGET)
        val due = writer.dueDetails(source, LocalDateTime.now(), DETAIL_BATCH_LIMIT)
        var read = 0
        var failed = 0
        val erroredInRow = mutableListOf<Long>()
        fun countErrors() {
            erroredInRow.forEach { writer.failDetail(it, LocalDateTime.now()) }
            failed += erroredInRow.size
            erroredInRow.clear()
        }
        for (item in due) {
            if (Instant.now() > deadline) break
            val result = try {
                fetch(item.sourceId)
            } catch (e: Exception) {
                log.warn("봉사 상세 {}/{} 실패: {}", source, item.sourceId, e.toString())
                erroredInRow += item.id
                if (erroredInRow.size >= OUTAGE_STREAK) {
                    throw VolunteerSyncIncompleteException("$source 상세가 ${OUTAGE_STREAK}번 잇달아 실패해 멈춤 (읽은 수 $read): $e")
                }
                continue
            }
            countErrors()
            if (result == VolunteerDetailResult.QuotaExhausted) break
            writer.applyDetail(item.id, result, LocalDateTime.now())
            if (result is VolunteerDetailResult.Found) read++ else failed++
        }
        countErrors()
        return "due=${due.size}, read=$read, failed=$failed"
    }

    /** VMS 기관 목록을 갱신하고, 모르는 지역 이름(지역 코드 개편)이 보이면 알린다 */
    private fun syncCenters(): String {
        val batch = vmsClient.fetchCenters()
        val changed = batch.centers.chunked(WRITE_CHUNK_SIZE).sumOf(writer::upsertCenters)
        val unknownAreas = batch.centers.mapNotNullTo(sortedSetOf()) { it.areaName }.minus(VmsClient.KNOWN_AREA_NAMES)
        if (unknownAreas.isNotEmpty()) {
            report(
                "VOLUNTEER_SYNC_UNKNOWN_AREA", "VolunteerSync/VMS_CENTERS",
                IllegalStateException("VMS 에 모르는 지역이 있습니다: $unknownAreas (VmsClient.AREA_CODES 확인)"),
            )
        }
        if (!batch.complete) throw VolunteerSyncIncompleteException("VMS 센터 목록을 다 읽지 못함 (읽은 수 ${batch.centers.size}, 바뀜 $changed)")
        return "centers=${batch.centers.size}, changed=$changed"
    }

    /** 서버가 내려가며 스레드를 멈췄다 (배포). 실패로 알리지 않는다 */
    private fun interrupted(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.take(MAX_CAUSE_DEPTH)
            .any { it is InterruptedException || it is InterruptedIOException || it is ClosedByInterruptException } ||
            Thread.currentThread().isInterrupted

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

    companion object {
        private const val LEASE_NAME = "volunteer-sync"
        private const val REMINDER_LEASE_NAME = "volunteer-reminder"
        private val REMINDER_LEASE_DURATION: Duration = Duration.ofMinutes(10)
        private const val MAX_CAUSE_DEPTH = 10
        /** 본문이 바뀐 공고의 옛 요약은 한 달 두고 지운다 (본문이 되돌아오면 다시 쓴다) */
        private val ORPHAN_SUMMARY_RETENTION: Duration = Duration.ofDays(30)
        private val LIST_TASKS = listOf(VolunteerSyncTask.V1365_LIST, VolunteerSyncTask.VMS_LIST)
        /** 한 바퀴가 이보다 오래 걸리지 않게 상세 읽기 시간을 나눈다 (상세 두 작업 10분씩 + 목록 수 분) */
        private val LEASE_DURATION: Duration = Duration.ofMinutes(40)
        private val DETAIL_TIME_BUDGET: Duration = Duration.ofMinutes(10)
        private const val DETAIL_BATCH_LIMIT = 600
        /** 상세 오류가 이만큼 잇달아 나면 출처 장애로 본다 */
        private const val OUTAGE_STREAK = 3
        private const val WRITE_CHUNK_SIZE = 500
        /** 분류 규칙을 바꾼 뒤 한 번에 이만큼 조각(500건씩)을 다시 분류한다. 조각마다 트랜잭션을 나눈다 */
        private const val RECLASSIFY_CHUNKS_PER_RUN = 10
        private const val CLOSED_HISTORY_YEARS = 1L
        private const val CLOSED_REFRESH_DAYS = 30L
    }
}

/** 출처를 빠짐없이 읽지 못했다. 읽은 만큼은 반영했고, 작업은 실패로 남아 30분 뒤 다시 돈다 */
class VolunteerSyncIncompleteException(message: String) : RuntimeException(message)
