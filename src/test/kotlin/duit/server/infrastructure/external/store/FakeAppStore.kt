package duit.server.infrastructure.external.store

import io.jsonwebtoken.Jwts
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.time.Instant

/**
 * App Store 와 같은 모양으로 서명한다. 이 [root] 를 믿는 [AppStoreSignedData] 만 받아들인다
 *
 * @param forgedRootSignature 루트의 열쇠 없이 중간 인증서를 지어낼 때 적을 서명
 */
class FakeAppStore(
    leafMarker: String = "1.2.840.113635.100.6.11.1",
    intermediateMarker: String = "1.2.840.113635.100.6.2.1",
    intermediateIsCa: Boolean = true,
    leafUntil: Instant = Instant.parse("2045-01-01T00:00:00Z"),
    forgedRootSignature: ByteArray? = null,
) {
    private val rootKeys = TestCertificates.keyPair()
    private val intermediateKeys = TestCertificates.keyPair()
    private val leafKeys = TestCertificates.keyPair()

    val root: X509Certificate =
        TestCertificates.issue("Fake Root", rootKeys.public, "Fake Root", rootKeys.private, isCa = true, marker = OTHER_MARKER, until = FAR)
    private val intermediate =
        TestCertificates.issue(
            "Fake Intermediate", intermediateKeys.public, "Fake Root", rootKeys.private, intermediateIsCa, intermediateMarker, FAR, forgedRootSignature,
        )
    private val leaf =
        TestCertificates.issue("Fake App Store", leafKeys.public, "Fake Intermediate", intermediateKeys.private, isCa = false, leafMarker, leafUntil)

    fun sign(
        claims: Map<String, Any?>,
        signedAt: Instant = Instant.now(),
        chain: List<X509Certificate> = listOf(leaf, intermediate, root),
        key: PrivateKey = leafKeys.private,
        compressed: Boolean = false,
    ): String = Jwts.builder()
        .header().x509Chain(chain).and()
        .claims(claims + ("signedDate" to signedAt.toEpochMilli()))
        .apply { if (compressed) compressWith(Jwts.ZIP.DEF) }
        .signWith(key, Jwts.SIG.ES256)
        .compact()

    companion object {
        /** App Store 의 구매에 서명하는 인증서에는 없는 표시 */
        const val OTHER_MARKER = "1.2.840.113635.100.6.1.2"
        private val FAR = Instant.parse("2045-01-01T00:00:00Z")
    }
}
