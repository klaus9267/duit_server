package duit.server.application.scheduler

import duit.server.domain.friend.service.FriendCleanupService
import duit.server.domain.meetup.service.MeetupService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** 지난 친구 링크와 요청, 약속을 매일 지운다 */
@Component
@EnableScheduling
@Profile("prod")
class FriendCleanupScheduler(
    private val friendCleanupService: FriendCleanupService,
    private val meetupService: MeetupService,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 56 4 * * *", zone = "Asia/Seoul")
    fun deleteExpired() {
        try {
            val deleted = friendCleanupService.deleteExpired() + meetupService.deletePast()
            if (deleted > 0) logger.info("지난 친구 링크·요청·약속 {}건 삭제", deleted)
        } catch (e: Exception) {
            logger.error("지난 친구 링크·요청·약속 삭제 실패", e)
        }
    }
}
