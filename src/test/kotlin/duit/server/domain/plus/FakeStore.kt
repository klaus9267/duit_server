package duit.server.domain.plus

import duit.server.domain.plus.entity.PlusStatus
import duit.server.domain.plus.entity.PlusStore
import duit.server.infrastructure.external.store.StorePurchase
import duit.server.infrastructure.external.store.StoreSubscription
import duit.server.infrastructure.external.store.StoreUnavailableException
import duit.server.infrastructure.external.store.SubscriptionStoreClient
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** 시험이 정한 대로 답하는 스토어 */
class FakeStore(override val store: PlusStore) : SubscriptionStoreClient {
    override var isConfigured = true

    /** 멈췄다. 무엇을 물어도 답하지 않는다 */
    var down = false

    /** 묻는 말에는 답하지만 구매를 받았다는 말은 받지 않는다 */
    var refusesAcknowledgement = false

    /** 구매마다 할 답. 없으면 스토어가 모르는 구매다 */
    val answers = ConcurrentHashMap<String, StoreSubscription>()

    val asked = CopyOnWriteArrayList<String>()
    val acknowledged = CopyOnWriteArrayList<String>()

    override fun identify(proof: String) = StorePurchase(key = proof, token = "token-$proof")

    override fun fetch(purchase: StorePurchase): StoreSubscription? {
        asked += purchase.key
        requireUp()
        return answers[purchase.key]
    }

    override fun acknowledge(purchase: StorePurchase) {
        requireUp()
        if (refusesAcknowledgement) throw StoreUnavailableException("권한이 없다")
        acknowledged += purchase.key
    }

    override fun purchaseKeyOf(notification: String): String? = notification.also { require(it != UNREADABLE) }.ifEmpty { null }

    private fun requireUp() {
        if (down) throw StoreUnavailableException("멈췄다")
    }

    companion object {
        const val UNREADABLE = "?"

        fun active(expiresAt: Instant, autoRenews: Boolean = true) = StoreSubscription(PlusStatus.ACTIVE, autoRenews, expiresAt)
    }
}
