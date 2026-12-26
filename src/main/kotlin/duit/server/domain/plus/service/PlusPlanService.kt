package duit.server.domain.plus.service

import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.plus.config.PlusProperties
import duit.server.domain.plus.dto.PlusResponse
import duit.server.domain.plus.entity.PlusStatus
import duit.server.domain.plus.repository.PlusSubscriptionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 무료와 플러스가 쓸 수 있는 만큼. 앱은 이 숫자를 그대로 보여 준다 */
data class PlusPlan(
    val isPlus: Boolean,

    /** 내 소품 칸 수 */
    val itemSlots: Int,

    /** 비서에게 하루에 물을 수 있는 횟수 */
    val dailyQuestions: Int,
)

/** 플랜마다 다른 숫자를 정하는 곳. 플러스인지에 따라 달라지는 기능은 모두 여기에 묻는다 */
@Service
@Transactional(readOnly = true)
class PlusPlanService(
    private val plusSubscriptionRepository: PlusSubscriptionRepository,
    plusProperties: PlusProperties,
    assistantProperties: AssistantProperties,
) {
    val free = PlusPlan(isPlus = false, plusProperties.freeItemSlots, assistantProperties.limits.dailyMessagesPerUser)
    val plus = PlusPlan(isPlus = true, plusProperties.itemSlots, assistantProperties.limits.plusDailyMessages)

    /** [userId] 가 지금 쓰는 플랜 */
    fun planOf(userId: Long): PlusPlan = planFor(plusSubscriptionRepository.findPromisedQuestions(userId, LocalDateTime.now()))

    /** [userId] 의 플랜과, 화면에 보여 줄 구독 하나. 앞으로 결제될 것이 있으면 그것을, 쓰고 있는 것이 없으면 결제가 밀린 것을 보여 준다 */
    fun getPlus(userId: Long): PlusResponse {
        val now = LocalDateTime.now()
        val subscriptions = plusSubscriptionRepository.findAllByUserId(userId)
        val usable = subscriptions.filter { it.isUsable(now) }
        return PlusResponse.of(
            plan = planFor(usable.maxOfOrNull { it.dailyQuestions }),
            subscription = usable.maxWithOrNull(compareBy({ it.autoRenews }, { it.plusUntil }))
                ?: subscriptions.filter { it.status == PlusStatus.ON_HOLD }.maxByOrNull { it.expiresAt },
        )
    }

    /** 질문 수를 줄였어도 이미 결제한 기간에는 결제할 때 약속한 만큼 준다. 플러스를 쓰지 않으면 [promisedQuestions] 가 null 이다 */
    private fun planFor(promisedQuestions: Int?): PlusPlan =
        promisedQuestions?.let { plus.copy(dailyQuestions = maxOf(it, plus.dailyQuestions)) } ?: free
}
