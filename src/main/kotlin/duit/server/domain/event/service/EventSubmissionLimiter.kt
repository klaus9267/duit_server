package duit.server.domain.event.service

import duit.server.application.security.AdminAccess
import duit.server.domain.common.limit.FailureLimiter
import duit.server.domain.common.limit.addressKey
import org.springframework.stereotype.Component
import java.time.Duration

/**
 * 로그인 없이 받는 행사 제보의 횟수. 제보마다 그림을 저장하고 운영진에게 알림을 보내므로, 자동으로 쏟아 붓는 제보를 막는다.
 * 서퍼처럼 API 키로 등록하거나 관리자가 등록하는 행사는 세지 않는다
 */
@Component
class EventSubmissionLimiter(
    private val adminAccess: AdminAccess,
) {
    // 웹의 제보 화면은 웹 서버가 대신 보내서 여러 사람이 한 주소로 들어온다
    private val byIp = FailureLimiter(MAX_PER_IP, Duration.ofHours(1), MESSAGE)
    private val total = FailureLimiter(MAX_TOTAL, Duration.ofDays(1), MESSAGE)

    fun count(clientIp: String) {
        if (adminAccess.isGranted()) return
        byIp.count(addressKey(clientIp))
        total.count(ALL)
    }

    companion object {
        const val MAX_PER_IP = 20
        const val MAX_TOTAL = 200
        private const val ALL = "all"
        private const val MESSAGE = "지금은 제보가 많아 받을 수 없어요. 조금 뒤에 다시 보내 주세요."
    }
}
