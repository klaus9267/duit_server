package duit.server.domain.deadline.support

import duit.server.domain.deadline.entity.DeadlineAlarmPreference
import duit.server.domain.deadline.entity.DeadlineAlarmSettings
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.host.entity.Host
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.jobapplication.entity.JobApplication
import duit.server.domain.jobapplication.entity.JobApplicationDetail
import duit.server.domain.jobapplication.entity.JobApplicationId
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerOrganization
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.support.fixture.TestFixtures
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object DeadlineFixtures {

    fun clockAt(now: LocalDateTime): Clock = ZoneId.systemDefault().let { Clock.fixed(now.atZone(it).toInstant(), it) }

    fun settings(
        user: User,
        daysBefore: Set<Int> = DeadlineAlarmPreference.DEFAULT.daysBefore,
        hour: Int = DeadlineAlarmPreference.DEFAULT.hour,
        applicationStart: Boolean = true,
        postingChanged: Boolean = true,
    ) = DeadlineAlarmSettings(
        user = user,
        weekBefore = 7 in daysBefore,
        threeDaysBefore = 3 in daysBefore,
        dayBefore = 1 in daysBefore,
        sameDay = 0 in daysBefore,
        alarmHour = hour,
        applicationStart = applicationStart,
        postingChanged = postingChanged,
    )

    /** 승인되어 모집 중인 행사 */
    fun openEvent(
        host: Host,
        title: String = "중환자간호 실무 세미나",
        recruitmentStartAt: LocalDateTime? = null,
        recruitmentEndAt: LocalDateTime? = null,
        startAt: LocalDateTime? = LocalDateTime.now().plusDays(40),
        status: EventStatus = EventStatus.RECRUITING,
        statusGroup: EventStatusGroup = EventStatusGroup.ACTIVE,
    ): Event = TestFixtures.event(
        title = title,
        startAt = startAt,
        endAt = startAt?.plusDays(1),
        recruitmentStartAt = recruitmentStartAt,
        recruitmentEndAt = recruitmentEndAt,
        status = status,
        statusGroup = statusGroup,
        host = host,
    )

    fun application(user: User, posting: JobPosting, detail: JobApplicationDetail) =
        JobApplication(JobApplicationId(user.id!!, posting.id!!), user, postingSchedule = null, detail)

    fun organization(name: String = "가람복지관") = VolunteerOrganization(organizationKey = "$name-${System.nanoTime()}", name = name)

    /** 봉사 목록에 보이는 카드 */
    fun program(
        organization: VolunteerOrganization,
        title: String = "병동 식사 보조 봉사",
        recruitStartDate: LocalDate? = null,
        recruitEndDate: LocalDate = VolunteerProgram.NO_DEADLINE,
        event: Event? = null,
        listed: Boolean = true,
        reopenedAt: LocalDateTime? = null,
    ) = VolunteerProgram(
        organization = organization,
        event = event,
        title = title,
        category = VolunteerCategory.OTHER,
        status = VolunteerStatus.OPEN,
        listed = listed,
        recruitStartDate = recruitStartDate,
        recruitEndDate = recruitEndDate,
        reopenedAt = reopenedAt,
        firstPostedAt = LocalDateTime.now().minusDays(10),
        lastPostedAt = LocalDateTime.now().minusDays(10),
    )

    /** [program] 에 묶인 회차 하나 */
    fun session(program: VolunteerProgram, recruitStartDate: LocalDate?, recruitEndDate: LocalDate?) = VolunteerPosting(
        source = VolunteerSource.V1365,
        sourceId = "S${System.nanoTime()}",
        program = program,
        title = program.title,
        organizationName = program.organization.name,
        seriesKey = program.title,
        titleKey = program.title,
        sourceUrl = "https://example.com/volunteer",
        listHash = "hash",
        firstSeenAt = LocalDateTime.now().minusDays(10),
        recruitStartDate = recruitStartDate,
        recruitEndDate = recruitEndDate,
        status = VolunteerStatus.OPEN,
    )
}
