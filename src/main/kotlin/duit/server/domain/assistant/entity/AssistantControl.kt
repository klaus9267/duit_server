package duit.server.domain.assistant.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * AI 비서 운영 스위치 (한 행). 관리자가 멈추거나, 공급자가 예산 초과·잔액 부족을 알리면 잠시 질문을 받지 않는다.
 * 설정 파일과 달리 재배포 없이 모든 서버에 바로 적용된다.
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(name = "assistant_controls")
class AssistantControl(
    @Id
    @Column(length = 20)
    val name: String = GLOBAL,

    @Column(nullable = false)
    var paused: Boolean = false,

    /** 멈춘 동안 사용자에게 보일 말. 비면 기본 문구 */
    @Column(name = "pause_message", length = 200)
    var pauseMessage: String? = null,

    /** 공급자가 거절해 이때까지 쉰다 */
    @Column(name = "provider_blocked_until")
    var providerBlockedUntil: LocalDateTime? = null,

    @Column(name = "provider_block_reason", length = 60)
    var providerBlockReason: String? = null,

    @Column(name = "updated_by", length = 60)
    var updatedBy: String? = null,

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime? = null,
) {
    fun isProviderBlocked(now: LocalDateTime) = providerBlockedUntil?.isAfter(now) == true

    companion object {
        const val GLOBAL = "global"
    }
}
