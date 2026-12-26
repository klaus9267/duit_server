package duit.server.infrastructure.external.store

import io.jsonwebtoken.Claims
import io.jsonwebtoken.JwsHeader
import io.jsonwebtoken.Jwts
import java.security.cert.CertPathValidator
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.util.Date

/**
 * App Store 가 서명해서 주는 글(JWS)을 확인하고 읽는다. 서명한 인증서가 Apple 의 루트 인증서까지 이어지고 App Store 의 것일 때만 믿는다.
 *
 * 폰에 오래 남아 있던 구매도 받아야 하므로, 인증서의 기간은 지금이 아니라 서명한 때를 기준으로 본다.
 */
class AppStoreSignedData(
    private val root: X509Certificate = appleRoot(),
) {
    /** @throws IllegalArgumentException App Store 가 서명한 글이 아니다 */
    fun read(signed: String): Claims = try {
        lateinit var chain: List<X509Certificate>
        val claims = Jwts.parser()
            .keyLocator { header ->
                check(header.algorithm == ALGORITHM)
                // App Store 는 압축하지 않는다. 누가 서명했는지 알기 전에는 풀지 않는다. 풀면 얼마나 커질지 모른다
                check(header.compressionAlgorithm == null)
                chain = (header as JwsHeader).x509Chain
                chain.first().publicKey
            }
            .build()
            .parseSignedClaims(signed)
            .payload
        checkAppStore(chain, signedAt = Date(claims.millis("signedDate")!!))
        claims
    } catch (e: Exception) {
        throw IllegalArgumentException("App Store 가 서명한 것이 아닙니다", e)
    }

    private fun checkAppStore(chain: List<X509Certificate>, signedAt: Date) {
        val (leaf, intermediate) = chain
        check(leaf.getExtensionValue(APP_STORE_OID) != null)
        check(intermediate.getExtensionValue(DEVELOPER_RELATIONS_OID) != null)

        CertPathValidator.getInstance("PKIX").validate(
            CertificateFactory.getInstance("X.509").generateCertPath(listOf(leaf, intermediate)),
            PKIXParameters(setOf(TrustAnchor(root, null))).apply {
                isRevocationEnabled = false
                date = signedAt
            },
        )
    }

    companion object {
        private const val ALGORITHM = "ES256"

        /** App Store 의 구매와 알림에 서명하는 인증서에만 있는 표시 */
        private const val APP_STORE_OID = "1.2.840.113635.100.6.11.1"

        /** 그 인증서를 내준 Apple 의 중간 인증서에 있는 표시 */
        private const val DEVELOPER_RELATIONS_OID = "1.2.840.113635.100.6.2.1"

        /** https://www.apple.com/certificateauthority/ 의 Apple Root CA - G3 (2039년까지) */
        private fun appleRoot(): X509Certificate =
            AppStoreSignedData::class.java.getResourceAsStream("/certificates/apple-root-ca-g3.pem")!!.use {
                CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
            }
    }
}

internal fun Map<String, Any?>.millis(name: String): Long? = (this[name] as? Number)?.toLong()
