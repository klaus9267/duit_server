package duit.server.infrastructure.external.store

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import duit.server.domain.plus.config.PlusProperties
import duit.server.domain.plus.entity.PlusStatus
import duit.server.domain.plus.entity.PlusStore
import io.jsonwebtoken.Claims
import io.jsonwebtoken.Jwts
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.Date

/**
 * App Store Server API. 앱이 보내는 것은 App Store 가 기기에 준 서명된 거래(StoreKit 2 의 `jwsRepresentation`)다.
 * 그 거래에서는 어느 구독인지만 읽고, 살아 있는지는 Apple 에 다시 묻는다
 */
@Component
class AppStoreClient(
    private val properties: PlusProperties,
    private val restClient: RestClient = storeRestClient(),
    private val signedData: AppStoreSignedData = AppStoreSignedData(),
) : SubscriptionStoreClient {
    private val log = LoggerFactory.getLogger(javaClass)
    private val objectMapper = jacksonObjectMapper()
    private val privateKey: PrivateKey? = readPrivateKey(properties.apple.privateKey)

    override val store = PlusStore.APPLE

    override val isConfigured = privateKey != null && properties.apple.keyId.isNotBlank() && properties.apple.issuerId.isNotBlank()

    override fun identify(proof: String): StorePurchase {
        val transaction = signedData.read(proof)
        require(transaction["bundleId"] == properties.appId && transaction["productId"] == properties.productId) { "듀잇 플러스가 아닙니다" }
        return StorePurchase(
            key = transaction.originalTransactionId(),
            sandbox = transaction["environment"] != "Production",
        )
    }

    override fun fetch(purchase: StorePurchase): StoreSubscription? {
        val response = request(purchase) ?: return null
        val last = response.path("data").flatMap { it.path("lastTransactions") }
            .find { it.path("originalTransactionId").asText() == purchase.key }
            ?: return null

        val status = statusOf(last.path("status").asInt())
        val transaction = signedData.read(last.path("signedTransactionInfo").asText())
        val renewal = signedData.read(last.path("signedRenewalInfo").asText())
        val graceUntil = renewal.millis("gracePeriodExpiresDate").takeIf { status == PlusStatus.GRACE_PERIOD }
        return StoreSubscription(
            status = status,
            autoRenews = renewal.millis("autoRenewStatus") == 1L,
            expiresAt = Instant.ofEpochMilli(graceUntil ?: transaction.millis("expiresDate")!!),
            sandbox = purchase.sandbox,
        )
    }

    override fun purchaseKeyOf(notification: String): String? {
        val signedPayload = objectMapper.readTree(notification).path("signedPayload").asText()
        val data = signedData.read(signedPayload)["data"] as? Map<*, *> ?: return null
        val transaction = data["signedTransactionInfo"] as? String ?: return null
        return signedData.read(transaction).originalTransactionId()
    }

    private fun request(purchase: StorePurchase): JsonNode? = try {
        val body = restClient.get()
            .uri("${if (purchase.sandbox) SANDBOX_URL else PRODUCTION_URL}/inApps/v1/subscriptions/{transactionId}", purchase.key)
            .headers { it.setBearerAuth(authorization()) }
            .retrieve()
            .body(String::class.java)
        objectMapper.readTree(body.orEmpty())
    } catch (e: HttpClientErrorException) {
        val errorCode = runCatching { objectMapper.readTree(e.responseBodyAsString).path("errorCode").asLong() }.getOrNull()
        if (e.statusCode != HttpStatus.NOT_FOUND || errorCode !in UNKNOWN_PURCHASE) {
            throw StoreUnavailableException("App Store 가 ${e.statusCode.value()} ($errorCode) 로 답했다", e)
        }
        null
    } catch (e: RestClientException) {
        throw StoreUnavailableException("App Store 에 물을 수 없다 (${e.javaClass.simpleName})", e)
    }

    @Suppress("DEPRECATION") // Apple 의 문서는 aud 를 배열이 아닌 글자 하나로 적는다
    private fun authorization(): String {
        val now = Instant.now()
        return Jwts.builder()
            .header().keyId(properties.apple.keyId).type("JWT").and()
            .issuer(properties.apple.issuerId)
            .issuedAt(Date.from(now))
            .expiration(Date.from(now + TOKEN_VALIDITY))
            .audience().single("appstoreconnect-v1")
            .claim("bid", properties.appId)
            .signWith(privateKey, Jwts.SIG.ES256)
            .compact()
    }

    private fun readPrivateKey(text: String): PrivateKey? {
        if (text.isBlank()) return null
        return try {
            val body = text.replace("\\n", "\n").lines().filterNot { it.startsWith("-----") }.joinToString("") { it.trim() }
            KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)))
        } catch (e: Exception) {
            // 키 하나가 잘못됐다고 서버를 못 뜨게 하지 않는다. 사는 것만 받지 않는다. 예외 메시지에는 키가 섞일 수 있어 적지 않는다
            log.error("App Store 키(APPLE_IAP_PRIVATE_KEY)를 읽을 수 없어 App Store 구매를 받지 않는다: {}", e.javaClass.simpleName)
            null
        }
    }

    companion object {
        const val PRODUCTION_URL = "https://api.storekit.apple.com"
        const val SANDBOX_URL = "https://api.storekit-sandbox.apple.com"
        private val TOKEN_VALIDITY: Duration = Duration.ofMinutes(10)

        /** TransactionIdNotFound, OriginalTransactionIdNotFound. 다른 404 는 잠깐 찾지 못한 것일 수 있다 */
        private val UNKNOWN_PURCHASE = setOf(4_040_010L, 4_040_005L)

        private fun Claims.originalTransactionId(): String = requireNotNull(this["originalTransactionId"] as? String) { "거래 번호가 없습니다" }

        private fun statusOf(code: Int): PlusStatus = when (code) {
            1 -> PlusStatus.ACTIVE
            2, 5 -> PlusStatus.ENDED // 만료, 환불
            3 -> PlusStatus.ON_HOLD
            4 -> PlusStatus.GRACE_PERIOD
            else -> throw StoreUnavailableException("App Store 가 모르는 상태($code)를 알려 주었다")
        }
    }
}
