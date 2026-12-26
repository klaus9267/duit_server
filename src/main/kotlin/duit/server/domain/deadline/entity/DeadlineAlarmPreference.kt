package duit.server.domain.deadline.entity

/** 마감 알림을 언제 받을지. 설정을 저장한 적 없는 사용자는 [DEFAULT] 다 */
data class DeadlineAlarmPreference(
    /** 마감 며칠 전에 받을지 ([DAYS_BEFORE] 중에서). 비어 있으면 마감 알림을 받지 않는다 */
    val daysBefore: Set<Int>,
    /** 마감 알림을 받는 시각 ([HOURS] 중에서) */
    val hour: Int,
    /** 접수를 시작하는 날 아침에도 받을지 */
    val applicationStart: Boolean,
    /** 마감일이나 지원 자격이 바뀌면 받을지 */
    val postingChanged: Boolean,
) {
    companion object {
        /** 고를 수 있는 날. 0 은 마감 당일 */
        val DAYS_BEFORE = listOf(7, 3, 1, 0)

        /** 고를 수 있는 시각이자 하루에 알림을 보내는 회차 */
        val HOURS = listOf(9, 12, 20)

        val DEFAULT = DeadlineAlarmPreference(daysBefore = setOf(3, 1), hour = 9, applicationStart = true, postingChanged = true)

        fun daysBefore(week: Boolean, threeDays: Boolean, oneDay: Boolean, sameDay: Boolean): Set<Int> =
            setOfNotNull(7.takeIf { week }, 3.takeIf { threeDays }, 1.takeIf { oneDay }, 0.takeIf { sameDay })
    }
}
