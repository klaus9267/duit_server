package duit.server.domain.plus.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.domain.common.extensions.findByIdOrThrow
import duit.server.domain.plus.entity.PlusStore
import duit.server.domain.plus.entity.PlusSubscription
import duit.server.domain.plus.repository.PlusSubscriptionRepository
import duit.server.domain.user.repository.UserRepository
import duit.server.infrastructure.external.store.StorePurchase
import duit.server.infrastructure.external.store.StoreSubscription
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** 스토어의 답을 적는다. 스토어에 묻는 일은 부르는 쪽이 이 트랜잭션 밖에서 한다 */
@Service
@Transactional
class PlusSubscriptionWriter(
    private val plusSubscriptionRepository: PlusSubscriptionRepository,
    private val userRepository: UserRepository,
    private val plusPlanService: PlusPlanService,
) {
    /**
     * 산 구독을 [userId] 에게 잇는다. 다른 회원이 쓰고 있는 구독은 [move] 일 때만 옮긴다.
     * 처음 보는 구독인데 플러스를 쓸 수 없으면 적지 않고, 다른 회원의 구독이면 옮기지 않는다.
     *
     * @throws org.springframework.dao.DataIntegrityViolationException 같은 구독을 다른 요청이 먼저 이었다. 다시 부르면 된다
     */
    fun link(
        userId: Long,
        store: PlusStore,
        purchase: StorePurchase,
        answer: StoreSubscription?,
        askedAt: LocalDateTime,
        move: Boolean,
        now: LocalDateTime = LocalDateTime.now(),
    ) {
        val user = userRepository.getReferenceById(userId)
        val subscription = plusSubscriptionRepository.findId(store, purchase.key)?.let(plusSubscriptionRepository::findForUpdate)
        val givesPlus = answer?.status?.givesPlus == true
        if (subscription == null) {
            // 스토어가 앱에 준 구매를 스토어가 모른다고 한다. 산 지 얼마 되지 않아 아직 찾지 못하는 것일 수 있어 다시 보내게 한다
            if (answer == null) throw ApiException(ErrorCode.PLUS_STORE_UNAVAILABLE)
            if (!givesPlus) return
            val linked = PlusSubscription(user = user, store = store, purchaseKey = purchase.key, purchaseToken = purchase.token, createdAt = now)
            write(linked, answer, askedAt, now)
            return
        }
        if (subscription.user.id != userId && givesPlus) {
            if (subscription.isUsable(now)) requireMovable(subscription, move, now)
            subscription.moveTo(user, now)
        }
        write(subscription, answer, askedAt, now)
    }

    /** 다시 물어서 들은 답을 적는다. 그사이 탈퇴했으면 아무 일도 하지 않는다 */
    fun take(id: Long, answer: StoreSubscription?, askedAt: LocalDateTime, now: LocalDateTime = LocalDateTime.now()) {
        plusSubscriptionRepository.findForUpdate(id)?.let { write(it, answer, askedAt, now) }
    }

    /** @return 잇따라 답을 듣지 못한 횟수. 그사이 탈퇴했으면 0 */
    fun failCheck(id: Long, now: LocalDateTime = LocalDateTime.now()): Int = plusSubscriptionRepository.findForUpdate(id)?.failCheck(now) ?: 0

    /** 다음에 물을 때를 앞당긴다. 우리가 모르는 구매면 아무 일도 하지 않는다. 앱이 곧 등록한다 */
    fun checkSoon(store: PlusStore, purchaseKey: String, now: LocalDateTime = LocalDateTime.now()) {
        plusSubscriptionRepository.checkSoon(store, purchaseKey, now)
    }

    /** 운영자가 [lastDay] 까지 준다. 이미 준 것이 있으면 기간을 바꾼다 */
    fun give(userId: Long, lastDay: LocalDate, now: LocalDateTime = LocalDateTime.now()) {
        val user = userRepository.findByIdOrThrow(userId)
        val gift = findGift(userId)
            ?: plusSubscriptionRepository.save(PlusSubscription(user = user, store = PlusStore.GIFT, purchaseKey = "$userId", createdAt = now))
        gift.give(until = lastDay.plusDays(1).atStartOfDay(), dailyQuestions = plusPlanService.plus.dailyQuestions)
    }

    fun takeBack(userId: Long, now: LocalDateTime = LocalDateTime.now()) {
        findGift(userId)?.end(now)
    }

    private fun findGift(userId: Long): PlusSubscription? =
        plusSubscriptionRepository.findId(PlusStore.GIFT, "$userId")?.let(plusSubscriptionRepository::findForUpdate)

    private fun write(subscription: PlusSubscription, answer: StoreSubscription?, askedAt: LocalDateTime, now: LocalDateTime) {
        subscription.take(answer, askedAt, now, plusPlanService.plus.dailyQuestions)
        // 처음 잇는 구독은 먼저 넣는다. 전 구매부터 잠그면 이미 이은 구독을 고치는 요청과 잠그는 순서가 엇갈린다
        if (subscription.id == null) plusSubscriptionRepository.saveAndFlush(subscription)
        // 요금제를 바꾸거나 다시 구독하면 새 구매가 전 구매를 대신한다
        answer?.replacedKey
            ?.let { plusSubscriptionRepository.findId(subscription.store, it) }
            ?.let(plusSubscriptionRepository::findForUpdate)
            ?.end(now)
    }

    private fun requireMovable(subscription: PlusSubscription, move: Boolean, now: LocalDateTime) {
        if (!move) throw ApiException(ErrorCode.PLUS_LINKED_TO_OTHER)
        if (subscription.movedAt?.let { now < it + MOVE_INTERVAL } == true) {
            throw ApiException(ErrorCode.PLUS_LINKED_TO_OTHER, "구독은 하루에 한 번만 옮길 수 있어요. 내일 다시 해 주세요.")
        }
    }

    companion object {
        /** 구독 하나를 여럿이 돌려 쓰지 못하게 한다. 처음 옮기는 것은 바로 된다. 다른 계정으로 로그인한 채 샀을 수 있다 */
        private val MOVE_INTERVAL: Duration = Duration.ofDays(1)
    }
}
