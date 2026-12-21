package duit.server.domain.assistant.service

import duit.server.application.security.SecurityUtil
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder

/**
 * AI 비서가 대신 일하는 사용자. 비서가 다른 사용자의 정보에 닿지 못하게 하는 격리의 뿌리다.
 *
 * - 인증된 요청 스레드에서 [fromAuthenticatedRequest] 로만 만든다. 모델이 고르는 값(도구 인자, 대화 내용)으로는 만들 수 없다.
 * - 도구에는 사용자 ID 를 받는 인자가 없다. 도구는 [run] 안에서 도메인 서비스를 부르고, 서비스는 늘 하던 대로
 *   SecurityContext 에서 "지금 사용자" 를 읽는다. [run] 은 그 자리에 이 사용자를 일반 사용자 권한(ROLE_USER)으로만 넣는다:
 *   관리자가 질문해도 비서는 관리자 기능(승인 대기 행사 등)을 쓰지 못한다.
 * - 비서 자신의 테이블(대화·기억·사용량·버튼)은 저장소 메서드마다 [userId] 를 조건으로 받는다.
 */
class AssistantUserScope private constructor(val userId: Long) {

    fun <T> run(block: () -> T): T {
        val previous = SecurityContextHolder.getContext()
        SecurityContextHolder.setContext(
            SecurityContextHolder.createEmptyContext().apply {
                authentication = UsernamePasswordAuthenticationToken(userId, null, listOf(SimpleGrantedAuthority(ROLE_USER)))
            }
        )
        try {
            return block()
        } finally {
            if (previous.authentication == null) SecurityContextHolder.clearContext() else SecurityContextHolder.setContext(previous)
        }
    }

    override fun toString() = "AssistantUserScope(user=$userId)"

    companion object {
        private const val ROLE_USER = "ROLE_USER"

        /** 지금 요청을 보낸 인증된 사용자 */
        fun fromAuthenticatedRequest(securityUtil: SecurityUtil): AssistantUserScope = AssistantUserScope(securityUtil.getCurrentUserId())

        /**
         * 이미 이 사용자의 것으로 확인된 기록(차례)에서 다시 만든다. 사용자의 요청으로 시작된 차례를 이어 돌릴 때만 쓴다
         * (예: 같은 사용자가 다시 붙은 스트림). 모델 출력에서 얻은 값을 넘기지 않는다.
         */
        fun ofVerifiedOwner(userId: Long): AssistantUserScope {
            require(userId > 0) { "잘못된 사용자 ID" }
            return AssistantUserScope(userId)
        }
    }
}
