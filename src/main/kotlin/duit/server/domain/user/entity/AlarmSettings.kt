package duit.server.domain.user.entity

import jakarta.persistence.Embeddable

@Embeddable
data class AlarmSettings(
    val push: Boolean? = true,
    val bookmark: Boolean? = true,
    val calendar: Boolean? = true,
    val marketing: Boolean? = true
) {
    /**
     * 푸시 알림 전체 스위치. 켠 사용자(true)에게만 보낸다.
     * 값이 없는 예전 사용자(null)는 꺼짐으로 본다: 북마크 알림 쿼리(`push = true`)와 앱 설정 화면이 그렇게 보여 주기 때문이다
     */
    fun allowsPush(): Boolean = push == true
}
