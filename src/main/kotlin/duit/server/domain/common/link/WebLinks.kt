package duit.server.domain.common.link

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/** 앱 밖으로 나가는 주소. 폰에 듀잇이 있으면 앱이, 없으면 웹이 연다. QR 로도 그리므로 짧게 둔다 */
@Component
class WebLinks(
    @Value("\${web.base-url:https://www.dutyit.net}") baseUrl: String,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    fun friend(token: String): String = "$baseUrl/f/$token"

    fun friendRoom(token: String): String = "$baseUrl/r/$token"
}
