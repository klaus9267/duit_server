package duit.server.application.scheduler

import duit.server.domain.volunteer.service.VolunteerSyncService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.util.concurrent.TimeUnit

/**
 * 봉사 수집. 10분마다 깨어 때가 된 작업(VolunteerSyncTask)을 돈다. 작업별 주기와 마지막 실행은 DB 에 있다.
 * 한 바퀴가 길어도(상세 읽기) 겹치지 않게 앞 실행이 끝난 뒤 10분을 기다린다. 여러 서버는 DB 임대로 한 곳만 돈다.
 * 첫 실행은 뜬 지 1분 뒤 스케줄러 스레드에서 — ApplicationReady 에서 돌리면 메인 스레드가 수십 분 묶이고 다른 시작 작업(채용 수집)이 밀린다.
 */
@Component
@EnableScheduling
@Profile("prod")
class VolunteerSyncScheduler(
    private val syncService: VolunteerSyncService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelay = 10, initialDelay = 1, timeUnit = TimeUnit.MINUTES)
    fun runDueTasks() {
        try {
            if (!syncService.runDueTasks()) log.info("다른 서버가 봉사 수집 중이라 건너뜀")
        } catch (e: Exception) {
            log.error("봉사 수집 실패", e)
        }
    }

    /** 내일 모집이 끝나는 북마크 봉사 알림 (아침 9시) */
    @Scheduled(cron = "0 0 9 * * *", zone = "Asia/Seoul")
    fun remindBookmarks() {
        try {
            syncService.remindBookmarks()
        } catch (e: Exception) {
            log.error("봉사 북마크 마감 알림 실패", e)
        }
    }
}
