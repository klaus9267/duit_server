package duit.server.domain.plus.config

import org.springframework.boot.context.properties.ConfigurationProperties

/** 듀잇 플러스 설정 (`plus.*`). 하루 질문 수는 비서의 한도와 함께 `assistant.limits` 에 있다 */
@ConfigurationProperties("plus")
data class PlusProperties(
    /** 내 소품 칸 수 */
    val freeItemSlots: Int = 10,
    val itemSlots: Int = 100,

    /** 두 스토어에 같은 이름으로 등록한 구독 상품 */
    val productId: String = "duit_plus_monthly",

    /** 두 스토어에서 같은 앱의 이름 (iOS bundle ID, 안드로이드 applicationId) */
    val appId: String = "com.dutyit.app",

    val apple: Apple = Apple(),
    val google: Google = Google(),
) {
    /** App Store Connect 의 앱 내 구입 키. 셋 가운데 하나라도 비어 있으면 App Store 에서 산 것을 받지 않는다 */
    data class Apple(
        val keyId: String = "",
        val issuerId: String = "",

        /** .p8 파일의 내용. 한 줄로 이어 적어도 된다 */
        val privateKey: String = "",
    )

    /** Play Console 에서 주문을 볼 수 있는 서비스 계정. 비어 있으면 Google Play 에서 산 것을 받지 않는다 */
    data class Google(
        val credentialsJson: String = "",
    )
}
