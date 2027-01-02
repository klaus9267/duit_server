package duit.server.infrastructure.external.store

import io.jsonwebtoken.Jwts
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Instant
import java.util.Base64

class AppStoreSignedDataTest {
    private val appStore = FakeAppStore()
    private val claims = mapOf("originalTransactionId" to "1000000123")

    @Test
    fun `App Store 가 서명한 글을 읽는다`() {
        assertThat(AppStoreSignedData(appStore.root).read(appStore.sign(claims))["originalTransactionId"]).isEqualTo("1000000123")
    }

    @Test
    fun `저장소에 넣어 둔 루트 인증서를 읽고, 그 루트에서 나오지 않은 서명은 믿지 않는다`() {
        assertRefused(appStore.sign(claims), AppStoreSignedData())
    }

    @Test
    fun `다른 루트에서 나온 서명은 믿지 않는다`() {
        assertRefused(FakeAppStore().sign(claims))
    }

    /** 17.0.3 전의 자바는 이 서명을 맞다고 한다 (CVE-2022-21449). 그런 자바로 서버를 돌리면 누구나 App Store 인 척할 수 있다 */
    @Test
    fun `루트의 서명을 0으로 채워 지어낸 인증서는 믿지 않는다`() {
        assertRefused(FakeAppStore(forgedRootSignature = TestCertificates.BLANK_SIGNATURE).sign(claims))
    }

    @Test
    fun `같은 루트에서 나왔어도 App Store 의 인증서가 아니면 믿지 않는다`() {
        val developer = FakeAppStore(leafMarker = FakeAppStore.OTHER_MARKER)
        assertRefused(developer.sign(claims), AppStoreSignedData(developer.root))
    }

    @Test
    fun `중간 인증서가 App Store 의 것이 아니거나 인증서를 내줄 수 없는 것이면 믿지 않는다`() {
        listOf(FakeAppStore(intermediateMarker = FakeAppStore.OTHER_MARKER), FakeAppStore(intermediateIsCa = false)).forEach {
            assertRefused(it.sign(claims), AppStoreSignedData(it.root))
        }
    }

    @Test
    fun `인증서의 열쇠로 서명하지 않은 글은 믿지 않는다`() {
        assertRefused(appStore.sign(claims, key = TestCertificates.keyPair().private))
    }

    @Test
    fun `서명한 뒤에 바꾼 글은 믿지 않는다`() {
        val (header, _, signature) = appStore.sign(claims).split('.')
        val changed = """{"originalTransactionId":"999","signedDate":${System.currentTimeMillis()}}"""
        assertRefused("$header.${Base64.getUrlEncoder().withoutPadding().encodeToString(changed.toByteArray())}.$signature")
    }

    @Test
    fun `압축한 글은 풀지 않고 거절한다`() {
        assertRefused(appStore.sign(claims, compressed = true))
    }

    @Test
    fun `서명할 때 인증서가 살아 있었으면 지금은 끝났어도 받아들인다`() {
        val expired = FakeAppStore(leafUntil = Instant.parse("2024-01-01T00:00:00Z"))
        val signedData = AppStoreSignedData(expired.root)

        assertThat(signedData.read(expired.sign(claims, signedAt = Instant.parse("2023-12-31T00:00:00Z")))).isNotEmpty()
        assertRefused(expired.sign(claims, signedAt = Instant.parse("2024-01-02T00:00:00Z")), signedData)
    }

    @Test
    fun `인증서가 하나만 있거나 없으면 믿지 않는다`() {
        assertRefused(appStore.sign(claims, chain = listOf(appStore.root)))
        assertRefused(Jwts.builder().claims(claims).signWith(TestCertificates.keyPair().private, Jwts.SIG.ES256).compact())
    }

    @Test
    fun `공개된 인증서를 비밀 열쇠처럼 써서 서명한 글은 믿지 않는다`() {
        val publicKey = appStore.root.publicKey.encoded
        val forged = Jwts.builder()
            .header().x509Chain(listOf(appStore.root, appStore.root)).and()
            .claims(claims)
            .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(publicKey), Jwts.SIG.HS256)
            .compact()
        assertRefused(forged)
        assertRefused(Jwts.builder().claims(claims).compact()) // 서명이 없다
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "abc", "a.b.c", "{}"])
    fun `서명된 글이 아니면 거절한다`(text: String) = assertRefused(text)

    private fun assertRefused(signed: String, signedData: AppStoreSignedData = AppStoreSignedData(appStore.root)) {
        assertThatThrownBy { signedData.read(signed) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
