package duit.server.application.security

/** 토큰이 어느 기기([deviceId])의 몇 번째 로그인([sessionNo])인지. 기기 정보를 보내지 않는 앱의 토큰에는 없다 */
data class DeviceSession(
    val deviceId: Long,
    val sessionNo: Int,
)
