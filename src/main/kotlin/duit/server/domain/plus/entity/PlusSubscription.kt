package duit.server.domain.plus.entity

import duit.server.domain.common.extensions.toLocalDateTime
import duit.server.domain.user.entity.User
import duit.server.infrastructure.external.store.StoreSubscription
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Duration
import java.time.LocalDateTime

/**
 * [user] 가 듀잇 플러스를 쓰게 하는 것 하나. 스토어에서 산 구독이거나 운영자가 준 기간이다.
 *
 * 지금 쓰는지는 [plusUntil] 만 보고 안다. 스토어에 제때 다시 묻지 못해도 그때까지는 쓴다.
 */
@Entity
@Table(
    name = "plus_subscriptions",
    uniqueConstraints = [UniqueConstraint(name = "uk_plus_subscriptions_purchase", columnNames = ["store", "purchase_key"])],
    indexes = [
        Index(name = "idx_plus_subscriptions_user", columnList = "user_id, plus_until"),
        Index(name = "idx_plus_subscriptions_next_check", columnList = "next_check_at"),
    ],
)
class PlusSubscription(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    user: User,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    val store: PlusStore,

    /** 구독이 이어지는 동안 바뀌지 않는 값 ([duit.server.infrastructure.external.store.StorePurchase.key]). 준 것이면 회원 ID */
    @Column(nullable = false, updatable = false, length = PURCHASE_KEY_LENGTH)
    val purchaseKey: String,

    @Column(updatable = false, length = PURCHASE_TOKEN_LENGTH)
    val purchaseToken: String? = null,

    /** 처음 등록한 때 */
    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime,
) {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User = user
        protected set

    /** 다른 회원에게서 옮겨 온 때 */
    var movedAt: LocalDateTime? = null
        protected set

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: PlusStatus = PlusStatus.ENDED
        protected set

    @Column(nullable = false)
    var autoRenews: Boolean = false
        protected set

    @Column(nullable = false)
    var sandbox: Boolean = false
        protected set

    /** 이번에 결제한 기간이나, 결제하지 못한 것을 봐주는 기간이 끝나는 때 */
    @Column(nullable = false)
    var expiresAt: LocalDateTime = createdAt
        protected set

    @Column(nullable = false)
    var plusUntil: LocalDateTime = createdAt
        protected set

    /** 이번 기간을 결제할 때 약속한 하루 질문 수. 그 뒤에 숫자를 줄여도 이 기간에는 이만큼 쓴다 */
    @Column(nullable = false)
    var dailyQuestions: Int = 0
        protected set

    /** 마지막으로 들은 답을 스토어에 물은 때 */
    var checkedAt: LocalDateTime? = null
        protected set

    /** 스토어에 다시 물을 때. 끝난 구독과 준 것은 다시 묻지 않는다 */
    var nextCheckAt: LocalDateTime? = null
        protected set

    /** 잇따라 답을 듣지 못한 횟수 */
    @Column(nullable = false)
    var checkFailures: Int = 0
        protected set

    fun isUsable(now: LocalDateTime): Boolean = now < plusUntil

    fun moveTo(user: User, now: LocalDateTime) {
        this.user = user
        movedAt = now
    }

    /**
     * [askedAt] 에 스토어에 물은 답을 적는다. 더 나중에 물은 답을 이미 적었으면 둔다.
     * 스토어가 모르는 구독(null)이면 끝난 것이다. 다만 결제한 기간이 남았으면 잠시 찾지 못한 것으로 보고, 기간이 끝난 뒤에 다시 물어 정한다
     */
    fun take(answer: StoreSubscription?, askedAt: LocalDateTime, now: LocalDateTime, dailyQuestions: Int) {
        if (checkedAt?.let { askedAt < it } == true) return
        checkedAt = askedAt
        // 받았다고 알리는 것까지 해야 끝난다. 알리지 못하고 있으면 계속 센다
        if (answer?.needsAcknowledgement != true) checkFailures = 0
        when {
            answer != null -> follow(answer, now, dailyQuestions)
            now >= expiresAt -> return end(now)
        }
        // 묻는 동안 스토어가 또 바뀌었다고 알렸으면 그대로 두어 곧 다시 묻는다
        val notifiedMeanwhile = nextCheckAt?.let { askedAt < it && it <= now } == true
        if (!notifiedMeanwhile) nextCheckAt = nextCheckAfter(askedAt)
    }

    private fun follow(answer: StoreSubscription, now: LocalDateTime, dailyQuestions: Int) {
        val until = answer.expiresAt.toLocalDateTime()
        if (until != expiresAt) this.dailyQuestions = dailyQuestions
        status = answer.status
        autoRenews = answer.autoRenews
        sandbox = answer.sandbox
        expiresAt = until
        plusUntil = when {
            !status.givesPlus -> minOf(plusUntil, now)
            autoRenews || status == PlusStatus.GRACE_PERIOD -> until + RENEWAL_TOLERANCE
            else -> until
        }
    }

    /** 답을 듣지 못했다. 갈수록 뜸하게 다시 묻는다. @return 잇따라 듣지 못한 횟수 */
    fun failCheck(now: LocalDateTime): Int {
        checkFailures++
        nextCheckAt = now + minOf(FIRST_RETRY.multipliedBy(1L shl (checkFailures - 1).coerceAtMost(10)), MAX_RETRY)
        return checkFailures
    }

    fun end(now: LocalDateTime) {
        status = PlusStatus.ENDED
        autoRenews = false
        plusUntil = minOf(plusUntil, now)
        nextCheckAt = null
    }

    /** 운영자가 [until] 까지 준다 */
    fun give(until: LocalDateTime, dailyQuestions: Int) {
        status = PlusStatus.ACTIVE
        expiresAt = until
        plusUntil = until
        this.dailyQuestions = dailyQuestions
    }

    private fun nextCheckAfter(askedAt: LocalDateTime): LocalDateTime? = when (status) {
        PlusStatus.ACTIVE, PlusStatus.GRACE_PERIOD -> (expiresAt + AFTER_RENEWAL).coerceIn(askedAt + MIN_INTERVAL, askedAt + MAX_INTERVAL)
        PlusStatus.ON_HOLD -> askedAt + MAX_INTERVAL
        PlusStatus.ENDED -> null
    }

    companion object {
        const val PURCHASE_KEY_LENGTH = 64
        const val PURCHASE_TOKEN_LENGTH = 1000

        /** 이어질 구독은 끝나는 때가 지나도 이만큼 더 쓴다. 그사이 스토어나 서버가 멈춰도 돈을 낸 사람이 막히지 않는다. 끝났다는 답을 들으면 바로 끝난다 */
        private val RENEWAL_TOLERANCE: Duration = Duration.ofDays(3)

        /** 갱신 결제가 끝나기를 기다린다 */
        private val AFTER_RENEWAL: Duration = Duration.ofMinutes(5)
        private val MIN_INTERVAL: Duration = Duration.ofHours(1)

        /** 스토어의 알림을 놓쳤어도 하루 안에는 안다 */
        private val MAX_INTERVAL: Duration = Duration.ofDays(1)

        private val FIRST_RETRY: Duration = Duration.ofMinutes(5)
        private val MAX_RETRY: Duration = Duration.ofHours(6)
    }
}
