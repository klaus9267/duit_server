package duit.server.infrastructure.external.store

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.google.auth.oauth2.GoogleCredentials
import duit.server.domain.common.extensions.sha256Hex
import duit.server.domain.plus.config.PlusProperties
import duit.server.domain.plus.entity.PlusStatus
import duit.server.domain.plus.entity.PlusStore
import org.slf4j.LoggerFactory
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.io.IOException
import java.time.Instant
import java.util.Base64

/**
 * Google Play Developer API. 앱이 보내는 것은 구매 토큰이다. 짐작할 수 없고 그 스토어 계정의 기기만 받으므로 따로 서명을 보지 않는다.
 * 토큰이 길어 [StorePurchase.key] 는 토큰의 SHA-256 이다
 */
@Component
class GooglePlayClient(
    private val properties: PlusProperties,
    private val restClient: RestClient = storeRestClient(),
    /** 테스트에서만 준다 */
    accessToken: (() -> String)? = null,
) : SubscriptionStoreClient {
    private val log = LoggerFactory.getLogger(javaClass)
    private val objectMapper = jacksonObjectMapper()
    private val accessToken: (() -> String)? = accessToken ?: readCredentials(properties.google.credentialsJson)

    override val store = PlusStore.GOOGLE

    override val isConfigured = this.accessToken != null

    override fun identify(proof: String): StorePurchase {
        require(PURCHASE_TOKEN.matches(proof)) { "구매 토큰이 아닙니다" }
        return StorePurchase(key = proof.toByteArray().sha256Hex(), token = proof)
    }

    override fun fetch(purchase: StorePurchase): StoreSubscription? {
        val response = request(HttpMethod.GET, "$PURCHASES/subscriptionsv2/tokens/{token}", purchase) ?: return null
        val item = response.path("lineItems").find { it.path("productId").asText() == properties.productId }
        requireNotNull(item) { "듀잇 플러스가 아닙니다" }

        val status = statusOf(response.path("subscriptionState").asText())
        return StoreSubscription(
            status = status,
            autoRenews = item.path("autoRenewingPlan").path("autoRenewEnabled").asBoolean(),
            // 아직 결제하지 않은 구매에는 끝나는 때가 없다
            expiresAt = item.path("expiryTime").textValue()?.let(Instant::parse) ?: Instant.now(),
            sandbox = response.has("testPurchase"),
            needsAcknowledgement = status.givesPlus && response.path("acknowledgementState").asText() == "ACKNOWLEDGEMENT_STATE_PENDING",
            replacedKey = response.path("linkedPurchaseToken").textValue()?.toByteArray()?.sha256Hex(),
        )
    }

    override fun acknowledge(purchase: StorePurchase) {
        request(HttpMethod.POST, "$PURCHASES/subscriptions/${properties.productId}/tokens/{token}:acknowledge", purchase)
            ?: throw StoreUnavailableException("Google Play 가 받았다는 말을 받지 않는다")
    }

    /** Cloud Pub/Sub 이 보낸 실시간 개발자 알림 */
    override fun purchaseKeyOf(notification: String): String? {
        val data = objectMapper.readTree(notification).path("message").path("data").asText()
        val event = objectMapper.readTree(Base64.getDecoder().decode(data))
        if (event.path("packageName").asText() != properties.appId) return null
        return listOf("subscriptionNotification", "voidedPurchaseNotification")
            .firstNotNullOfOrNull { event.path(it).path("purchaseToken").textValue() }
            ?.toByteArray()?.sha256Hex()
    }

    private fun request(method: HttpMethod, path: String, purchase: StorePurchase): JsonNode? = try {
        val body = restClient.method(method)
            .uri(BASE_URL + path, properties.appId, purchase.token)
            .headers { it.setBearerAuth(accessToken!!()) }
            .apply { if (method == HttpMethod.POST) contentType(MediaType.APPLICATION_JSON).body("{}") }
            .retrieve()
            .body(String::class.java)
        objectMapper.readTree(body.orEmpty())
    } catch (e: HttpClientErrorException) {
        if (e.statusCode !in UNKNOWN_PURCHASE) throw StoreUnavailableException("Google Play 가 ${e.statusCode.value()} 로 답했다", e)
        null
    } catch (e: RestClientException) {
        // 메시지에 구매 토큰이 든 주소가 섞일 수 있어 원래 예외를 남기지 않는다
        throw StoreUnavailableException("Google Play 에 물을 수 없다 (${e.javaClass.simpleName})")
    } catch (e: IOException) {
        throw StoreUnavailableException("Google 로그인에 실패했다 (${e.javaClass.simpleName})", e)
    }

    private fun readCredentials(json: String): (() -> String)? {
        if (json.isBlank()) return null
        return try {
            val credentials = GoogleCredentials.fromStream(json.byteInputStream()).createScoped(SCOPE);
            { credentials.refreshIfExpired(); credentials.accessToken.tokenValue }
        } catch (e: Exception) {
            // 키 하나가 잘못됐다고 서버를 못 뜨게 하지 않는다. 사는 것만 받지 않는다. 예외 메시지에는 키가 섞일 수 있어 적지 않는다
            log.error("Google Play 키(GOOGLE_PLAY_KEY_JSON)를 읽을 수 없어 Google Play 구매를 받지 않는다: {}", e.javaClass.simpleName)
            null
        }
    }

    companion object {
        const val BASE_URL = "https://androidpublisher.googleapis.com"
        private const val PURCHASES = "/androidpublisher/v3/applications/{packageName}/purchases"
        private const val SCOPE = "https://www.googleapis.com/auth/androidpublisher"
        private val PURCHASE_TOKEN = Regex("[A-Za-z0-9._~-]{20,1000}")

        /** 토큰이 틀렸거나, 끝난 지 오래되어 스토어가 잊었다 */
        private val UNKNOWN_PURCHASE = setOf(HttpStatus.BAD_REQUEST, HttpStatus.NOT_FOUND, HttpStatus.GONE)

        private fun statusOf(state: String): PlusStatus = when (state.removePrefix("SUBSCRIPTION_STATE_")) {
            "ACTIVE", "CANCELED" -> PlusStatus.ACTIVE // 갱신을 껐어도 기간이 끝날 때까지 쓴다
            "IN_GRACE_PERIOD" -> PlusStatus.GRACE_PERIOD
            "ON_HOLD", "PAUSED", "PENDING" -> PlusStatus.ON_HOLD
            "EXPIRED", "PENDING_PURCHASE_CANCELED" -> PlusStatus.ENDED
            else -> throw StoreUnavailableException("Google Play 가 모르는 상태($state)를 알려 주었다")
        }
    }
}
