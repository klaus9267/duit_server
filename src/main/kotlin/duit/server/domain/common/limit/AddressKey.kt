package duit.server.domain.common.limit

import java.net.Inet6Address
import java.net.InetAddress

/**
 * 접속 주소별로 횟수를 셀 때 쓰는 값. IPv6 는 한 사람이 앞 64비트가 같은 주소를 얼마든지 바꿔 쓸 수 있으므로 그 앞부분으로 센다.
 *
 * @param clientIp [duit.server.application.security.ClientIpResolver] 가 구한 IP 주소
 */
internal fun addressKey(clientIp: String): String {
    if (':' !in clientIp) return clientIp
    val address = runCatching { InetAddress.getByName(clientIp) }.getOrNull() as? Inet6Address ?: return clientIp
    return address.address.take(8).joinToString("", postfix = "/64") { "%02x".format(it) }
}
