package duit.server.domain.common.link

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/** 앱 밖으로 나가는 주소. 따로 적지 않았으면 폰에 듀잇이 있을 때는 앱이, 없을 때는 웹이 연다. QR 로도 그리므로 짧게 둔다 */
@Component
class WebLinks(
    @Value("\${web.base-url:https://www.dutyit.net}") baseUrl: String,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    fun friend(token: String): String = "$baseUrl/f/$token"

    fun friendRoom(token: String): String = "$baseUrl/r/$token"

    fun ward(token: String): String = "$baseUrl/w/$token"

    /** 쉬는 날만 보는 링크. 폰에 듀잇이 있어도 웹에서 연다 */
    fun daysOff(token: String): String = "$baseUrl/o/$token"

    /** 앱 없이 근무표를 보는 링크. 폰에 듀잇이 있어도 웹에서 연다 */
    fun duty(token: String): String = "$baseUrl/d/$token"
}
