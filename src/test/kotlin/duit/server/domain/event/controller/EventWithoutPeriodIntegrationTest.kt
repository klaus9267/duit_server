package duit.server.domain.event.controller

import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.entity.EventType
import duit.server.domain.host.entity.Host
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

@DisplayName("행사 기간이 없는 행사 (공모전·서포터즈) API 통합 테스트")
class EventWithoutPeriodIntegrationTest : IntegrationTestSupport() {

    private lateinit var admin: User
    private lateinit var host: Host
    private lateinit var contest: Event
    private lateinit var conference: Event

    private val now = LocalDateTime.now()

    @BeforeEach
    fun setUp() {
        admin = TestFixtures.user(nickname = "공모전관리자", providerId = "no-period-admin")
        entityManager.persist(admin)
        entityManager.persist(TestFixtures.admin(user = admin))

        host = TestFixtures.host(name = "행사기간없음주최")
        entityManager.persist(host)

        contest = persistEvent(
            title = "행사기간없음 공모전",
            startAt = null,
            endAt = null,
            recruitmentStartAt = now.minusDays(3),
            recruitmentEndAt = now.plusDays(10),
            status = EventStatus.RECRUITING,
            eventType = EventType.CONTEST,
        )
        conference = persistEvent(
            title = "행사기간있음 학술대회",
            startAt = now.plusDays(20),
            endAt = now.plusDays(21),
            recruitmentEndAt = now.plusDays(5),
            status = EventStatus.RECRUITING,
            eventType = EventType.CONFERENCE,
        )
        entityManager.flush()
        entityManager.clear()
    }

    private fun persistEvent(
        title: String,
        startAt: LocalDateTime?,
        endAt: LocalDateTime?,
        recruitmentStartAt: LocalDateTime? = null,
        recruitmentEndAt: LocalDateTime?,
        status: EventStatus,
        eventType: EventType,
    ): Event = TestFixtures.event(
        title = title,
        startAt = startAt,
        endAt = endAt,
        recruitmentStartAt = recruitmentStartAt,
        recruitmentEndAt = recruitmentEndAt,
        status = status,
        statusGroup = if (status == EventStatus.FINISHED) EventStatusGroup.FINISHED else EventStatusGroup.ACTIVE,
        eventType = eventType,
        host = host,
    ).also(entityManager::persist)

    private fun eventData(vararg fields: Pair<String, Any?>) = MockMultipartFile(
        "data", "", "application/json",
        objectMapper.writeValueAsBytes(
            mapOf("title" to "새 공모전", "uri" to "https://example.com/contest", "eventType" to "CONTEST", "hostId" to host.id!!) + fields
        )
    )

    @Nested
    @DisplayName("등록·수정·상세")
    inner class Write {

        @Test
        fun `관리자는 행사 기간 없이 모집 기간만으로 행사를 등록하고 상세에서 startAt 이 null 로 보인다`() {
            val body = mockMvc.perform(
                multipart("/api/v1/events/admin")
                    .file(eventData("recruitmentStartAt" to "2031-11-01T09:00:00", "recruitmentEndAt" to "2031-11-30T23:59:00"))
                    .header("Authorization", adminAuthHeader(admin.id!!))
            )
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$.startAt").value(null as Any?))
                .andExpect(jsonPath("$.endAt").value(null as Any?))
                .andExpect(jsonPath("$.recruitmentEndAt").value("2031-11-30T23:59:00"))
                .andReturn().response.contentAsString
            val id = objectMapper.readTree(body)["id"].asLong()

            mockMvc.perform(get("/api/v2/events/{eventId}", id))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.startAt").value(null as Any?))
                .andExpect(jsonPath("$.recruitmentStartAt").value("2031-11-01T09:00:00"))
        }

        @Test
        fun `사용자 제보도 행사 기간 없이 받을 수 있다`() {
            mockMvc.perform(
                multipart("/api/v1/events")
                    .file(eventData("recruitmentEndAt" to "2031-11-30T23:59:00"))
            )
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$.startAt").value(null as Any?))
                .andExpect(jsonPath("$.eventStatus").value("PENDING"))
        }

        @Test
        fun `행사 기간도 모집 마감도 없으면 400 을 돌려준다`() {
            mockMvc.perform(
                multipart("/api/v1/events/admin")
                    .file(eventData("recruitmentStartAt" to "2031-11-01T09:00:00"))
                    .header("Authorization", adminAuthHeader(admin.id!!))
            )
                .andExpect(status().isBadRequest)
                .andExpect(jsonPath("$.fieldErrors[*].message", hasItem("행사 기간이 없으면 모집 마감일은 필수입니다")))
        }

        @Test
        fun `행사 종료일만 보내면 400 을 돌려준다`() {
            mockMvc.perform(
                multipart("/api/v1/events/admin")
                    .file(eventData("endAt" to "2031-12-01T18:00:00", "recruitmentEndAt" to "2031-11-30T23:59:00"))
                    .header("Authorization", adminAuthHeader(admin.id!!))
            )
                .andExpect(status().isBadRequest)
                .andExpect(
                    jsonPath("$.fieldErrors[*].message", hasItem("행사 종료일만 입력할 수 없습니다. 행사 시작일을 함께 입력해 주세요"))
                )
        }

        @Test
        fun `수정으로 기존 행사의 행사 기간을 지울 수 있다`() {
            mockMvc.perform(
                multipart("/api/v1/events/{eventId}", conference.id!!)
                    .file(eventData("title" to "행사기간 지운 학술대회", "recruitmentEndAt" to "2031-11-30T23:59:00"))
                    .with { it.method = "PUT"; it }
                    .header("Authorization", adminAuthHeader(admin.id!!))
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.startAt").value(null as Any?))
                .andExpect(jsonPath("$.endAt").value(null as Any?))

            mockMvc.perform(get("/api/v2/events/{eventId}", conference.id!!))
                .andExpect(jsonPath("$.startAt").value(null as Any?))
                .andExpect(jsonPath("$.title").value("행사기간 지운 학술대회"))
        }
    }

    @Nested
    @DisplayName("v2 목록")
    inner class List {

        private fun listIds(vararg params: Pair<String, String>) = mockMvc.perform(
            get("/api/v2/events").param("hostId", host.id!!.toString()).param("size", "50").apply {
                params.forEach { (name, value) -> param(name, value) }
            }
        ).andExpect(status().isOk)

        @Test
        fun `최신순 목록에 행사 기간 없는 행사가 startAt null 로 나온다`() {
            listIds("field" to "CREATED_AT")
                .andExpect(jsonPath("$.content[*].id", containsInAnyOrder(contest.id!!.toInt(), conference.id!!.toInt())))
                .andExpect(jsonPath("$.content[?(@.id == ${contest.id})].startAt").value(null as Any?))
        }

        @Test
        fun `행사 날짜순 목록은 행사 기간 없는 행사를 뺀다`() {
            listIds("field" to "START_DATE")
                .andExpect(jsonPath("$.content[*].id", hasItem(conference.id!!.toInt())))
                .andExpect(jsonPath("$.content[*].id", not(hasItem(contest.id!!.toInt()))))
        }

        @Test
        fun `모집 마감순 목록에는 행사 기간 없는 행사가 나온다`() {
            listIds("field" to "RECRUITMENT_DEADLINE")
                .andExpect(jsonPath("$.content[*].id", containsInAnyOrder(contest.id!!.toInt(), conference.id!!.toInt())))
        }

        @Test
        fun `행사일 필터는 행사 기간 없는 행사를 빼고 모집일 필터는 넣는다`() {
            val today = now.toLocalDate()
            listIds("field" to "ID", "eventDateFrom" to today.toString(), "eventDateTo" to today.plusDays(30).toString())
                .andExpect(jsonPath("$.content[*].id", hasItem(conference.id!!.toInt())))
                .andExpect(jsonPath("$.content[*].id", not(hasItem(contest.id!!.toInt()))))

            listIds("field" to "ID", "recruitmentDateFrom" to today.plusDays(8).toString(), "recruitmentDateTo" to today.plusDays(9).toString())
                .andExpect(jsonPath("$.content[*].id", hasItem(contest.id!!.toInt())))
                .andExpect(jsonPath("$.content[*].id", not(hasItem(conference.id!!.toInt()))))
        }
    }

    @Nested
    @DisplayName("북마크 달력")
    inner class Calendar {

        @Test
        fun `행사 기간 없는 행사는 모집 기간이 겹치는 달마다 나오고 모집 시작일 순서로 끼어든다`() {
            val octoberToNovember = persistEvent(
                title = "10/20~11/05 모집",
                startAt = null, endAt = null,
                recruitmentStartAt = LocalDateTime.of(2031, 10, 20, 9, 0),
                recruitmentEndAt = LocalDateTime.of(2031, 11, 5, 23, 59),
                status = EventStatus.RECRUITING, eventType = EventType.CONTEST,
            )
            val novemberEvent = persistEvent(
                title = "11/10 학술대회",
                startAt = LocalDateTime.of(2031, 11, 10, 9, 0), endAt = null,
                recruitmentEndAt = null,
                status = EventStatus.EVENT_WAITING, eventType = EventType.CONFERENCE,
            )
            val deadlineOnly = persistEvent(
                title = "11/20 마감",
                startAt = null, endAt = null,
                recruitmentEndAt = LocalDateTime.of(2031, 11, 20, 18, 0),
                status = EventStatus.RECRUITING, eventType = EventType.SUPPORTERS,
            )
            val december = persistEvent(
                title = "12월 모집",
                startAt = null, endAt = null,
                recruitmentStartAt = LocalDateTime.of(2031, 12, 1, 9, 0),
                recruitmentEndAt = LocalDateTime.of(2031, 12, 10, 18, 0),
                status = EventStatus.RECRUITMENT_WAITING, eventType = EventType.CONTEST,
            )
            listOf(octoberToNovember, novemberEvent, deadlineOnly, december).forEach {
                entityManager.persist(TestFixtures.bookmark(user = admin, event = it))
            }
            entityManager.flush()
            entityManager.clear()

            fun calendar(month: Int) = mockMvc.perform(
                get("/api/v1/events/calendar")
                    .header("Authorization", authHeader(admin.id!!))
                    .param("year", "2031")
                    .param("month", month.toString())
            ).andExpect(status().isOk)

            calendar(11)
                .andExpect(jsonPath("$[*].title").value(contains("10/20~11/05 모집", "11/10 학술대회", "11/20 마감")))
                .andExpect(jsonPath("$[0].startAt").value(null as Any?))
            calendar(10).andExpect(jsonPath("$[*].title").value(contains("10/20~11/05 모집")))
            calendar(12).andExpect(jsonPath("$[*].title").value(contains("12월 모집")))
        }
    }
}
