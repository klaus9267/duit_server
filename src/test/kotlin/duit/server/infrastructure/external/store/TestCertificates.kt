package duit.server.infrastructure.external.store

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** 시험에 쓸 X.509 인증서. JDK 에는 인증서를 만드는 공개 API 가 없어 필요한 칸만 DER 로 직접 적는다 */
object TestCertificates {

    fun keyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    /** r 과 s 가 모두 0 인 ECDSA 서명. 어떤 열쇠로도 나올 수 없다 */
    val BLANK_SIGNATURE: ByteArray = sequence(der(0x02, byteArrayOf(0)), der(0x02, byteArrayOf(0)))

    /**
     * @param marker 이 인증서에만 있는 표시의 OID
     * @param forgedSignature [issuerKey] 로 서명하는 대신 적을 값
     */
    fun issue(
        subject: String,
        publicKey: PublicKey,
        issuer: String,
        issuerKey: PrivateKey,
        isCa: Boolean,
        marker: String,
        until: Instant,
        forgedSignature: ByteArray? = null,
    ): X509Certificate {
        val algorithm = sequence(oid("1.2.840.10045.4.3.2")) // ecdsa-with-SHA256
        val extensions = listOfNotNull(
            sequence(oid("2.5.29.19"), der(0x01, byteArrayOf(-1)), der(0x04, sequence(der(0x01, byteArrayOf(-1))))).takeIf { isCa }, // basicConstraints
            sequence(oid(marker), der(0x04, der(0x05))),
        )
        val body = sequence(
            der(0xA0, der(0x02, byteArrayOf(2))), // v3
            der(0x02, byteArrayOf(1)),
            algorithm,
            name(issuer),
            sequence(utcTime(Instant.parse("2020-01-01T00:00:00Z")), utcTime(until)),
            name(subject),
            publicKey.encoded,
            der(0xA3, sequence(*extensions.toTypedArray())),
        )
        val signature = forgedSignature ?: Signature.getInstance("SHA256withECDSA").run {
            initSign(issuerKey)
            update(body)
            sign()
        }
        val certificate = sequence(body, algorithm, der(0x03, byteArrayOf(0) + signature))
        return CertificateFactory.getInstance("X.509").generateCertificate(certificate.inputStream()) as X509Certificate
    }

    private fun sequence(vararg parts: ByteArray) = der(0x30, *parts)

    private fun name(commonName: String) =
        sequence(der(0x31, sequence(oid("2.5.4.3"), der(0x0C, commonName.toByteArray()))))

    private fun utcTime(time: Instant) =
        der(0x17, DateTimeFormatter.ofPattern("yyMMddHHmmss'Z'").withZone(ZoneOffset.UTC).format(time).toByteArray())

    private fun oid(text: String): ByteArray {
        val numbers = text.split('.').map(String::toLong)
        return der(0x06, *(listOf(numbers[0] * 40 + numbers[1]) + numbers.drop(2)).map(::base128).toTypedArray())
    }

    private fun base128(number: Long): ByteArray =
        generateSequence(number) { it shr 7 }.takeWhile { it > 0 }.toList().ifEmpty { listOf(0L) }
            .mapIndexed { index, bits -> ((bits and 0x7F) or (if (index == 0) 0 else 0x80)).toByte() }
            .reversed().toByteArray()

    private fun der(tag: Int, vararg parts: ByteArray): ByteArray {
        val content = parts.fold(byteArrayOf(), ByteArray::plus)
        val length = when {
            content.size < 0x80 -> byteArrayOf(content.size.toByte())
            content.size < 0x100 -> byteArrayOf(0x81.toByte(), content.size.toByte())
            else -> byteArrayOf(0x82.toByte(), (content.size shr 8).toByte(), content.size.toByte())
        }
        return byteArrayOf(tag.toByte()) + length + content
    }
}
