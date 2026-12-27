package duit.server.infrastructure.external.firebase

import duit.server.application.config.PushExecutorConfig
import duit.server.domain.common.extensions.runAfterCommit
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import java.util.concurrent.Executor

/** 화면에 띄우지 않고 앱만 깨우는 푸시의 종류. 앱은 data 의 `type` 으로 가른다 */
enum class SilentPushType(val value: String) {
    /** 이 기기를 다른 기기에서 로그아웃시켰다 */
    DEVICE_SIGNED_OUT("device_signed_out"),

    /** 다른 기기에서 바뀐 것이 있다. `POST /api/v1/sync` 로 받아 간다. 일지를 열어 둔 기기는 `POST /api/v1/diary/sync` 도 부른다 */
    SYNC("sync"),

    /** 다른 기기에서 이 기기의 일지를 잠갔다 */
    DIARY_LOCKED("diary_locked"),

    /** 다른 기기에서 일어났다고 답했다. 울리는 알람과 남은 예비 알람을 끈다. 어느 알람인지는 `GET /api/v1/wake/alarms` 로 본다 */
    AWAKE("awake"),
}

/**
 * 앱만 깨우는 푸시를 트랜잭션 커밋 뒤 푸시 전용 스레드에서 보낸다.
 * 폰이 절전 중이거나 앱을 강제로 껐으면 늦게 오거나 오지 않는다. 그래서 앱이 켜질 때 스스로 확인하는 것을 앞당기는 데에만 쓴다
 */
@Component
class SilentPushSender(
    private val fcmService: FCMService,
    @Qualifier(PushExecutorConfig.PUSH_EXECUTOR) private val pushExecutor: Executor,
) {
    fun sendAfterCommit(tokens: List<String>, type: SilentPushType) {
        if (tokens.isEmpty()) return
        runAfterCommit { pushExecutor.execute { fcmService.sendSilently(tokens, type) } }
    }
}
