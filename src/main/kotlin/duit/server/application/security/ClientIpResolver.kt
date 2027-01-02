package duit.server.application.security

import jakarta.servlet.http.HttpServletRequest
import org.springframework.stereotype.Component
import java.net.Inet6Address
import java.net.InetAddress

/**
 * 요청을 보낸 클라이언트 주소.
 *
 * 앞단 프록시(nginx)가 내부 주소에서 접속했을 때만 X-Forwarded-For 를 보고, 그중 오른쪽부터 처음 나오는 외부 주소를 쓴다.
 * 왼쪽 값은 클라이언트가 직접 써 넣을 수 있어 쓰지 않는다. 외부에서 바로 들어온 요청은 접속 주소 그대로다.
 */
@Component
class ClientIpResolver {

    fun resolve(request: HttpServletRequest): String {
        val peer = request.remoteAddr
        if (!isInternal(peer)) return peer

        return request.getHeader(FORWARDED_FOR)
            ?.split(',')
            ?.map { it.trim() }
            ?.lastOrNull { it.isNotEmpty() && !isInternal(it) }
            ?.takeIf { parseLiteral(it) != null }
            ?: peer
    }

    /** 내부망에서 프록시 없이 바로 온 요청인지. 인터넷에서 온 요청에는 앞단 프록시가 헤더를 붙인다 */
    fun isFromInside(request: HttpServletRequest): Boolean =
        isInternal(request.remoteAddr) && PROXY_HEADERS.none { request.getHeader(it) != null }

    // 프록시 체인에서 건너뛸 주소: 루프백·사설망·링크로컬·IPv6 ULA. IP 리터럴이 아니면 외부로 보고 위에서 버린다
    private fun isInternal(value: String): Boolean {
        val address = parseLiteral(value) ?: return false
        return address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress ||
            address.isAnyLocalAddress || (address is Inet6Address && (address.address[0].toInt() and 0xFE) == 0xFC)
    }

    // 헤더 값은 클라이언트 입력이라 IP 리터럴 모양일 때만 파싱한다 (호스트 이름이면 InetAddress 가 DNS 를 조회한다)
    private fun parseLiteral(value: String): InetAddress? =
        value.takeIf { it.length <= MAX_LENGTH && (isIpv4(it) || IPV6.matches(it)) }
            ?.let { runCatching { InetAddress.getByName(it) }.getOrNull() }

    private fun isIpv4(value: String): Boolean =
        IPV4.matches(value) && value.split('.').all { it.toInt() <= 255 }

    companion object {
        private const val FORWARDED_FOR = "X-Forwarded-For"
        private val PROXY_HEADERS = listOf(FORWARDED_FOR, "X-Real-IP", "X-Forwarded-Proto", "X-Forwarded-Host", "Forwarded")
        private const val MAX_LENGTH = 45
        private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
        private val IPV6 = Regex("""[0-9A-Fa-f:.]*:[0-9A-Fa-f:.]*""")
    }
}
