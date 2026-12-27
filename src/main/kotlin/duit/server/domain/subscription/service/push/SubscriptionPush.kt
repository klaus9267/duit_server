package duit.server.domain.subscription.service.push

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.entity.CHANGE_ALARM_TYPES
import duit.server.domain.alarm.entity.SUBSCRIPTION_ALARM_TYPES
import java.time.Duration

/** 사용자 한 명에게 보낼 알람 푸시 */
data class SubscriptionPush(
    val userId: Long,
    val title: String,
    val body: String,
    val data: Map<String, String>,
    /** 서버에 없는 값(수험번호, 전화할 번호)을 폰이 더해서 띄운다. 이것을 모르는 배포된 앱에는 그냥 보낸다 */
    val completedByApp: Boolean = false,
    /** 이 시간 안에 알아야 뜻이 있다. 방해 금지 중에도 띄우고, 그동안 폰에 닿지 못했으면 버린다 */
    val timeSensitiveFor: Duration? = null,
)

/**
 * 알람 → 푸시 문구와 데이터. 행사 시작 하루 전 알람만 AlarmService 가 따로 만든다.
 *
 * 알람에 보여 줄 글([Alarm.title])이 있으면 그대로 쓰고, 없으면 종류와 대상으로 문구를 만든다. 새로 더하는 종류는 글이 늘 있다.
 * 아침 묶음은 여러 사용자의 알람을 한 번에 보내므로, 문구를 모르는 알람이 있어도 멈추지 않고 두루 맞는 말로 보낸다.
 *
 * 앱은 data.type 으로 탭했을 때 열 화면을 고른다.
 *  - 알람 한 건: type = 알람 종류 소문자(예: job_subscription_keyword), eventId·jobPostingId·volunteerProgramId 중 하나, alarmId → 해당 상세
 *    봉사 카드에 DU-IT 행사가 있으면 eventId 도 함께 보낸다 (봉사 화면이 없는 옛 앱은 행사 상세를 연다. 새 앱은 volunteerProgramId 를 먼저 본다)
 *    link 가 있으면 대상보다 먼저 본다 → 앱의 그 화면
 *  - 여러 건: type = [DIGEST_TYPE], count, tab(job | event | volunteer | all) → 알림함의 해당 탭
 */
object SubscriptionPushComposer {

    const val DIGEST_TYPE = "subscription_digest"

    fun single(alarm: Alarm, subscriptionId: Long? = null): SubscriptionPush {
        val (title, body) = textOf(alarm)
        return SubscriptionPush(alarm.user.id!!, title, body, targetData(alarm, subscriptionId))
    }

    /** 한 사람의 알람을 푸시 한 건으로. 여러 건이면 묶는다 ([digest]) */
    fun forUser(userId: Long, alarms: List<Alarm>, overnight: Boolean = false): SubscriptionPush =
        if (alarms.size == 1) single(alarms.single()) else digest(userId, alarms, overnight)

    private fun textOf(alarm: Alarm): Pair<String, String> {
        val label = alarm.subscriptionLabel?.takeIf(String::isNotBlank)
        return when (alarm.type) {
            AlarmType.EVENT_SUBSCRIPTION_KEYWORD -> "구독한 키워드의 새 행사 🔔" to
                "${keywordPhrase(label)} 새 행사: ${eventTitle(alarm)}"
            AlarmType.EVENT_SUBSCRIPTION_HOST -> "구독한 주최의 새 행사 🔔" to
                "${label ?: "구독 주최"}에서 새 행사를 등록했어요: ${eventTitle(alarm)}"
            AlarmType.EVENT_SUBSCRIPTION_TYPE -> "구독한 유형의 새 행사 🔔" to
                "새 ${label ?: "구독 유형"} 행사가 등록됐어요: ${eventTitle(alarm)}"
            AlarmType.JOB_SUBSCRIPTION_KEYWORD -> "구독한 키워드의 새 채용공고 🔔" to
                "${keywordPhrase(label)} 새 채용공고: ${jobTitle(alarm)}"
            AlarmType.JOB_SUBSCRIPTION_COMPANY -> "구독한 곳의 새 채용공고 🔔" to
                "${label ?: alarm.jobPosting?.company?.corpNm ?: "구독한 곳"}에서 새 채용공고를 올렸어요: ${jobTitle(alarm)}"
            AlarmType.VOLUNTEER_SUBSCRIPTION_ORGANIZATION -> "구독한 기관의 봉사 모집 🔔" to
                "${label ?: volunteer(alarm).organization.name}에서 봉사자를 모집해요: ${volunteer(alarm).title}"
            AlarmType.VOLUNTEER_SUBSCRIPTION_KEYWORD -> "구독한 키워드의 봉사 모집 🔔" to
                "${keywordPhrase(label)} 봉사: ${volunteer(alarm).title}"
            AlarmType.VOLUNTEER_SUBSCRIPTION_REGION -> "${label ?: "구독 지역"} 봉사 모집 🔔" to
                "${volunteer(alarm).organization.name} · ${volunteer(alarm).title}"
            // 알림함에는 공고가 함께 보이지만 푸시에는 글뿐이라, 어느 공고인지 앞에 적는다
            AlarmType.JOB_CHANGED,
            AlarmType.EVENT_CHANGED -> (alarm.title ?: "북마크한 공고가 바뀌었어요") to
                listOfNotNull(targetName(alarm), alarm.body).distinct().joinToString(" · ")
            else -> alarm.title?.let { it to alarm.body.orEmpty() } ?: unwrittenText(alarm)
        }
    }

    /** 보여 줄 글을 남기지 않은 알람 */
    private fun unwrittenText(alarm: Alarm): Pair<String, String> =
        if (alarm.type == AlarmType.VOLUNTEER_RECRUITMENT_START) {
            "북마크한 봉사 모집이 다시 열렸어요 🔔" to "${volunteer(alarm).organization.name} · ${volunteer(alarm).title}"
        } else {
            "북마크한 소식이 있어요" to headline(alarm)
        }

    /** 알람 한 건의 푸시 데이터 (앱이 탭했을 때 열 대상) */
    fun targetData(alarm: Alarm, subscriptionId: Long? = null): Map<String, String> = targetData(
        type = alarm.type,
        alarmId = alarm.id!!,
        eventId = alarm.event?.id ?: alarm.volunteerProgram?.event?.id,
        jobPostingId = alarm.jobPosting?.id,
        volunteerProgramId = alarm.volunteerProgram?.id,
        link = alarm.link,
        subscriptionId = subscriptionId,
    )

    fun targetData(
        type: AlarmType,
        alarmId: Long,
        eventId: Long? = null,
        jobPostingId: Long? = null,
        volunteerProgramId: Long? = null,
        link: String? = null,
        subscriptionId: Long? = null,
    ): Map<String, String> = buildMap {
        put("type", type.name.lowercase())
        eventId?.let { put("eventId", it.toString()) }
        jobPostingId?.let { put("jobPostingId", it.toString()) }
        volunteerProgramId?.let { put("volunteerProgramId", it.toString()) }
        link?.let { put("link", it) }
        put("alarmId", alarmId.toString())
        subscriptionId?.let { put("subscriptionId", it.toString()) }
    }

    /**
     * 여러 알람을 푸시 한 건으로 묶는다. [alarms] 의 첫 알람을 대표로 보여 준다.
     * "새 맞춤 …" 은 구독 알람끼리 묶였을 때만 쓴다. 마감·변경·글 알람이 섞이면 새로 올라온 공고가 아니다.
     * @param overnight 조용한 시간에 쌓인 알람을 아침에 보내는 경우
     */
    fun digest(userId: Long, alarms: List<Alarm>, overnight: Boolean): SubscriptionPush {
        require(alarms.size >= 2) { "묶음 푸시는 알람이 2건 이상일 때만 만든다" }
        val target = alarms.mapTo(mutableSetOf(), ::targetTypeOf).singleOrNull()
        val noun = when (target) {
            AlarmTargetType.JOB_POSTING -> "채용공고"
            AlarmTargetType.EVENT -> "행사"
            AlarmTargetType.VOLUNTEER_PROGRAM -> "봉사"
            null -> null
        }
        val prefix = if (overnight) "밤사이 " else ""
        val title = when {
            alarms.all { it.type in SUBSCRIPTION_ALARM_TYPES } -> "${prefix}새 맞춤 ${noun ?: "알림"} ${alarms.size}건 🔔"
            alarms.all { it.type in CHANGE_ALARM_TYPES } -> "${prefix}북마크한 공고 ${alarms.size}건이 바뀌었어요"
            else -> listOfNotNull(if (overnight) "밤사이" else "새", noun, "알림 ${alarms.size}건").joinToString(" ")
        }
        return SubscriptionPush(userId, title, "${headline(alarms.first())} 외 ${alarms.size - 1}건", digestData(alarms.size, target))
    }

    /** 묶음 푸시의 데이터. [target] 은 모두 같은 종류를 가리킬 때만 준다 */
    fun digestData(count: Int, target: AlarmTargetType?): Map<String, String> = mapOf(
        "type" to DIGEST_TYPE,
        "count" to count.toString(),
        "tab" to when (target) {
            AlarmTargetType.JOB_POSTING -> "job"
            AlarmTargetType.EVENT -> "event"
            AlarmTargetType.VOLUNTEER_PROGRAM -> "volunteer"
            null -> "all"
        },
    )

    private fun targetTypeOf(alarm: Alarm): AlarmTargetType? = when {
        alarm.jobPosting != null -> AlarmTargetType.JOB_POSTING
        alarm.event != null -> AlarmTargetType.EVENT
        alarm.volunteerProgram != null -> AlarmTargetType.VOLUNTEER_PROGRAM
        else -> null
    }

    private fun keywordPhrase(label: String?) = label?.let { "'$it' 키워드와 일치하는" } ?: "구독한 키워드와 일치하는"

    private fun eventTitle(alarm: Alarm) = alarm.event!!.title

    private fun jobTitle(alarm: Alarm) = alarm.jobPosting!!.wantedTitle ?: "채용공고"

    private fun volunteer(alarm: Alarm) = alarm.volunteerProgram!!

    private fun companyName(alarm: Alarm): String? = alarm.jobPosting?.company?.corpNm?.takeIf(String::isNotBlank)

    /** 바뀐 공고를 알아볼 이름: 채용은 기관명(없으면 공고 제목), 행사는 제목 */
    private fun targetName(alarm: Alarm): String? = alarm.event?.title ?: alarm.jobPosting?.let { companyName(alarm) ?: jobTitle(alarm) }

    private fun headline(alarm: Alarm): String = alarm.event?.title
        ?: alarm.volunteerProgram?.title
        ?: alarm.jobPosting?.let { listOfNotNull(companyName(alarm), jobTitle(alarm)).joinToString(" · ") }
        ?: alarm.title.orEmpty()
}
