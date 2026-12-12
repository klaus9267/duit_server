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
 * 구독 알람 → 푸시 문구와 데이터.
 *
 * 앱은 data.type 으로 탭했을 때 열 화면을 고른다.
 *  - 알람 한 건: type = 알람 종류 소문자(예: job_subscription_keyword), eventId 또는 jobPostingId, alarmId → 해당 상세
 *  - 여러 건: type = [DIGEST_TYPE], count, tab(job | event | all) → 알림함의 해당 탭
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
            AlarmType.EVENT_START,
            AlarmType.RECRUITMENT_START,
            AlarmType.RECRUITMENT_END -> error("구독 알람이 아닙니다: ${alarm.type}")
        }
        val target = alarm.event?.let { "eventId" to it.id!!.toString() }
            ?: ("jobPostingId" to alarm.jobPosting!!.id!!.toString())
        val data = buildMap {
            put("type", alarm.type.name.lowercase())
            put(target.first, target.second)
            put("alarmId", alarm.id!!.toString())
            subscriptionId?.let { put("subscriptionId", it.toString()) }
        }
        return SubscriptionPush(alarm.user.id!!, title, body, data)
    }

    /**
     * 여러 알람을 푸시 한 건으로 묶는다. [alarms] 의 첫 알람을 대표로 보여 준다.
     * @param overnight 조용한 시간에 쌓인 알람을 아침에 보내는 경우
     */
    fun digest(userId: Long, alarms: List<Alarm>, overnight: Boolean): SubscriptionPush {
        require(alarms.size >= 2) { "묶음 푸시는 알람이 2건 이상일 때만 만든다" }
        val jobCount = alarms.count { it.jobPosting != null }
        val (noun, tab) = when (jobCount) {
            alarms.size -> "채용공고" to "job"
            0 -> "행사" to "event"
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

    private fun headline(alarm: Alarm): String = alarm.event?.title
        ?: listOfNotNull(alarm.jobPosting?.company?.corpNm?.takeIf(String::isNotBlank), jobTitle(alarm)).joinToString(" · ")
}
