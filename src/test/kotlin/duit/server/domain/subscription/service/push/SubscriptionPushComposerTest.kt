package duit.server.domain.subscription.service.push

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.event.entity.Event
import duit.server.domain.host.entity.Host
import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerOrganization
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.LocalDateTime

@DisplayName("SubscriptionPushComposer - 알람을 푸시 문구로")
class SubscriptionPushComposerTest {

    private val user = User(id = 1L, nickname = "간호사", providerType = null, providerId = null)
    private val event = Event(
        id = 10L, title = "중환자간호 실무 세미나", startAt = LocalDateTime.of(2027, 1, 20, 9, 0), endAt = null,
        recruitmentStartAt = null, recruitmentEndAt = null, uri = "https://example.com", thumbnail = null, eventType = "SEMINAR",
        hosts = listOf(Host(id = 1L, name = "가람간호학회")),
    )
    private val jobPosting = jobPosting(companyName = "가람대학교병원")
    private val program = VolunteerProgram(
        id = 30L,
        organization = VolunteerOrganization(id = 1L, organizationKey = "가람복지관", name = "가람복지관"),
        title = "병동 식사 보조 봉사",
        category = VolunteerCategory.OTHER,
        status = VolunteerStatus.OPEN,
        firstPostedAt = LocalDateTime.of(2026, 12, 1, 9, 0),
        lastPostedAt = LocalDateTime.of(2026, 12, 1, 9, 0),
    )

    private fun jobPosting(companyName: String?) = JobPosting(id = 20L, wantedAuthNo = "K1").apply {
        updateWork24Detail(JobPostingWork24Detail(wantedTitle = "2027년 상반기 신규간호사 채용"), companyName?.let { Company(corpNm = it) })
    }

    private var nextId = 100L

    /** [type] 의 알람. 가리키는 대상은 종류 이름으로 고른다 */
    private fun alarm(type: AlarmType, title: String? = null, body: String? = null, jobPosting: JobPosting = this.jobPosting) = Alarm(
        id = nextId++,
        user = user,
        event = event.takeUnless { type.name.startsWith("JOB_") || type.name.startsWith("VOLUNTEER_") },
        jobPosting = jobPosting.takeIf { type.name.startsWith("JOB_") },
        volunteerProgram = program.takeIf { type.name.startsWith("VOLUNTEER_") },
        type = type,
        title = title,
        body = body,
    )

    /** 가리키는 대상이 없는 글 알람. 글 알람만의 종류가 아직 없어 있는 종류를 빌려 쓴다 */
    private fun message(title: String, body: String = "눌러서 확인해 보세요", link: String = "/notices/7") =
        Alarm(id = nextId++, user = user, type = AlarmType.JOB_RECRUITMENT_END, title = title, body = body, link = link)

    @ParameterizedTest(name = "{0}")
    @EnumSource(AlarmType::class)
    fun `모든 종류의 알람을 푸시 한 건으로 만들 수 있다`(type: AlarmType) {
        val alarm = alarm(type)

        val push = SubscriptionPushComposer.single(alarm)

        assertThat(push.title).isNotBlank()
        assertThat(push.body).isNotBlank()
        val target = when {
            alarm.jobPosting != null -> "jobPostingId" to "20"
            alarm.volunteerProgram != null -> "volunteerProgramId" to "30"
            else -> "eventId" to "10"
        }
        assertThat(push.data).isEqualTo(mapOf("type" to type.name.lowercase(), "alarmId" to alarm.id.toString(), target))
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(AlarmType::class)
    fun `모든 종류의 알람을 다른 알람과 묶을 수 있다`(type: AlarmType) {
        val push = SubscriptionPushComposer.digest(1L, listOf(alarm(type), message("새 공지가 올라왔어요")), overnight = true)

        assertThat(push.title).isEqualTo("밤사이 알림 2건")
        assertThat(push.body).endsWith("외 1건").doesNotStartWith("외")
        assertThat(push.data).isEqualTo(mapOf("type" to "subscription_digest", "count" to "2", "tab" to "all"))
    }

    @Test
    fun `보여 줄 글이 있으면 그대로 쓴다`() {
        val push = SubscriptionPushComposer.single(
            alarm(AlarmType.JOB_RECRUITMENT_END, title = "가람대학교병원 채용 마감 3일 전", body = "신규간호사 채용 · 12월 30일까지")
        )

        assertThat(push.title).isEqualTo("가람대학교병원 채용 마감 3일 전")
        assertThat(push.body).isEqualTo("신규간호사 채용 · 12월 30일까지")
    }

    @Test
    fun `글 알람은 눌렀을 때 열 곳을 싣고, 묶이면 제목으로 대표한다`() {
        val alarm = message("새 공지가 올라왔어요", "12월 30일 새벽에 점검해요")

        val push = SubscriptionPushComposer.single(alarm)

        assertThat(push.title).isEqualTo("새 공지가 올라왔어요")
        assertThat(push.body).isEqualTo("12월 30일 새벽에 점검해요")
        assertThat(push.data).isEqualTo(mapOf("type" to "job_recruitment_end", "link" to "/notices/7", "alarmId" to alarm.id.toString()))
        assertThat(SubscriptionPushComposer.digest(1L, listOf(alarm, message("다른 공지")), overnight = false))
            .extracting({ it.title }, { it.body })
            .containsExactly("새 알림 2건", "새 공지가 올라왔어요 외 1건")
    }

    @Test
    fun `바뀐 공고는 어느 공고인지 앞에 적는다`() {
        fun bodyOf(alarm: Alarm) = SubscriptionPushComposer.single(alarm).body

        val moved = "12월 30일 → 1월 6일"
        assertThat(bodyOf(alarm(AlarmType.JOB_CHANGED, "채용 마감일이 바뀌었어요", moved))).isEqualTo("가람대학교병원 · $moved")
        assertThat(bodyOf(alarm(AlarmType.EVENT_CHANGED, "모집 마감일이 바뀌었어요", moved))).isEqualTo("중환자간호 실무 세미나 · $moved")
        // 기관 이름이 없는 공고는 제목으로 적고, 내용이 제목이면 한 번만 적는다
        val nameless = jobPosting(companyName = null)
        assertThat(bodyOf(alarm(AlarmType.JOB_CHANGED, "채용 마감일이 바뀌었어요", moved, nameless))).isEqualTo("2027년 상반기 신규간호사 채용 · $moved")
        assertThat(bodyOf(alarm(AlarmType.JOB_CHANGED, "지원 자격이 바뀌었어요", "2027년 상반기 신규간호사 채용", nameless)))
            .isEqualTo("2027년 상반기 신규간호사 채용")
    }

    @Test
    fun `묶음 제목은 무엇이 섞였는지에 맞춘다`() {
        fun titleOf(vararg types: AlarmType, overnight: Boolean = true) =
            SubscriptionPushComposer.digest(1L, types.map { alarm(it, title = "제목") }, overnight).title

        assertThat(titleOf(AlarmType.JOB_SUBSCRIPTION_KEYWORD, AlarmType.JOB_SUBSCRIPTION_COMPANY)).isEqualTo("밤사이 새 맞춤 채용공고 2건 🔔")
        assertThat(titleOf(AlarmType.JOB_SUBSCRIPTION_KEYWORD, AlarmType.EVENT_SUBSCRIPTION_HOST, overnight = false)).isEqualTo("새 맞춤 알림 2건 🔔")
        assertThat(titleOf(AlarmType.JOB_CHANGED, AlarmType.EVENT_CHANGED)).isEqualTo("밤사이 북마크한 공고 2건이 바뀌었어요")
        assertThat(titleOf(AlarmType.JOB_CHANGED, AlarmType.JOB_CHANGED, overnight = false)).isEqualTo("북마크한 공고 2건이 바뀌었어요")
        assertThat(titleOf(AlarmType.JOB_CHANGED, AlarmType.JOB_SUBSCRIPTION_KEYWORD)).isEqualTo("밤사이 채용공고 알림 2건")
        assertThat(titleOf(AlarmType.VOLUNTEER_RECRUITMENT_START, AlarmType.VOLUNTEER_SUBSCRIPTION_REGION, overnight = false)).isEqualTo("새 봉사 알림 2건")
        assertThat(titleOf(AlarmType.JOB_CHANGED, AlarmType.EVENT_SUBSCRIPTION_KEYWORD, AlarmType.VOLUNTEER_RECRUITMENT_START)).isEqualTo("밤사이 알림 3건")
    }

    @Test
    fun `묶음은 모두 같은 대상이면 알림함의 그 탭을 연다`() {
        fun tabOf(vararg types: AlarmType) = SubscriptionPushComposer.digest(1L, types.map(::alarm), overnight = true).data["tab"]

        assertThat(tabOf(AlarmType.JOB_CHANGED, AlarmType.JOB_SUBSCRIPTION_KEYWORD)).isEqualTo("job")
        assertThat(tabOf(AlarmType.EVENT_CHANGED, AlarmType.EVENT_SUBSCRIPTION_KEYWORD)).isEqualTo("event")
        assertThat(tabOf(AlarmType.VOLUNTEER_RECRUITMENT_START, AlarmType.VOLUNTEER_SUBSCRIPTION_KEYWORD)).isEqualTo("volunteer")
        assertThat(tabOf(AlarmType.JOB_CHANGED, AlarmType.EVENT_CHANGED)).isEqualTo("all")
    }
}
