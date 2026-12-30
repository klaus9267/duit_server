package duit.server.application.security

import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/**
 * 로그아웃한 기기의 토큰을 가려낸다. 요청마다 DB 를 보지 않도록 기기마다 지금 받는 로그인 번호를 메모리에 둔다.
 * 여기에 없는 기기는 로그아웃한 적이 없는 것으로 본다. DB 에서 읽어 채우는 일은 SignedOutDeviceLoader 가 한다
 */
@Component
class SignedOutDevices {
    private class Entry(val sessionNo: Int, val signedOutAt: LocalDateTime)

    private val entries = ConcurrentHashMap<Long, Entry>()

    /** 이 토큰을 받은 뒤에 그 기기가 로그아웃했는지 */
    fun isSignedOut(session: DeviceSession): Boolean =
        entries[session.deviceId]?.let { session.sessionNo < it.sessionNo } ?: false

    /** @param sessionNo 로그아웃한 뒤의 로그인 번호. 이보다 작은 번호의 토큰은 받지 않는다 */
    fun add(deviceId: Long, sessionNo: Int, signedOutAt: LocalDateTime) {
        entries.merge(deviceId, Entry(sessionNo, signedOutAt)) { old, new -> if (new.sessionNo > old.sessionNo) new else old }
    }

    /** [time] 전에 로그아웃한 기기를 잊는다. 그때까지 나간 토큰이 모두 만료된 뒤에 부른다 */
    fun forgetSignedOutBefore(time: LocalDateTime) {
        entries.values.removeIf { it.signedOutAt < time }
    }
}
