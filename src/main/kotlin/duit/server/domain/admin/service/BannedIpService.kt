package duit.server.domain.admin.service

import duit.server.domain.admin.repository.BannedIpRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Service
class BannedIpService(
    private val bannedIpRepository: BannedIpRepository
) {
    /**
     * 부른 쪽 트랜잭션에서 센다. 부른 쪽은 로그인 실패로 끝나도 커밋해야 한다 (noRollbackFor).
     *
     * 새 트랜잭션(REQUIRES_NEW)을 열지 않는 까닭: 요청 하나가 커넥션을 두 개 쓰게 되어, 틀린 로그인이 풀 크기(10)만큼 겹치면
     * 서로의 커넥션을 기다리느라 모든 API 가 멈추고 실패도 기록되지 않는다
     */
    @Transactional
    fun handleLoginFailure(ip: String) {
        bannedIpRepository.insertIfAbsent(ip, LocalDateTime.now())
        bannedIpRepository.findForUpdateByIpAddress(ip)?.recordFailure()
    }
}
