package duit.server.infrastructure.external.store

import duit.server.domain.common.extensions.sha256Hex
import duit.server.domain.plus.config.PlusProperties
import duit.server.domain.plus.entity.PlusStatus
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.io.IOException
import java.time.Instant
import java.util.Base64

class GooglePlayClientTest {
    private val token = "abcdefghijklmnopqrstuvwx.AO-J1Ox_1234567890"
    private val purchase = StorePurchase(key = token.toByteArray().sha256Hex(), token = token)
    private val purchases = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/com.dutyit.app/purchases"
    private val restClient = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(restClient).build()
    private val client = GooglePlayClient(PlusProperties(), restClient.build(), accessToken = { "ACCESS" })

    @AfterEach
    fun verifyRequests() = server.verify()

    @Test
    fun `구매 토큰으로 어느 구독인지 안다`() {
        assertThat(client.identify(token)).isEqualTo(purchase)
        listOf("", "short", "$token/../other", "a".repeat(1001)).forEach {
            assertThatThrownBy { client.identify(it) }.isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @ParameterizedTest
    @CsvSource(
        "ACTIVE,ACTIVE", "CANCELED,ACTIVE", "IN_GRACE_PERIOD,GRACE_PERIOD", "ON_HOLD,ON_HOLD", "PAUSED,ON_HOLD", "PENDING,ON_HOLD",
        "EXPIRED,ENDED", "PENDING_PURCHASE_CANCELED,ENDED",
    )
    fun `구독의 지금 상태를 묻는다`(state: String, status: PlusStatus) {
        expectFetch().andExpect(header("Authorization", "Bearer ACCESS")).andRespond(withSuccess(answer(state), MediaType.APPLICATION_JSON))

        val subscription = client.fetch(purchase)!!

        assertThat(subscription).isEqualTo(StoreSubscription(status, autoRenews = true, expiresAt = Instant.parse("2027-02-01T00:00:00.123Z")))
    }

    @Test
    fun `아직 받았다고 알리지 않은 시험 구매가 전 구독을 대신한다`() {
        val body = answer("ACTIVE", acknowledged = false, extra = """, "testPurchase": {}, "linkedPurchaseToken": "old-token"""")
        expectFetch().andRespond(withSuccess(body, MediaType.APPLICATION_JSON))

        val subscription = client.fetch(purchase)!!

        assertThat(subscription.sandbox).isTrue()
        assertThat(subscription.needsAcknowledgement).isTrue()
        assertThat(subscription.replacedKey).isEqualTo("old-token".toByteArray().sha256Hex())
    }

    @Test
    fun `쓸 수 없는 구매는 받았다고 알리지 않는다`() {
        expectFetch().andRespond(withSuccess("""{"subscriptionState":"SUBSCRIPTION_STATE_PENDING","acknowledgementState":"ACKNOWLEDGEMENT_STATE_PENDING",
            "lineItems":[{"productId":"duit_plus_monthly"}]}""", MediaType.APPLICATION_JSON))

        assertThat(client.fetch(purchase)!!.needsAcknowledgement).isFalse()
    }

    @Test
    fun `다른 상품이면 모르는 구매로 보지 않고 거절한다`() {
        expectFetch().andRespond(withSuccess(answer("ACTIVE").replace("duit_plus_monthly", "other"), MediaType.APPLICATION_JSON))
        assertThatThrownBy { client.fetch(purchase) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @ParameterizedTest
    @ValueSource(ints = [400, 404, 410])
    fun `Google Play 가 모르는 토큰이면 null 이다`(status: Int) {
        expectFetch().andRespond(withStatus(HttpStatus.valueOf(status)))
        assertThat(client.fetch(purchase)).isNull()
    }

    @ParameterizedTest
    @ValueSource(ints = [401, 403, 429, 500, 503])
    fun `답을 듣지 못한 것과 구독이 없는 것은 다르다`(status: Int) {
        expectFetch().andRespond(withStatus(HttpStatus.valueOf(status)))
        assertThatThrownBy { client.fetch(purchase) }.isInstanceOf(StoreUnavailableException::class.java)
    }

    @Test
    fun `모르는 상태는 구독이 끝난 것으로 보지 않는다`() {
        expectFetch().andRespond(withSuccess(answer("SOMETHING_NEW"), MediaType.APPLICATION_JSON))
        assertThatThrownBy { client.fetch(purchase) }.isInstanceOf(StoreUnavailableException::class.java)
    }

    @Test
    fun `물을 수 없을 때 남기는 글에 구매 토큰을 적지 않는다`() {
        expectFetch().andRespond(withException(IOException("끊김")))

        val thrown = runCatching { client.fetch(purchase) }.exceptionOrNull()!!

        assertThat(thrown).isInstanceOf(StoreUnavailableException::class.java)
        assertThat(thrown.stackTraceToString()).doesNotContain(token)
    }

    @Test
    fun `산 것을 받았다고 알린다`() {
        val url = "$purchases/subscriptions/duit_plus_monthly/tokens/$token:acknowledge"
        server.expect(requestTo(url)).andExpect(method(HttpMethod.POST)).andExpect(content().json("{}")).andRespond(withStatus(HttpStatus.NO_CONTENT))
        client.acknowledge(purchase)

        server.reset()
        server.expect(requestTo(url)).andRespond(withStatus(HttpStatus.BAD_REQUEST))
        assertThatThrownBy { client.acknowledge(purchase) }.isInstanceOf(StoreUnavailableException::class.java)
    }

    @Test
    fun `알림에서 어느 구독인지만 읽는다`() {
        assertThat(client.purchaseKeyOf(notification(""""subscriptionNotification":{"notificationType":2,"purchaseToken":"$token"}"""))).isEqualTo(purchase.key)
        assertThat(client.purchaseKeyOf(notification(""""voidedPurchaseNotification":{"purchaseToken":"$token"}"""))).isEqualTo(purchase.key)
        assertThat(client.purchaseKeyOf(notification(""""testNotification":{"version":"1.0"}"""))).isNull()
        assertThat(client.purchaseKeyOf(notification(""""subscriptionNotification":{"purchaseToken":"$token"}""", app = "com.example.other"))).isNull()
        assertThatThrownBy { client.purchaseKeyOf("""{"message":{"data":"???"}}""") }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `키가 없거나 읽을 수 없으면 이 스토어에서 산 것을 받지 않는다`() {
        assertThat(client.isConfigured).isTrue()
        listOf("", "{}", "not json").forEach {
            assertThat(GooglePlayClient(PlusProperties(google = PlusProperties.Google(it))).isConfigured).isFalse()
        }
    }

    private fun expectFetch() = server.expect(requestTo("$purchases/subscriptionsv2/tokens/$token"))

    private fun answer(state: String, acknowledged: Boolean = true, extra: String = "") = """
        {
          "subscriptionState": "SUBSCRIPTION_STATE_$state",
          "acknowledgementState": "ACKNOWLEDGEMENT_STATE_${if (acknowledged) "ACKNOWLEDGED" else "PENDING"}",
          "lineItems": [
            {"productId": "duit_plus_monthly", "expiryTime": "2027-02-01T00:00:00.123Z", "autoRenewingPlan": {"autoRenewEnabled": true}}
          ]$extra
        }
    """

    private fun notification(event: String, app: String = "com.dutyit.app"): String {
        val data = Base64.getEncoder().encodeToString("""{"version":"1.0","packageName":"$app","eventTimeMillis":"1",$event}""".toByteArray())
        return """{"message":{"data":"$data","messageId":"1"},"subscription":"projects/p/subscriptions/s"}"""
    }
}
