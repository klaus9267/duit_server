package duit.server.infrastructure.external.store

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import duit.server.domain.plus.config.PlusProperties
import duit.server.domain.plus.entity.PlusStatus
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.io.IOException
import java.security.interfaces.ECPublicKey
import java.time.Instant
import java.util.Base64
import io.jsonwebtoken.Jwts

class AppStoreClientTest {
    private val appStore = FakeAppStore()
    private val keys = TestCertificates.keyPair()
    private val restClient = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(restClient).build()
    private val objectMapper = jacksonObjectMapper()
    private val expiresAt = Instant.parse("2027-02-01T00:00:00Z")

    private val client = client(pem(keys.private.encoded))

    @AfterEach
    fun verifyRequests() = server.verify()

    @Test
    fun `앱이 보낸 거래에서 우리 상품인지와 어느 구독인지를 읽는다`() {
        assertThat(client.identify(appStore.sign(transaction()))).isEqualTo(StorePurchase(key = "1000000123"))
        assertThat(client.identify(appStore.sign(transaction("environment" to "Sandbox"))).sandbox).isTrue()
    }

    @Test
    fun `다른 앱이나 다른 상품의 거래는 받지 않는다`() {
        listOf("bundleId" to "com.example.other", "productId" to "other_monthly").forEach { other ->
            assertThatThrownBy { client.identify(appStore.sign(transaction(other))) }
                .isInstanceOf(IllegalArgumentException::class.java).hasMessage("듀잇 플러스가 아닙니다")
        }
        assertThatThrownBy { client.identify(FakeAppStore().sign(transaction())) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @ParameterizedTest
    @CsvSource("1,ACTIVE", "2,ENDED", "3,ON_HOLD", "4,GRACE_PERIOD", "5,ENDED")
    fun `구독의 지금 상태를 묻는다`(code: Int, status: PlusStatus) {
        val graceUntil = expiresAt.plusSeconds(16 * 86_400)
        expect("https://api.storekit.apple.com/inApps/v1/subscriptions/1000000123")
            .andExpect { request ->
                val token = request.headers.getFirst("Authorization")!!.removePrefix("Bearer ")
                val parsed = Jwts.parser().verifyWith(keys.public as ECPublicKey).build().parseSignedClaims(token)
                assertThat(parsed.header.keyId).isEqualTo("KEY1")
                assertThat(parsed.payload.issuer).isEqualTo("ISSUER")
                assertThat(parsed.payload["bid"]).isEqualTo("com.dutyit.app")
                // 배열이 아니라 글자 하나로 보낸다
                assertThat(objectMapper.readTree(Base64.getUrlDecoder().decode(token.split('.')[1]))["aud"].textValue()).isEqualTo("appstoreconnect-v1")
            }
            .andRespond(withSuccess(answer(code, autoRenewStatus = 1, "gracePeriodExpiresDate" to graceUntil.toEpochMilli()), MediaType.APPLICATION_JSON))

        val subscription = client.fetch(StorePurchase("1000000123"))!!

        assertThat(subscription.status).isEqualTo(status)
        assertThat(subscription.autoRenews).isTrue()
        assertThat(subscription.expiresAt).isEqualTo(if (status == PlusStatus.GRACE_PERIOD) graceUntil else expiresAt)
        assertThat(subscription.needsAcknowledgement).isFalse()
    }

    @Test
    fun `갱신을 끈 시험 구매를 시험 서버에 묻는다`() {
        expect("https://api.storekit-sandbox.apple.com/inApps/v1/subscriptions/1000000123")
            .andRespond(withSuccess(answer(1, autoRenewStatus = 0), MediaType.APPLICATION_JSON))

        val subscription = client.fetch(StorePurchase("1000000123", sandbox = true))!!

        assertThat(subscription.autoRenews).isFalse()
        assertThat(subscription.sandbox).isTrue()
    }

    @Test
    fun `App Store 가 모르는 거래면 null 이다`() {
        listOf(4040010, 4040005).forEach { errorCode ->
            server.reset()
            expect("https://api.storekit.apple.com/inApps/v1/subscriptions/1000000123").andRespond(refuse(HttpStatus.NOT_FOUND, errorCode))
            assertThat(client.fetch(StorePurchase("1000000123"))).isNull()
        }
    }

    @ParameterizedTest
    @CsvSource("404,4040002", "401,0", "429,4290000", "500,5000000", "503,0")
    fun `답을 듣지 못한 것과 구독이 없는 것은 다르다`(status: Int, errorCode: Int) {
        expect("https://api.storekit.apple.com/inApps/v1/subscriptions/1000000123").andRespond(refuse(HttpStatus.valueOf(status), errorCode))
        assertThatThrownBy { client.fetch(StorePurchase("1000000123")) }.isInstanceOf(StoreUnavailableException::class.java)
    }

    @Test
    fun `연결이 끊겨도 구독이 끝난 것으로 보지 않는다`() {
        expect("https://api.storekit.apple.com/inApps/v1/subscriptions/1000000123").andRespond(withException(IOException("끊김")))
        assertThatThrownBy { client.fetch(StorePurchase("1000000123")) }.isInstanceOf(StoreUnavailableException::class.java)
    }

    @Test
    fun `알림에서 어느 구독인지만 읽는다`() {
        val renewed = notification("notificationType" to "DID_RENEW", "data" to mapOf("signedTransactionInfo" to appStore.sign(transaction())))
        val test = notification("notificationType" to "TEST", "data" to mapOf("bundleId" to "com.dutyit.app"))

        assertThat(client.purchaseKeyOf(renewed)).isEqualTo("1000000123")
        assertThat(client.purchaseKeyOf(test)).isNull()
        assertThatThrownBy { client.purchaseKeyOf("""{"signedPayload":"${FakeAppStore().sign(mapOf("data" to emptyMap<String, Any>()))}"}""") }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `키가 없거나 읽을 수 없으면 이 스토어에서 산 것을 받지 않는다`() {
        assertThat(client.isConfigured).isTrue()
        assertThat(client(pem(keys.private.encoded).replace("\n", "\\n")).isConfigured).isTrue()
        listOf("", "-----BEGIN PRIVATE KEY-----\n???\n-----END PRIVATE KEY-----").forEach { assertThat(client(it).isConfigured).isFalse() }
    }

    private fun client(privateKey: String) = AppStoreClient(
        PlusProperties(apple = PlusProperties.Apple(keyId = "KEY1", issuerId = "ISSUER", privateKey = privateKey)),
        restClient.build(),
        AppStoreSignedData(appStore.root),
    )

    private fun expect(url: String) = server.expect(requestTo(url))

    private fun pem(key: ByteArray) = "-----BEGIN PRIVATE KEY-----\n${Base64.getMimeEncoder(64, byteArrayOf(10)).encodeToString(key)}\n-----END PRIVATE KEY-----\n"

    private fun transaction(vararg changes: Pair<String, Any>): Map<String, Any?> = mapOf(
        "originalTransactionId" to "1000000123",
        "transactionId" to "1000000456",
        "bundleId" to "com.dutyit.app",
        "productId" to "duit_plus_monthly",
        "expiresDate" to expiresAt.toEpochMilli(),
        "environment" to "Production",
    ) + changes

    private fun answer(status: Int, autoRenewStatus: Int, vararg renewal: Pair<String, Any>): String = objectMapper.writeValueAsString(
        mapOf(
            "data" to listOf(
                mapOf(
                    "subscriptionGroupIdentifier" to "group",
                    "lastTransactions" to listOf(
                        mapOf("originalTransactionId" to "999", "status" to 2),
                        mapOf(
                            "originalTransactionId" to "1000000123",
                            "status" to status,
                            "signedTransactionInfo" to appStore.sign(transaction()),
                            "signedRenewalInfo" to appStore.sign(mapOf("autoRenewStatus" to autoRenewStatus) + renewal),
                        ),
                    ),
                ),
            ),
        ),
    )

    private fun notification(vararg claims: Pair<String, Any>): String = """{"signedPayload":"${appStore.sign(mapOf(*claims))}"}"""

    private fun refuse(status: HttpStatus, errorCode: Int) =
        withStatus(status).contentType(MediaType.APPLICATION_JSON).body("""{"errorCode":$errorCode,"errorMessage":"message"}""")
}
