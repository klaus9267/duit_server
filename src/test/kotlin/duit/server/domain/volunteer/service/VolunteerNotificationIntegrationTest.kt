package duit.server.domain.volunteer.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
import duit.server.domain.volunteer.dto.source.VolunteerListing
import duit.server.domain.volunteer.entity.VolunteerBookmark
import duit.server.domain.volunteer.entity.VolunteerEligibility
import duit.server.domain.volunteer.entity.VolunteerOrganization
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import duit.server.domain.volunteer.support.VolunteerFixtures.TODAY
import duit.server.domain.volunteer.support.VolunteerFixtures.detail
import duit.server.domain.volunteer.support.VolunteerFixtures.v1365
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("봉사 알림 — 구독·북마크")
class VolunteerNotificationIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var writer: VolunteerSyncWriter

    @Autowired
    private lateinit var notifications: VolunteerNotificationService

    @Autowired
    private lateinit var alarmRepository: AlarmRepository

    @Autowired
    private lateinit var postingRepository: VolunteerPostingRepository

    @Autowired
    private lateinit var programRepository: VolunteerProgramRepository

    private val now: LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)
    private val settings = AlarmSettings(push = true, bookmark = true, calendar = false, marketing = false)

    private fun user(name: String): User =
        TestFixtures.user(nickname = name, providerId = "vol-$name", deviceToken = "token-$name", alarmSettings = settings)
            .also(entityManager::persist)

    private fun subscribe(
        user: User,
        type: SubscriptionType,
        eligibility: VolunteerEligibility = VolunteerEligibility.ALL,
        keyword: String? = null,
        organization: VolunteerOrganization? = null,
        region: WorkRegion? = null,
        sigungu: String? = null,
    ) = Subscription(
        user = user,
        type = type,
        keyword = keyword,
        volunteerOrganization = organization,
        region = region,
        sigungu = sigungu,
        eligibility = eligibility,
    ).also(entityManager::persist)

    /** 공고를 넣고 상세까지 읽어 알림을 보낼 수 있는 상태로 만든다 */
    private fun publish(listing: VolunteerListing, requirements: String? = null, at: LocalDateTime = now): VolunteerProgram {
        writer.applyListings(listOf(listing), at)
        val posting = postingRepository.findBySourceAndSourceId(listing.source, listing.sourceId)!!
        writer.applyDetail(posting.id!!, VolunteerDetailResult.Found(detail(requirements = requirements, recruitEnd = listing.recruitEndDate)), at)
        entityManager.flush()
        entityManager.clear()
        return programRepository.findWithOrganizationById(posting.program.id!!)!!
    }

    private fun alarmsOf(user: User): List<Alarm> = alarmRepository.findAll().filter { it.user.id == user.id }

    @Nested
    @DisplayName("새 봉사 구독 알림")
    inner class Subscriptions {
        @Test
        fun `한 사람에게 카드마다 알람 한 건 — 기관 구독이 키워드·지역보다 먼저`() {
            val nurse = user("nurse")
            val program = publish(v1365("1"))
            subscribe(nurse, SubscriptionType.VOLUNTEER_REGION, region = WorkRegion.SEOUL)
            subscribe(nurse, SubscriptionType.VOLUNTEER_KEYWORD, keyword = "식사보조")
            subscribe(nurse, SubscriptionType.VOLUNTEER_ORGANIZATION, organization = program.organization)
            entityManager.flush()

            val result = notifications.notifyOpenedPrograms(now)
            entityManager.flush()
            entityManager.clear()

            assertThat(result.alerted).isEqualTo(1)
            val alarm = alarmsOf(nurse).single()
            assertThat(alarm.type).isEqualTo(AlarmType.VOLUNTEER_SUBSCRIPTION_ORGANIZATION)
            assertThat(alarm.volunteerProgram!!.id).isEqualTo(program.id)
            assertThat(alarm.subscriptionLabel).isEqualTo("테스트대학교병원")
        }

        @Test
        fun `자격이 맞지 않으면 알리지 않는다 — 면허가 필요한 봉사는 간호학생 구독에 안 간다`() {
            val student = user("student")
            val nurse = user("nurse")
            subscribe(student, SubscriptionType.VOLUNTEER_KEYWORD, VolunteerEligibility.NURSING_STUDENT, keyword = "방문 간호")
            subscribe(nurse, SubscriptionType.VOLUNTEER_KEYWORD, VolunteerEligibility.NURSE, keyword = "방문 간호")
            publish(v1365("2", title = "독거 어르신 방문 간호 봉사", organization = "행복간호봉사회"), requirements = "간호사 면허 소지자")

            notifications.notifyOpenedPrograms(now)
            entityManager.flush()
            entityManager.clear()

            assertThat(alarmsOf(student)).isEmpty()
            assertThat(alarmsOf(nurse).map { it.type }).containsExactly(AlarmType.VOLUNTEER_SUBSCRIPTION_KEYWORD)
        }

        @Test
        fun `지역 구독은 시군구까지 맞춰 본다`() {
            val jongno = user("jongno")
            val gangnam = user("gangnam")
            subscribe(jongno, SubscriptionType.VOLUNTEER_REGION, region = WorkRegion.SEOUL, sigungu = "종로구")
            subscribe(gangnam, SubscriptionType.VOLUNTEER_REGION, region = WorkRegion.SEOUL, sigungu = "강남구")
            publish(v1365("1"))

            notifications.notifyOpenedPrograms(now)
            entityManager.flush()
            entityManager.clear()

            assertThat(alarmsOf(jongno).single().subscriptionLabel).isEqualTo("서울 종로구")
            assertThat(alarmsOf(gangnam)).isEmpty()
        }

        @Test
        fun `한 번 알린 카드는 다시 알리지 않는다`() {
            val nurse = user("nurse")
            subscribe(nurse, SubscriptionType.VOLUNTEER_KEYWORD, keyword = "식사보조")
            publish(v1365("1"))
            notifications.notifyOpenedPrograms(now)

            val second = notifications.notifyOpenedPrograms(now.plusHours(1))
            entityManager.flush()
            entityManager.clear()

            assertThat(second.alerted).isZero()
            assertThat(alarmsOf(nurse)).hasSize(1)
        }

        @Test
        fun `처음 수집한 카드는 기준선으로 두고 알리지 않는다`() {
            val nurse = user("nurse")
            subscribe(nurse, SubscriptionType.VOLUNTEER_KEYWORD, keyword = "식사보조")
            publish(v1365("1"))

            notifications.baseline(now)
            val result = notifications.notifyOpenedPrograms(now.plusMinutes(10))
            entityManager.flush()
            entityManager.clear()

            assertThat(result.alerted).isZero()
            assertThat(alarmsOf(nurse)).isEmpty()
        }

        @Test
        fun `상세를 아직 못 읽은 카드는 분류가 정해질 때까지(최대 12시간) 기다린다`() {
            val nurse = user("nurse")
            subscribe(nurse, SubscriptionType.VOLUNTEER_KEYWORD, keyword = "식사보조")
            writer.applyListings(listOf(v1365("1")), now)
            entityManager.flush()

            val waiting = notifications.notifyOpenedPrograms(now.plusHours(1))
            assertThat(waiting.waiting).isEqualTo(1)
            assertThat(waiting.alerted).isZero()

            val settled = notifications.notifyOpenedPrograms(now.plusHours(13))
            assertThat(settled.alerted).isEqualTo(1)
        }
    }

    @Nested
    @DisplayName("북마크 알림")
    inner class Bookmarks {
        @Test
        fun `내일 마감하는 북마크 카드는 아침에 한 번 알린다`() {
            val nurse = user("nurse")
            val program = publish(v1365("1", recruitEnd = TODAY.plusDays(1)))
            entityManager.persist(VolunteerBookmark(user = entityManager.find(User::class.java, nurse.id), program = entityManager.find(VolunteerProgram::class.java, program.id)))
            entityManager.flush()

            assertThat(notifications.remindClosingBookmarks(TODAY, now)).isEqualTo(1)
            entityManager.flush()
            assertThat(notifications.remindClosingBookmarks(TODAY, now.plusMinutes(5))).isZero()
            entityManager.flush()
            entityManager.clear()

            assertThat(alarmsOf(nurse).map { it.type }).containsExactly(AlarmType.VOLUNTEER_RECRUITMENT_END)
        }

        @Test
        fun `마감했다 다시 열린 카드 — 북마크한 사람에게 알리고 구독 알람은 다시 올린다`() {
            val nurse = user("nurse")
            subscribe(nurse, SubscriptionType.VOLUNTEER_KEYWORD, keyword = "식사보조")
            val program = publish(v1365("1"), at = now.minusDays(10))
            notifications.notifyOpenedPrograms(now.minusDays(10))
            entityManager.persist(VolunteerBookmark(user = entityManager.find(User::class.java, nurse.id), program = entityManager.find(VolunteerProgram::class.java, program.id)))
            entityManager.flush()
            val first = alarmsOf(nurse).single()
            first.isRead = true
            entityManager.flush()

            writer.applyListings(listOf(v1365("2", title = "외래 접수 안내 봉사")), now.minusDays(9))
            writer.closeMissing(VolunteerSource.V1365, setOf("2"), now.minusDays(9))
            writer.applyListings(listOf(v1365("1", recruitEnd = TODAY.plusDays(30))), now)
            entityManager.flush()
            entityManager.clear()

            val result = notifications.notifyOpenedPrograms(now)
            entityManager.flush()
            entityManager.clear()

            assertThat(result.alarms).isEqualTo(2)
            val alarms = alarmsOf(nurse).filter { it.volunteerProgram?.id == program.id }
            assertThat(alarms.map { it.type }).containsExactlyInAnyOrder(AlarmType.VOLUNTEER_SUBSCRIPTION_KEYWORD, AlarmType.VOLUNTEER_RECRUITMENT_START)
            val raised = alarms.single { it.type == AlarmType.VOLUNTEER_SUBSCRIPTION_KEYWORD }
            assertThat(raised.isRead).isFalse()
            assertThat(raised.createdAt).isEqualTo(now)
        }
    }

    @Nested
    @DisplayName("푸시 문구")
    inner class Push {
        @Test
        fun `봉사 알람 푸시는 봉사 카드 ID 를 싣는다`() {
            val nurse = user("nurse")
            val program = publish(v1365("1"))
            val alarm = Alarm(
                user = nurse,
                volunteerProgram = entityManager.find(VolunteerProgram::class.java, program.id),
                type = AlarmType.VOLUNTEER_SUBSCRIPTION_REGION,
                subscriptionLabel = "서울 종로구",
            ).also(entityManager::persist)
            entityManager.flush()

            val push = SubscriptionPushComposer.single(alarm)

            assertThat(push.title).isEqualTo("서울 종로구 봉사 모집 🔔")
            assertThat(push.body).isEqualTo("테스트대학교병원 · 병동 환자 식사보조 봉사")
            assertThat(push.data).containsEntry("volunteerProgramId", program.id.toString()).doesNotContainKey("eventId")
        }
    }

    @Nested
    @DisplayName("구독·알람 API — 봉사는 옛 앱에 숨긴다")
    inner class Api {
        @Test
        fun `봉사 구독을 만들고, 목록은 includeVolunteer 일 때만 준다`() {
            val nurse = user("nurse")
            entityManager.flush()

            mockMvc.perform(
                post("/api/v1/subscriptions").header(HttpHeaders.AUTHORIZATION, authHeader(nurse.id!!))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"type":"VOLUNTEER_REGION","region":"SEOUL","sigungu":"종로구","eligibility":"NURSING_STUDENT"}""")
            )
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$.type").value("VOLUNTEER_REGION"))
                .andExpect(jsonPath("$.eligibility").value("NURSING_STUDENT"))

            mockMvc.perform(get("/api/v1/subscriptions").header(HttpHeaders.AUTHORIZATION, authHeader(nurse.id!!)))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.length()").value(0))
            mockMvc.perform(get("/api/v1/subscriptions").header(HttpHeaders.AUTHORIZATION, authHeader(nurse.id!!)).param("includeVolunteer", "true"))
                .andExpect(jsonPath("$[0].sigungu").value("종로구"))
            mockMvc.perform(
                post("/api/v1/subscriptions").header(HttpHeaders.AUTHORIZATION, authHeader(nurse.id!!))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"type":"VOLUNTEER_REGION","region":"SEOUL","sigungu":"종로구"}""")
            ).andExpect(status().isBadRequest)
        }

        @Test
        fun `봉사 알람은 includeVolunteer 일 때만 알람 목록에 나온다`() {
            val nurse = user("nurse")
            subscribe(nurse, SubscriptionType.VOLUNTEER_KEYWORD, keyword = "식사보조")
            publish(v1365("1"))
            notifications.notifyOpenedPrograms(now)
            entityManager.flush()
            entityManager.clear()

            mockMvc.perform(get("/api/v2/alarms").header(HttpHeaders.AUTHORIZATION, authHeader(nurse.id!!)))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content.length()").value(0))
            mockMvc.perform(get("/api/v2/alarms").header(HttpHeaders.AUTHORIZATION, authHeader(nurse.id!!)).param("includeVolunteer", "true"))
                .andExpect(jsonPath("$.content[0].type").value("VOLUNTEER_SUBSCRIPTION_KEYWORD"))
                .andExpect(jsonPath("$.content[0].target.targetType").value("VOLUNTEER_PROGRAM"))
                .andExpect(jsonPath("$.content[0].target.volunteerProgram.title").value("병동 환자 식사보조 봉사"))
        }
    }
}
