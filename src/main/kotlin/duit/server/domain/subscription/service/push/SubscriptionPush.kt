package duit.server.domain.subscription.service.push

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType

/** 사용자 한 명에게 보낼 구독 푸시 */
data class SubscriptionPush(
    val userId: Long,
    val title: String,
    val body: String,
    val data: Map<String, String>,
)

/**
 * 구독 알람·봉사 알람 → 푸시 문구와 데이터. 행사 북마크 알람은 AlarmService 가 따로 만든다.
 *
 * 앱은 data.type 으로 탭했을 때 열 화면을 고른다.
 *  - 알람 한 건: type = 알람 종류 소문자(예: job_subscription_keyword), eventId·jobPostingId·volunteerProgramId 중 하나, alarmId → 해당 상세
 *    봉사 카드에 DU-IT 행사가 있으면 eventId 도 함께 보낸다 (봉사 화면이 없는 옛 앱은 행사 상세를 연다. 새 앱은 volunteerProgramId 를 먼저 본다)
 *  - 여러 건: type = [DIGEST_TYPE], count, tab(job | event | volunteer | all) → 알림함의 해당 탭
 */
object SubscriptionPushComposer {

    const val DIGEST_TYPE = "subscription_digest"

    fun single(alarm: Alarm, subscriptionId: Long? = null): SubscriptionPush {
        val label = alarm.subscriptionLabel?.takeIf(String::isNotBlank)
        val (title, body) = when (alarm.type) {
            AlarmType.EVENT_SUBSCRIPTION_KEYWORD -> "구독한 키워드의 새 행사 🔔" to
                "${keywordPhrase(label)} 새 행사: ${eventTitle(alarm)}"
            AlarmType.EVENT_SUBSCRIPTION_HOST -> "구독한 주최의 새 행사 🔔" to
                "${label ?: "구독 주최"}에서 새 행사를 등록했어요: ${eventTitle(alarm)}"
            AlarmType.EVENT_SUBSCRIPTION_TYPE -> "구독한 유형의 새 행사 🔔" to
                "새 ${alarm.event!!.eventType.displayName} 행사가 등록됐어요: ${eventTitle(alarm)}"
            AlarmType.JOB_SUBSCRIPTION_KEYWORD -> "구독한 키워드의 새 채용공고 🔔" to
                "${keywordPhrase(label)} 새 채용공고: ${jobTitle(alarm)}"
            AlarmType.JOB_SUBSCRIPTION_COMPANY -> "구독한 회사의 새 채용공고 🔔" to
                "${label ?: alarm.jobPosting?.company?.corpNm ?: "구독 회사"}에서 새 채용공고를 올렸어요: ${jobTitle(alarm)}"
            AlarmType.VOLUNTEER_SUBSCRIPTION_ORGANIZATION -> "구독한 기관의 봉사 모집 🔔" to
                "${label ?: volunteer(alarm).organization.name}에서 봉사자를 모집해요: ${volunteer(alarm).title}"
            AlarmType.VOLUNTEER_SUBSCRIPTION_KEYWORD -> "구독한 키워드의 봉사 모집 🔔" to
                "${keywordPhrase(label)} 봉사: ${volunteer(alarm).title}"
            AlarmType.VOLUNTEER_SUBSCRIPTION_REGION -> "${label ?: "구독 지역"} 봉사 모집 🔔" to
                "${volunteer(alarm).organization.name} · ${volunteer(alarm).title}"
            AlarmType.VOLUNTEER_RECRUITMENT_END -> "북마크한 봉사, 내일 모집 마감 ⏰" to
                "${volunteer(alarm).organization.name} · ${volunteer(alarm).title}"
            AlarmType.VOLUNTEER_RECRUITMENT_START -> "북마크한 봉사 모집이 다시 열렸어요 🔔" to
                "${volunteer(alarm).organization.name} · ${volunteer(alarm).title}"
            AlarmType.EVENT_START,
            AlarmType.RECRUITMENT_START,
            AlarmType.RECRUITMENT_END -> error("구독·봉사 알람이 아닙니다: ${alarm.type}")
        }
        return SubscriptionPush(alarm.user.id!!, title, body, targetData(alarm, subscriptionId))
    }

    /** 알람 한 건의 푸시 데이터 (앱이 탭했을 때 열 대상) */
    fun targetData(alarm: Alarm, subscriptionId: Long? = null): Map<String, String> = buildMap {
        put("type", alarm.type.name.lowercase())
        alarm.event?.let { put("eventId", it.id!!.toString()) }
        alarm.jobPosting?.let { put("jobPostingId", it.id!!.toString()) }
        alarm.volunteerProgram?.let { program ->
            put("volunteerProgramId", program.id!!.toString())
            program.event?.let { put("eventId", it.id!!.toString()) }
        }
        put("alarmId", alarm.id!!.toString())
        subscriptionId?.let { put("subscriptionId", it.toString()) }
    }

    /**
     * 여러 알람을 푸시 한 건으로 묶는다. [alarms] 의 첫 알람을 대표로 보여 준다.
     * @param overnight 조용한 시간에 쌓인 알람을 아침에 보내는 경우
     */
    fun digest(userId: Long, alarms: List<Alarm>, overnight: Boolean): SubscriptionPush {
        require(alarms.size >= 2) { "묶음 푸시는 알람이 2건 이상일 때만 만든다" }
        val (noun, tab) = when {
            alarms.all { it.jobPosting != null } -> "채용공고" to "job"
            alarms.all { it.event != null } -> "행사" to "event"
            alarms.all { it.volunteerProgram != null } -> "봉사" to "volunteer"
            else -> "알림" to "all"
        }
        val title = "${if (overnight) "밤사이 " else ""}새 맞춤 $noun ${alarms.size}건 🔔"
        val body = "${headline(alarms.first())} 외 ${alarms.size - 1}건"
        val data = mapOf("type" to DIGEST_TYPE, "count" to alarms.size.toString(), "tab" to tab)
        return SubscriptionPush(userId, title, body, data)
    }

    private fun keywordPhrase(label: String?) = label?.let { "'$it' 키워드와 일치하는" } ?: "구독한 키워드와 일치하는"

    private fun eventTitle(alarm: Alarm) = alarm.event!!.title

    private fun jobTitle(alarm: Alarm) = alarm.jobPosting!!.wantedTitle ?: "채용공고"

    private fun volunteer(alarm: Alarm) = alarm.volunteerProgram!!

    private fun headline(alarm: Alarm): String = alarm.event?.title
        ?: alarm.volunteerProgram?.title
        ?: listOfNotNull(alarm.jobPosting?.company?.corpNm?.takeIf(String::isNotBlank), jobTitle(alarm)).joinToString(" · ")
}
