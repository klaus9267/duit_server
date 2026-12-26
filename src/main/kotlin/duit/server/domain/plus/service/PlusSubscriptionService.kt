package duit.server.domain.plus.service

import duit.server.application.common.ErrorCode
import duit.server.application.common.ThrottledLogger
import duit.server.application.exception.ApiException
import duit.server.domain.common.limit.FailureLimiter
import duit.server.domain.plus.entity.PlusStore
import duit.server.domain.plus.repository.DuePurchase
import duit.server.domain.plus.repository.PlusSubscriptionRepository
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.store.StorePurchase
import duit.server.infrastructure.external.store.StoreUnavailableException
import duit.server.infrastructure.external.store.SubscriptionStoreClient
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/**
 * 스토어에서 산 구독을 회원에게 잇고, 이어지는 동안 스토어와 맞춘다.
 *
 * - 구독이 살아 있는지는 스토어에 직접 물어 본 답으로만 정한다. 앱이 보낸 것과 스토어의 알림에서는 어느 구독인지만 읽는다
 * - 스토어에 묻는 동안에는 DB 연결을 잡지 않는다
 * - 답을 듣지 못하면 쓰던 대로 두고 나중에 다시 묻는다 ([duit.server.domain.plus.entity.PlusSubscription.plusUntil])
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PlusSubscriptionService(
    clients: List<SubscriptionStoreClient>,
    private val plusSubscriptionRepository: PlusSubscriptionRepository,
    private val writer: PlusSubscriptionWriter,
    private val discordService: DiscordService,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val unreadableNotification = ThrottledLogger(log)
    private val clients: Map<PlusStore, SubscriptionStoreClient> = clients.associateBy { it.store }
    private val registrations = FailureLimiter(maxFailures = 20, window = Duration.ofMinutes(10), message = "잠시 뒤에 다시 시도해 주세요.")
    private val alertedAt = ConcurrentHashMap<PlusStore, LocalDateTime>()

    /** 지금 산 것을 받을 수 있는 스토어 */
    val openStores: List<PlusStore>
        get() = PlusStore.entries.filter { clients[it]?.isConfigured == true }

    /**
     * 앱이 알린 구매를 [userId] 에게 잇는다. 같은 구매를 여러 번 알려도 된다.
     *
     * @param proof 스토어가 그 계정의 기기에만 준 값 ([SubscriptionStoreClient.identify])
     * @param move 다른 회원이 쓰고 있으면 옮긴다
     */
    fun register(userId: Long, store: PlusStore, proof: String, move: Boolean) {
        val client = requireNotNull(clients[store]) { "구독을 파는 스토어가 아닙니다" }
        if (!client.isConfigured) throw ApiException(ErrorCode.FEATURE_NOT_READY)
        registrations.count("$userId")

        val purchase = client.identify(proof)
        val askedAt = LocalDateTime.now()
        val answer = try {
            client.fetch(purchase)
        } catch (e: StoreUnavailableException) {
            // 돈을 냈는데 아직 쓰지 못한다. 키가 틀렸으면 저절로 풀리지 않으므로 바로 알린다
            log.warn("앱이 알린 구독을 {} 에 묻지 못했다 - userId: {}", store, userId, e)
            alert(store, e)
            throw ApiException(ErrorCode.PLUS_STORE_UNAVAILABLE)
        }
        if (answer == null) log.warn("앱이 알린 구독을 {} 가 모른다 - userId: {}", store, userId)
        val link = { writer.link(userId, store, purchase, answer, askedAt, move) }
        try {
            link()
        } catch (_: DataIntegrityViolationException) {
            link() // 같은 구매를 다른 요청이 먼저 이었다
        }
        if (answer?.needsAcknowledgement == true) acknowledge(client, purchase)
    }

    /** 스토어가 구독이 바뀌었다고 알렸다. 알림이 말한 내용은 쓰지 않고 곧 스토어에 물어 확인한다 */
    fun receiveNotification(store: PlusStore, notification: String) {
        val purchaseKey = try {
            clients.getValue(store).purchaseKeyOf(notification)
        } catch (e: Exception) {
            // 다시 보내도 읽을 수 없으므로 받은 것으로 한다. 진짜 알림이었어도 하루 안에 다시 물을 때 안다
            unreadableNotification.warn("$store 의 알림을 읽을 수 없다", e)
            return
        }
        purchaseKey?.let { writer.checkSoon(store, it) }
    }

    /** 물을 때가 된 구독을 스토어에 다시 묻는다 */
    fun checkDue(now: LocalDateTime = LocalDateTime.now()) {
        val silentStores = mutableSetOf<PlusStore>()
        for (due in plusSubscriptionRepository.findDue(now, Limit.of(CHECKS_PER_RUN))) {
            if (due.store in silentStores) continue
            try {
                check(due)
            } catch (e: Exception) {
                // 스토어가 멈췄으면 나머지도 기다리다 끝난다. 이번에는 그 스토어에 그만 묻는다
                if (e is StoreUnavailableException) silentStores += due.store
                reportFailure(due, e, failures = writer.failCheck(due.id))
            }
        }
    }

    private fun check(due: DuePurchase) {
        val client = clients.getValue(due.store)
        if (!client.isConfigured) throw StoreUnavailableException("${due.store} 에 물을 키가 없다")
        val purchase = StorePurchase(due.purchaseKey, due.purchaseToken, due.sandbox)
        val askedAt = LocalDateTime.now()
        val answer = client.fetch(purchase)
        writer.take(due.id, answer, askedAt)
        if (answer?.needsAcknowledgement != true) return
        try {
            client.acknowledge(purchase)
        } catch (e: StoreUnavailableException) {
            // 묻는 것은 되므로 스토어가 멈춘 것으로 보지 않는다. 다른 구독에는 계속 묻는다
            throw IllegalStateException("구독을 받았다고 알리지 못했다: ${e.message}", e)
        }
    }

    /** 스토어에 받았다고 알리지 못해도 산 사람은 바로 쓴다. 스토어가 환불하기 전에 다시 알리도록 곧 다시 묻는다 */
    private fun acknowledge(client: SubscriptionStoreClient, purchase: StorePurchase) = try {
        client.acknowledge(purchase)
    } catch (e: StoreUnavailableException) {
        log.warn("구독을 받았다고 {} 에 알리지 못했다. 곧 다시 한다", client.store, e)
        writer.checkSoon(client.store, purchase.key)
    }

    private fun reportFailure(due: DuePurchase, e: Exception, failures: Int) {
        log.warn("구독을 {} 에 다시 묻지 못했다 (잇따라 {}번째) - id: {}", due.store, failures, due.id, e)
        if (failures >= ALERT_AFTER_FAILURES) alert(due.store, e)
    }

    private fun alert(store: PlusStore, e: Exception) {
        val now = LocalDateTime.now()
        if (alertedAt[store]?.let { now < it + ALERT_INTERVAL } == true) return
        alertedAt[store] = now
        discordService.sendServerErrorNotification(
            errorCode = "PLUS_CHECK_ERROR",
            message = "구독을 $store 에서 확인할 수 없습니다: ${e.message}",
            path = "Plus/check",
            timestamp = now,
            exception = e,
        )
    }

    companion object {
        private const val CHECKS_PER_RUN = 50

        /** 처음 듣지 못한 때부터 두 시간 반쯤 지났다. 산 사람이 막히기까지는 며칠 남았다 */
        private const val ALERT_AFTER_FAILURES = 6
        private val ALERT_INTERVAL: Duration = Duration.ofHours(12)
    }
}
