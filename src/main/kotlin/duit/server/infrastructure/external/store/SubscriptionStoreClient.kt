package duit.server.infrastructure.external.store

import duit.server.domain.plus.entity.PlusStatus
import duit.server.domain.plus.entity.PlusStore
import java.time.Instant

/** 앱이 구독을 산 스토어. 구독이 살아 있는지는 앱의 말이나 스토어의 알림이 아니라 여기에 물어 본 답으로만 정한다 */
interface SubscriptionStoreClient {
    val store: PlusStore

    /** 물어볼 키가 있는지. 없으면 이 스토어에서 산 것을 받지 않는다 */
    val isConfigured: Boolean

    /**
     * 앱이 보낸 [proof] 로 어느 구독인지 안다. 그 스토어 계정의 기기만 가질 수 있는 값이어야 한다.
     *
     * @throws IllegalArgumentException 우리 앱에서 산 듀잇 플러스가 아니다
     */
    fun identify(proof: String): StorePurchase

    /**
     * 구독의 지금 상태를 묻는다. 스토어가 모르는 구독이면 null.
     *
     * @throws IllegalArgumentException 듀잇 플러스가 아닌 구독이다
     * @throws StoreUnavailableException 답을 듣지 못했다. 나중에 다시 묻는다
     */
    fun fetch(purchase: StorePurchase): StoreSubscription?

    /** 산 것을 잘 받았다고 알린다. 제때 알리지 않으면 스토어가 환불한다 */
    fun acknowledge(purchase: StorePurchase) = Unit

    /** 스토어가 보낸 알림이 어느 구독의 것인지. 우리가 볼 것이 없는 알림이면 null */
    fun purchaseKeyOf(notification: String): String?
}

/** 스토어에서 산 구독 하나를 가리킨다 */
data class StorePurchase(
    /** 구독이 이어지는 동안 바뀌지 않는 값 */
    val key: String,

    /** 스토어에 물을 때 [key] 말고 따로 필요한 값 */
    val token: String? = null,

    /** 돈이 오가지 않는 시험 구매 */
    val sandbox: Boolean = false,
)

/** 스토어가 알려 준 구독의 지금 */
data class StoreSubscription(
    val status: PlusStatus,

    /** 끝나면 다시 결제한다 */
    val autoRenews: Boolean,

    /** 이번에 결제한 기간이나 봐주는 기간이 끝나는 때 */
    val expiresAt: Instant,
    val sandbox: Boolean = false,
    val needsAcknowledgement: Boolean = false,

    /** 이 구독이 대신하는 전 구독의 [StorePurchase.key] */
    val replacedKey: String? = null,
)

/** 스토어의 답을 듣지 못했다. 구독이 끝난 것이 아니다. 메시지에는 구매 토큰이 든 주소를 적지 않는다 */
class StoreUnavailableException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
