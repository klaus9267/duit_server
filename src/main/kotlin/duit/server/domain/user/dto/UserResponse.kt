package duit.server.domain.user.dto

import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User

data class UserResponse(
    val id: Long,
    val email: String?,
    val nickname: String,
    val providerId: String,
    val autoAddBookmarkToCalendar: Boolean,
    val alarmSettings: AlarmSettings,
) {
    companion object {
        fun from(user: User) =
            UserResponse(
                id = user.id!!,
                email = user.email,
                nickname = user.nickname,
                providerId = user.providerId!!,
                autoAddBookmarkToCalendar = user.autoAddBookmarkToCalendar,
                alarmSettings = user.alarmSettings ?: UNSET_ALARM_SETTINGS,
            )

        /** 알림 설정이 아예 없는 예전 사용자: 앱은 값이 없는 설정을 꺼짐으로 보여 준다 */
        private val UNSET_ALARM_SETTINGS = AlarmSettings(push = null, bookmark = null, calendar = null, marketing = null)
    }
}
