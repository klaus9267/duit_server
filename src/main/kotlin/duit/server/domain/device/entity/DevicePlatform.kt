package duit.server.domain.device.entity

/** 기기 종류. 기기 목록의 그림과, 폰과 태블릿이 서로를 구분하는 데 쓴다 */
enum class DevicePlatform {
    IPHONE,
    IPAD,
    ANDROID_PHONE,
    ANDROID_TABLET,
    WEB,
}
