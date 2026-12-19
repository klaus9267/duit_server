package duit.server.domain.location.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.location.entity.LocationUsageLog
import duit.server.domain.location.entity.LocationUsagePurpose
import duit.server.domain.location.repository.LocationUsageLogRepository
import duit.server.domain.user.repository.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.time.Period

/**
 * 위치정보 이용사실 확인자료를 남기고 보존 기간이 지나면 지운다.
 *
 * 로그인한 사용자가 보낸 기기 위치는 개인위치정보다. 로그인하지 않은 요청은 특정 개인을 알 수 없어 남기지 않는다.
 * 검색(읽기 트랜잭션)과 따로, 검색 전에 짧은 쓰기 트랜잭션으로 남긴다 — 커넥션을 두 개 잡지 않는다.
 */
@Service
@Transactional(readOnly = true)
class LocationUsageService(
    private val locationUsageLogRepository: LocationUsageLogRepository,
    private val userRepository: UserRepository,
    private val securityUtil: SecurityUtil,
) {
    @Transactional
    fun recordCurrentUser(purpose: LocationUsagePurpose, now: LocalDateTime = LocalDateTime.now()) {
        val userId = securityUtil.getCurrentUserIdOrNull() ?: return
        // 탈퇴 후에도 남아 있는 토큰이면 기록할 사용자가 없다
        if (!userRepository.existsById(userId)) return
        locationUsageLogRepository.save(LocationUsageLog(user = userRepository.getReferenceById(userId), purpose = purpose, usedAt = now))
    }

    @Transactional
    fun deleteExpired(now: LocalDateTime = LocalDateTime.now()): Int =
        locationUsageLogRepository.deleteUsedBefore(now.minus(RETENTION))

    companion object {
        /** 「위치정보의 관리적·기술적 보호조치 기준」 권고: 최소 6개월 */
        val RETENTION: Period = Period.ofMonths(6)
    }
}
