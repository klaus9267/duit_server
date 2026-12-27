package duit.server.domain.assistant.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import duit.server.domain.assistant.entity.AssistantAction
import duit.server.domain.assistant.entity.AssistantActionStatus
import duit.server.domain.assistant.repository.AssistantActionRepository
import duit.server.domain.assistant.ui.EntityRef
import duit.server.domain.assistant.ui.ServerActionSpec
import duit.server.domain.assistant.ui.ServerActionType
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.subscription.dto.SubscriptionCreateRequest
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.service.SubscriptionService
import duit.server.domain.user.repository.UserRepository
import duit.server.domain.volunteer.entity.VolunteerEligibility
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.security.SecureRandom
import java.time.Duration
import java.time.LocalDateTime
import java.util.Base64

/**
 * 위젯·확인 버튼이 서버에서 할 일.
 *
 * 모델은 할 일을 제안만 한다. 서버가 그 사용자 것으로 등록하고 버튼에는 추측할 수 없는 ID 만 준다.
 * 사용자가 누르면 [execute] 가 "그 사용자의 버튼인지" 확인하고 한 번만 실행한다 (다른 사용자의 ID 는 없는 버튼과 같다).
 */
@Service
class AssistantActionService(
    private val actionRepository: AssistantActionRepository,
    private val userRepository: UserRepository,
    private val bookmarks: AssistantBookmarks,
    private val subscriptionService: SubscriptionService,
    private val dutyAccess: AssistantDutyAccess,
    private val objectMapper: ObjectMapper,
    private val transactionTemplate: TransactionTemplate,
) {
    private val random = SecureRandom()

    fun mint(scope: AssistantUserScope, turnId: Long?, spec: ServerActionSpec, now: LocalDateTime = LocalDateTime.now()): String {
        validate(spec)
        val paramsJson = spec.params.takeIf { it.isNotEmpty() }?.let(objectMapper::writeValueAsString)
        require((paramsJson?.length ?: 0) <= MAX_PARAMS_LENGTH) { "버튼 인자가 너무 깁니다" }
        val id = newId()
        transactionTemplate.executeWithoutResult {
            actionRepository.save(
                AssistantAction(
                    id = id,
                    user = userRepository.getReferenceById(scope.userId),
                    turnId = turnId,
                    type = spec.type,
                    target = spec.target?.key,
                    paramsJson = paramsJson,
                    label = spec.label.trim().take(MAX_LABEL_LENGTH).ifEmpty { spec.type.name },
                    expiresAt = now.plus(TTL),
                )
            )
        }
        return id
    }

    /**
     * 사용자가 버튼을 눌렀다. 할 일과 "끝남" 표시를 한 트랜잭션으로 해서 실패하면 다시 누를 수 있고, 성공은 한 번뿐이다.
     * @throws EntityNotFoundException 이 사용자의 버튼이 아니다
     */
    fun execute(userId: Long, actionId: String, now: LocalDateTime = LocalDateTime.now()): AssistantActionResult {
        val action = transactionTemplate.execute { actionRepository.findOwned(userId, actionId) }
            ?: throw EntityNotFoundException("버튼을 찾을 수 없습니다")
        if (action.status != AssistantActionStatus.PENDING) return alreadyHandled(userId, action)
        if (action.isExpired(now)) {
            return AssistantActionResult(actionId, AssistantActionStatus.FAILED, "오래된 버튼이라 실행하지 않았어요. 비서에게 다시 요청해 주세요")
        }
        val message = describe(action)
        val handled = transactionTemplate.execute {
            if (actionRepository.completePending(userId, actionId, AssistantActionStatus.DONE, message, now) == 0) return@execute false
            perform(AssistantUserScope.ofVerifiedOwner(userId), action)
            true
        } ?: false
        if (!handled) return alreadyHandled(userId, transactionTemplate.execute { actionRepository.findOwned(userId, actionId) } ?: action)
        return AssistantActionResult(actionId, AssistantActionStatus.DONE, message, resendQuestion = action.type.resendsQuestion)
    }

    private fun alreadyHandled(userId: Long, action: AssistantAction): AssistantActionResult {
        // 읽어도 된다고 한 뒤 설정에서 껐으면, 아직 멈춰 있는 카드를 다시 눌러 켤 수 있어야 한다
        if (action.type == ServerActionType.DUTY_ACCESS_ALLOW) dutyAccess.allowAgain(userId, action.turnId)
        return AssistantActionResult(
            actionId = action.id,
            status = action.status,
            message = action.resultMessage ?: "이미 처리했어요",
            alreadyHandled = true,
            resendQuestion = action.type.resendsQuestion,
        )
    }

    /** 만료된 버튼을 지운다 (만료 뒤 하루는 "오래된 버튼" 안내를 위해 남긴다) */
    fun deleteExpired(now: LocalDateTime = LocalDateTime.now()): Int =
        transactionTemplate.execute { actionRepository.deleteExpiredBefore(now.minusDays(1)) } ?: 0

    private fun perform(scope: AssistantUserScope, action: AssistantAction) {
        val params: Map<String, Any?> = action.paramsJson?.let { objectMapper.readValue(it) } ?: emptyMap()
        when (action.type) {
            ServerActionType.BOOKMARK_ADD, ServerActionType.BOOKMARK_REMOVE -> targets(action, params).forEach { ref ->
                bookmarks.set(scope, ref, action.type == ServerActionType.BOOKMARK_ADD)
            }
            ServerActionType.SUBSCRIBE -> scope.run { subscriptionService.createSubscription(subscriptionRequest(params)) }
            ServerActionType.UNSUBSCRIBE -> subscriptionIds(params).forEach { id -> scope.run { subscriptionService.deleteSubscription(id) } }
            ServerActionType.DUTY_ACCESS_ALLOW -> dutyAccess.change(scope.userId, allowed = true)
            ServerActionType.DUTY_ACCESS_DECLINE -> dutyAccess.decline(scope.userId, action.turnId)
        }
    }

    private fun describe(action: AssistantAction): String = when (action.type) {
        ServerActionType.BOOKMARK_ADD -> "북마크했어요"
        ServerActionType.BOOKMARK_REMOVE -> "북마크를 해제했어요"
        ServerActionType.SUBSCRIBE -> "알림을 받기 시작했어요"
        ServerActionType.UNSUBSCRIBE -> "알림 구독을 해지했어요"
        ServerActionType.DUTY_ACCESS_ALLOW -> AssistantDutyAccess.ALLOWED
        ServerActionType.DUTY_ACCESS_DECLINE -> AssistantDutyAccess.DECLINED
    }

    private fun validate(spec: ServerActionSpec) {
        when (spec.type) {
            ServerActionType.BOOKMARK_ADD, ServerActionType.BOOKMARK_REMOVE ->
                require(spec.target != null || (spec.params["refs"] as? Collection<*>)?.isNotEmpty() == true) { "북마크할 항목이 없습니다" }
            ServerActionType.SUBSCRIBE -> subscriptionRequest(spec.params)
            ServerActionType.UNSUBSCRIBE -> require(subscriptionIds(spec.params).isNotEmpty()) { "해지할 구독이 없습니다" }
            ServerActionType.DUTY_ACCESS_ALLOW, ServerActionType.DUTY_ACCESS_DECLINE -> Unit
        }
    }

    private fun targets(action: AssistantAction, params: Map<String, Any?>): List<EntityRef> =
        (listOfNotNull(action.target?.let(EntityRef::parse)) +
            (params["refs"] as? Collection<*>).orEmpty().mapNotNull { EntityRef.parse(it?.toString()) })
            .distinct()
            .take(MAX_TARGETS)

    private fun subscriptionIds(params: Map<String, Any?>): List<Long> =
        (params["subscriptionIds"] as? Collection<*>).orEmpty().mapNotNull { it?.toString()?.toLongOrNull() }.distinct().take(MAX_TARGETS)

    private fun subscriptionRequest(params: Map<String, Any?>): SubscriptionCreateRequest {
        fun text(key: String) = params[key]?.toString()?.trim()?.takeIf(String::isNotEmpty)
        fun id(key: String) = text(key)?.toLongOrNull()
        return SubscriptionCreateRequest(
            type = text("type")?.let { raw -> SubscriptionType.entries.firstOrNull { it.name == raw } }
                ?: throw IllegalArgumentException("구독 종류가 올바르지 않습니다"),
            keyword = text("keyword"),
            hostId = id("hostId"),
            eventTypeCode = text("eventTypeCode"),
            companyId = id("companyId"),
            volunteerOrganizationId = id("volunteerOrganizationId"),
            region = text("region")?.let { raw -> WorkRegion.entries.firstOrNull { it.name == raw } },
            sigungu = text("sigungu"),
            eligibility = text("eligibility")?.let { raw -> VolunteerEligibility.entries.firstOrNull { it.name == raw } },
        )
    }

    private fun newId(): String = ByteArray(ID_BYTES).also(random::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    companion object {
        private const val ID_BYTES = 18
        private const val MAX_LABEL_LENGTH = 60
        private const val MAX_PARAMS_LENGTH = 1_000
        private const val MAX_TARGETS = 20
        private val TTL: Duration = Duration.ofDays(14)
    }
}

data class AssistantActionResult(
    val actionId: String,
    val status: AssistantActionStatus,
    val message: String,
    val alreadyHandled: Boolean = false,
    /** 멈춰 둔 질문을 같은 메시지 ID 로 다시 보내면 이어서 답한다 */
    val resendQuestion: Boolean = false,
)
