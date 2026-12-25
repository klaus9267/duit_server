package duit.server.domain.user.dto

import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import io.swagger.v3.oas.annotations.media.Schema

data class UserResponse(
    val id: Long,
    val nickname: String,
    val providerId: String,
    val autoAddBookmarkToCalendar: Boolean,
    val alarmSettings: AlarmSettings,
) {
    @get:Schema(description = "항상 빈 문자열. 이메일은 저장하지 않는다. 필드가 없으면 배포된 앱이 \"?\" 로 보여 줘 남겨 둔다", deprecated = true)
    val email: String = ""

    companion object {
        fun from(user: User) =
            UserResponse(
                id = user.id!!,
                nickname = user.nickname,
                providerId = user.providerId!!,
                autoAddBookmarkToCalendar = user.autoAddBookmarkToCalendar,
                alarmSettings = user.alarmSettings ?: UNSET_ALARM_SETTINGS,
            )

        /** 알림 설정이 아예 없는 예전 사용자: 앱은 값이 없는 설정을 꺼짐으로 보여 준다 */
        private val UNSET_ALARM_SETTINGS = AlarmSettings(push = null, bookmark = null, calendar = null, marketing = null)
    }
}
