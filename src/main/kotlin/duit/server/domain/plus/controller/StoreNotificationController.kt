package duit.server.domain.plus.controller

import duit.server.domain.plus.entity.PlusStore
import duit.server.domain.plus.service.PlusSubscriptionService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/webhooks")
@Tag(name = "Store Notification", description = "구독이 바뀌었다고 스토어가 알리는 곳. 앱은 부르지 않는다")
class StoreNotificationController(
    private val plusSubscriptionService: PlusSubscriptionService,
) {

    @PostMapping("/app-store")
    @Operation(summary = "App Store 서버 알림", description = "App Store Connect 에 적는 주소. 버전 2 알림을 받는다")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun receiveFromAppStore(@RequestBody notification: String) = plusSubscriptionService.receiveNotification(PlusStore.APPLE, notification)

    @PostMapping("/google-play")
    @Operation(summary = "Google Play 실시간 개발자 알림", description = "Cloud Pub/Sub 의 push 구독에 적는 주소")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun receiveFromGooglePlay(@RequestBody notification: String) = plusSubscriptionService.receiveNotification(PlusStore.GOOGLE, notification)
}
