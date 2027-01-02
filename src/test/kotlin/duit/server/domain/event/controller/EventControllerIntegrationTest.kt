package duit.server.domain.event.controller

import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.service.EventSubmissionLimiter
import duit.server.domain.host.entity.Host
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.greaterThanOrEqualTo
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultHandlers.print
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

@DisplayName("Event API v1 통합 테스트")
class EventControllerIntegrationTest : IntegrationTestSupport() {

    private lateinit var user: User
    private lateinit var host: Host
    private lateinit var approvedEvent: Event
    private lateinit var pendingEvent: Event
    private lateinit var finishedEvent: Event

    @BeforeEach
    fun setUp() {
        user = TestFixtures.user(nickname = "이벤트유저", providerId = "event-provider")
        entityManager.persist(user)
        // 관리자 엔드포인트 테스트용: user 를 관리자로 등록
        entityManager.persist(TestFixtures.admin(user = user))

        host = TestFixtures.host(name = "이벤트테스트주최")
        entityManager.persist(host)

        approvedEvent = TestFixtures.event(
            title = "승인된 행사",
            host = host,
            status = EventStatus.ACTIVE,
            statusGroup = EventStatusGroup.ACTIVE,
            eventType = "CONFERENCE"
        )
        approvedEvent.view.count = 10
        entityManager.persist(approvedEvent)

        pendingEvent = TestFixtures.event(
            title = "승인대기 행사",
            host = host,
            status = EventStatus.PENDING,
            statusGroup = EventStatusGroup.PENDING,
            eventType = "SEMINAR"
        )
        entityManager.persist(pendingEvent)

        finishedEvent = TestFixtures.event(
            title = "종료된 행사",
            host = host,
            status = EventStatus.FINISHED,
            statusGroup = EventStatusGroup.FINISHED,
            eventType = "WORKSHOP",
            startAt = LocalDateTime.now().minusDays(10),
            endAt = LocalDateTime.now().minusDays(9)
        )
        finishedEvent.view.count = 5
        entityManager.persist(finishedEvent)

        // 북마크 데이터
        entityManager.persist(TestFixtures.bookmark(user = user, event = approvedEvent))

        entityManager.flush()
        entityManager.clear()
    }

    private fun persistEventOf(host: Host, title: String): Event =
        TestFixtures.event(title = title, host = host).also { entityManager.persist(it) }

    private fun persistHost(name: String): Host = TestFixtures.host(name = name).also { entityManager.persist(it) }

    private fun findHost(id: Long): Host? = entityManager.find(Host::class.java, id)

    @Nested
    @DisplayName("GET /api/v1/events - 행사 목록 조회")
    @Disabled("V1 API uses MySQL native query (FIND_IN_SET, UNIX_TIMESTAMP) - incompatible with H2 test database")
    inner class GetEventsTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("기본 목록을 조회한다")
            fun getEventsDefault() {
                mockMvc.perform(get("/api/v1/events"))
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
            }

            @Test
            @DisplayName("종료된 행사를 포함하여 조회한다")
            fun getEventsIncludeFinished() {
                mockMvc.perform(
                    get("/api/v1/events")
                        .param("includeFinished", "true")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
            }
        }
    }

    @Nested
    @DisplayName("POST /api/v1/events - 행사 생성 (사용자)")
    inner class CreateEventByUserTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("행사를 생성한다 (사용자 - PENDING)")
            fun createEvent() {
                val eventData = objectMapper.writeValueAsBytes(
                    mapOf(
                        "title" to "새 행사",
                        "startAt" to "2026-06-01T09:00:00",
                        "endAt" to "2026-06-01T18:00:00",
                        "uri" to "https://example.com/new-event",
                        "eventType" to "CONFERENCE",
                        "hostId" to host.id!!
                    )
                )
                val data = MockMultipartFile("data", "", "application/json", eventData)

                mockMvc.perform(
                    multipart("/api/v1/events")
                        .file(data)
                )
                    .andDo(print())
                    .andExpect(status().isCreated)
                    .andExpect(jsonPath("$.title").value("새 행사"))
                    .andExpect(jsonPath("$.eventStatus").value("PENDING"))
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            private fun submit(changes: Map<String, Any?> = emptyMap(), ip: String = "203.0.113.70"): ResultActions {
                val event = mapOf(
                    "title" to "새 행사",
                    "startAt" to "2026-06-01T09:00:00",
                    "uri" to "https://example.com/new-event",
                    "eventTypeCode" to "CONFERENCE",
                    "hostId" to host.id!!,
                ) + changes
                return mockMvc.perform(
                    multipart("/api/v1/events")
                        .file(MockMultipartFile("data", "", "application/json", objectMapper.writeValueAsBytes(event)))
                        .header("X-Forwarded-For", ip)
                )
            }

            @Test
            @DisplayName("링크로 열 수 없거나 위험한 주소는 400")
            fun rejectsUnsafeUri() {
                listOf("javascript:alert(document.cookie)", " JavaScript:alert(1)", "data:text/html,<script>1</script>", "//evil.example", "example.com", "https://")
                    .forEach { uri ->
                        submit(mapOf("uri" to uri))
                            .andExpect(status().isBadRequest)
                            .andExpect(jsonPath("$.fieldErrors[0].field").value("uri"))
                    }
                submit(mapOf("uri" to " HTTPS://example.com/행사 안내.pdf ")).andExpect(status().isCreated)
            }

            @Test
            @DisplayName("컬럼보다 긴 제목·주최 이름·주소는 400")
            fun rejectsTooLongText() {
                mapOf(
                    "title" to mapOf("title" to "가".repeat(256)),
                    "uri" to mapOf("uri" to "https://example.com/" + "a".repeat(4_000)),
                    "hostName" to mapOf("hostId" to null, "hostName" to "가".repeat(256)),
                    "hosts[0].hostName" to mapOf("hostId" to null, "hosts" to listOf(mapOf("hostName" to "가".repeat(256)))),
                ).forEach { (field, changes) ->
                    submit(changes)
                        .andExpect(status().isBadRequest)
                        .andExpect(jsonPath("$.fieldErrors[0].field").value(field))
                }
            }

            @Test
            @DisplayName("한 주소에서 너무 많이 보내면 429")
            fun limitsSubmissions() {
                val ip = "203.0.113.71"
                repeat(EventSubmissionLimiter.MAX_PER_IP) { submit(mapOf("hostId" to 999_999), ip).andExpect(status().isNotFound) }

                submit(ip = ip).andExpect(status().isTooManyRequests).andExpect(header().exists("Retry-After"))
                submit(ip = "203.0.113.72").andExpect(status().isCreated)
            }
        }
    }

    @Nested
    @DisplayName("POST /api/v1/events/admin - 관리자 행사 생성")
    inner class CreateEventByAdminTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("관리자가 행사를 생성한다 (자동 승인)")
            fun createAdminEvent() {
                val eventData = objectMapper.writeValueAsBytes(
                    mapOf(
                        "title" to "관리자 행사",
                        "startAt" to "2026-07-01T09:00:00",
                        "endAt" to "2026-07-01T18:00:00",
                        "uri" to "https://example.com/admin-event",
                        "eventType" to "SEMINAR",
                        "hostId" to host.id!!
                    )
                )
                val data = MockMultipartFile("data", "", "application/json", eventData)

                mockMvc.perform(
                    multipart("/api/v1/events/admin")
                        .file(data)
                        .header("Authorization", adminAuthHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isCreated)
                    .andExpect(jsonPath("$.title").value("관리자 행사"))
                    .andExpect(jsonPath("$.eventStatus").value("RECRUITMENT_WAITING"))
            }

            @Test
            @DisplayName("여러 주최로 생성한다 - 순서 유지, host 는 첫 번째 주최, 신규 주최 로고는 thumbnailIndex 로 매핑")
            fun createAdminEventWithMultipleHosts() {
                val eventData = objectMapper.writeValueAsBytes(
                    mapOf(
                        "title" to "공동 주최 행사",
                        "startAt" to "2026-07-01T09:00:00",
                        "endAt" to "2026-07-01T18:00:00",
                        "uri" to "https://example.com/co-hosted",
                        "eventType" to "SEMINAR",
                        "hosts" to listOf(
                            mapOf("hostName" to "신규공동주최", "thumbnailIndex" to 0),
                            mapOf("hostId" to host.id!!),
                        )
                    )
                )
                val data = MockMultipartFile("data", "", "application/json", eventData)
                val logo = TestFixtures.pngFile("hostThumbnails")

                mockMvc.perform(
                    multipart("/api/v1/events/admin")
                        .file(data)
                        .file(logo)
                        .header("Authorization", adminAuthHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isCreated)
                    .andExpect(jsonPath("$.hosts.length()").value(2))
                    .andExpect(jsonPath("$.hosts[0].name").value("신규공동주최"))
                    .andExpect(jsonPath("$.hosts[0].thumbnail").isNotEmpty)
                    .andExpect(jsonPath("$.hosts[1].id").value(host.id!!.toInt()))
                    .andExpect(jsonPath("$.host.name").value("신규공동주최"))

                entityManager.flush()
                val savedHostNames = entityManager.createQuery(
                    "SELECT eh.host.name FROM EventHost eh WHERE eh.event.title = '공동 주최 행사' ORDER BY eh.sortOrder",
                    String::class.java
                ).resultList
                assertEquals(listOf("신규공동주최", host.name), savedHostNames)
            }

            @Test
            @DisplayName("hostId 의 주최가 정리돼 없어도 hostName 이 함께 오면 그 이름의 주최로 생성한다")
            fun createAdminEventWithRemovedHostIdAndName() {
                fun create(hostId: Long, hostName: String) = mockMvc.perform(
                    multipart("/api/v1/events/admin")
                        .file(
                            MockMultipartFile(
                                "data", "", "application/json",
                                objectMapper.writeValueAsBytes(
                                    mapOf(
                                        "title" to "정리된 주최 id 로 보낸 행사",
                                        "startAt" to "2026-07-01T09:00:00",
                                        "uri" to "https://example.com/removed-host",
                                        "eventType" to "SEMINAR",
                                        "hostId" to hostId,
                                        "hostName" to hostName,
                                    )
                                )
                            )
                        )
                        .header("Authorization", adminAuthHeader(user.id!!))
                ).andDo(print()).andExpect(status().isCreated)

                create(hostId = 999_999L, hostName = "정리된 주최")
                    .andExpect(jsonPath("$.host.name").value("정리된 주최"))
                create(hostId = host.id!!, hostName = "다른 이름")
                    .andExpect(jsonPath("$.host.id").value(host.id!!.toInt()))
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("인증 없이 접근하면 401을 반환한다")
            fun unauthorized() {
                val eventData = objectMapper.writeValueAsBytes(
                    mapOf(
                        "title" to "행사",
                        "startAt" to "2026-07-01T09:00:00",
                        "uri" to "https://example.com",
                        "eventType" to "SEMINAR",
                        "hostId" to host.id!!
                    )
                )
                val data = MockMultipartFile("data", "", "application/json", eventData)

                mockMvc.perform(
                    multipart("/api/v1/events/admin")
                        .file(data)
                )
                    .andDo(print())
                    .andExpect(status().isUnauthorized)
            }

            @Test
            @DisplayName("없는 hostId 만 보내면 404를 반환한다")
            fun unknownHostIdWithoutName() {
                val eventData = objectMapper.writeValueAsBytes(
                    mapOf(
                        "title" to "없는 주최 행사",
                        "startAt" to "2026-07-01T09:00:00",
                        "uri" to "https://example.com/unknown-host",
                        "eventType" to "SEMINAR",
                        "hostId" to 999_999L,
                    )
                )

                mockMvc.perform(
                    multipart("/api/v1/events/admin")
                        .file(MockMultipartFile("data", "", "application/json", eventData))
                        .header("Authorization", adminAuthHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isNotFound)
            }

            @Test
            @DisplayName("hosts 와 hostId 를 함께 보내면 400을 반환한다")
            fun mixedHostInputs() {
                val eventData = objectMapper.writeValueAsBytes(
                    mapOf(
                        "title" to "행사",
                        "startAt" to "2026-07-01T09:00:00",
                        "uri" to "https://example.com",
                        "eventType" to "SEMINAR",
                        "hostId" to host.id!!,
                        "hosts" to listOf(mapOf("hostId" to host.id!!))
                    )
                )
                val data = MockMultipartFile("data", "", "application/json", eventData)

                mockMvc.perform(
                    multipart("/api/v1/events/admin")
                        .file(data)
                        .header("Authorization", adminAuthHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isBadRequest)
            }

            @Test
            @DisplayName("빈 hosts 를 보내면 400을 반환한다")
            fun emptyHosts() {
                val eventData = objectMapper.writeValueAsBytes(
                    mapOf(
                        "title" to "행사",
                        "startAt" to "2026-07-01T09:00:00",
                        "uri" to "https://example.com",
                        "eventType" to "SEMINAR",
                        "hosts" to emptyList<Any>()
                    )
                )
                val data = MockMultipartFile("data", "", "application/json", eventData)

                mockMvc.perform(
                    multipart("/api/v1/events/admin")
                        .file(data)
                        .header("Authorization", adminAuthHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isBadRequest)
            }
        }
    }

    @Nested
    @DisplayName("GET /api/v1/events/calendar - 캘린더용 행사 조회")
    inner class GetEventsForCalendarTests {

        private fun calendarEvent(
            title: String,
            startAt: LocalDateTime,
            endAt: LocalDateTime? = null,
            recruitmentStartAt: LocalDateTime? = null,
            recruitmentEndAt: LocalDateTime? = null,
            status: EventStatus = EventStatus.RECRUITING,
            eventType: String = "CONFERENCE",
            hosts: List<Host> = listOf(host),
        ): Event = TestFixtures.event(
            title = title,
            startAt = startAt,
            endAt = endAt,
            recruitmentStartAt = recruitmentStartAt,
            recruitmentEndAt = recruitmentEndAt,
            status = status,
            statusGroup = if (status == EventStatus.PENDING) EventStatusGroup.PENDING else EventStatusGroup.ACTIVE,
            eventType = eventType,
            hosts = hosts,
        ).also(entityManager::persist)

        private fun calendar(year: Int, month: Int, vararg params: Pair<String, String>, userId: Long? = null) =
            mockMvc.perform(
                get("/api/v1/events/calendar")
                    .param("year", year.toString())
                    .param("month", month.toString())
                    .apply { params.forEach { (name, value) -> param(name, value) } }
                    .apply { userId?.let { header("Authorization", authHeader(it)) } }
            ).andDo(print())

        @BeforeEach
        fun setUpCalendarEvents() {
            val coHost = TestFixtures.host(name = "달력테스트 공동주최").also(entityManager::persist)
            val acrossMonths = calendarEvent(
                "달력테스트 2월말~3월초 행사",
                startAt = LocalDateTime.of(2031, 2, 27, 10, 0),
                endAt = LocalDateTime.of(2031, 3, 2, 18, 0),
                hosts = listOf(host, coHost),
            )
            val recruitingInMarch = calendarEvent(
                "달력테스트 3월 모집 4월 행사",
                startAt = LocalDateTime.of(2031, 4, 10, 10, 0),
                recruitmentStartAt = LocalDateTime.of(2031, 3, 5, 0, 0),
                recruitmentEndAt = LocalDateTime.of(2031, 3, 20, 23, 59),
            )
            calendarEvent(
                "달력테스트 3월 모집 마감만",
                startAt = LocalDateTime.of(2031, 5, 10, 10, 0),
                recruitmentEndAt = LocalDateTime.of(2031, 3, 25, 23, 59),
            )
            calendarEvent(
                "달력테스트 2월~4월 모집",
                startAt = LocalDateTime.of(2031, 5, 20, 10, 0),
                recruitmentStartAt = LocalDateTime.of(2031, 2, 20, 0, 0),
                recruitmentEndAt = LocalDateTime.of(2031, 4, 5, 23, 59),
            )
            calendarEvent("달력테스트 3월 세미나", startAt = LocalDateTime.of(2031, 3, 15, 14, 0), eventType = "SEMINAR")
            calendarEvent("달력테스트 모집일 없는 6월 행사", startAt = LocalDateTime.of(2031, 6, 1, 10, 0))
            calendarEvent("달력테스트 승인 대기 3월 행사", startAt = LocalDateTime.of(2031, 3, 10, 10, 0), status = EventStatus.PENDING)
            calendarEvent("달력테스트 1월 행사", startAt = LocalDateTime.of(2031, 1, 10, 10, 0))

            entityManager.persist(TestFixtures.bookmark(user = user, event = acrossMonths))
            entityManager.persist(TestFixtures.bookmark(user = user, event = recruitingInMarch))
            entityManager.flush()
            entityManager.clear()
        }

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("월별 캘린더 행사를 조회한다")
            fun getCalendarEvents() {
                val now = LocalDateTime.now()

                calendar(now.year, now.monthValue, userId = user.id!!)
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$").isArray)
            }

            @Test
            @DisplayName("기본값은 북마크 달력 - 행사 기간이나 모집 기간이 그 달에 걸치는 북마크 행사를 시작 순으로")
            fun bookmarkedByDefault() {
                calendar(2031, 3, userId = user.id!!)
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$[*].title").value(contains("달력테스트 2월말~3월초 행사", "달력테스트 3월 모집 4월 행사")))
                    .andExpect(jsonPath("$[*].isBookmarked").value(contains(true, true)))
            }

            @Test
            @DisplayName("여러 달에 걸친 행사는 걸친 달마다 나오고, 주최가 여럿이어도 한 번만 나온다")
            fun eventAcrossMonths() {
                listOf(2, 3).forEach { month ->
                    calendar(2031, month, userId = user.id!!)
                        .andExpect(status().isOk)
                        .andExpect(
                            jsonPath("$[?(@.title == '달력테스트 2월말~3월초 행사')].hosts[*].name")
                                .value(contains(host.name, "달력테스트 공동주최"))
                        )
                }
            }

            @Test
            @DisplayName("bookmarked=false 는 로그인 없이 승인된 행사 전체 - 승인 대기, 모집일 없이 다른 달에 열리는 행사는 빠진다")
            fun allEventsWithoutLogin() {
                calendar(2031, 3, "bookmarked" to "false")
                    .andExpect(status().isOk)
                    .andExpect(
                        jsonPath("$[*].title").value(
                            contains(
                                "달력테스트 2월말~3월초 행사",
                                "달력테스트 3월 세미나",
                                "달력테스트 3월 모집 4월 행사",
                                "달력테스트 3월 모집 마감만",
                                "달력테스트 2월~4월 모집",
                            )
                        )
                    )
                    .andExpect(jsonPath("$[*].isBookmarked").value(contains(false, false, false, false, false)))
            }

            @Test
            @DisplayName("bookmarked=false 를 로그인해서 보면 북마크한 행사에 isBookmarked=true")
            fun allEventsWithLogin() {
                calendar(2031, 2, "bookmarked" to "false", userId = user.id!!)
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$[*].title").value(contains("달력테스트 2월말~3월초 행사", "달력테스트 2월~4월 모집")))
                    .andExpect(jsonPath("$[*].isBookmarked").value(contains(true, false)))
            }

            @Test
            @DisplayName("type 으로 행사 유형을 거른다 - 같은 달 캐시 하나를 요청마다 거르므로 유형끼리 섞이지 않는다")
            fun filterByType() {
                calendar(2031, 3, "bookmarked" to "false", "type" to "SEMINAR")
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$[*].title").value(contains("달력테스트 3월 세미나")))
                calendar(2031, 3, "bookmarked" to "false", "type" to "CONFERENCE")
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.length()").value(4))
                    .andExpect(jsonPath("$[?(@.title == '달력테스트 3월 세미나')]").isEmpty)
                calendar(2031, 3, "bookmarked" to "false")
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.length()").value(5))
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("북마크 달력(기본값)을 인증 없이 요청하면 401을 반환한다")
            fun unauthorized() {
                calendar(2026, 6)
                    .andExpect(status().isUnauthorized)
            }

            @Test
            @DisplayName("월이 범위를 벗어나면 400을 반환한다")
            fun invalidMonth() {
                calendar(2031, 13, "bookmarked" to "false")
                    .andExpect(status().isBadRequest)
            }
        }
    }

    @Nested
    @DisplayName("PATCH /api/v1/events/{eventId}/approve - 행사 승인")
    inner class ApproveEventTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("행사를 승인한다")
            fun approveEvent() {
                mockMvc.perform(
                    patch("/api/v1/events/{eventId}/approve", pendingEvent.id!!)
                        .header("Authorization", adminAuthHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isNoContent)
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("인증 없이 접근하면 401을 반환한다")
            fun unauthorized() {
                mockMvc.perform(
                    patch("/api/v1/events/{eventId}/approve", pendingEvent.id!!)
                )
                    .andDo(print())
                    .andExpect(status().isUnauthorized)
            }
        }
    }

    @Nested
    @DisplayName("PUT /api/v1/events/{eventId} - 행사 수정")
    inner class UpdateEventTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("행사를 수정한다")
            fun updateEvent() {
                val updateData = objectMapper.writeValueAsBytes(
                    mapOf(
                        "title" to "수정된 행사",
                        "startAt" to "2026-08-01T09:00:00",
                        "endAt" to "2026-08-01T18:00:00",
                        "uri" to "https://example.com/updated",
                        "eventType" to "CONFERENCE",
                        "hostId" to host.id!!
                    )
                )
                val data = MockMultipartFile("data", "", "application/json", updateData)

                mockMvc.perform(
                    multipart("/api/v1/events/{eventId}", approvedEvent.id!!)
                        .file(data)
                        .with { it.method = "PUT"; it }
                        .header("Authorization", adminAuthHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.title").value("수정된 행사"))
            }

            @Test
            @DisplayName("hosts 로 주최를 교체하고, 다시 순서를 바꿔도 event_hosts 가 요청 순서대로 저장된다")
            fun updateEventHostsReplaceAndReorder() {
                val otherHost = TestFixtures.host(name = "다른주최")
                entityManager.persist(otherHost)
                entityManager.flush()
                entityManager.clear()

                fun putHosts(vararg hostIds: Long) = mockMvc.perform(
                    multipart("/api/v1/events/{eventId}", approvedEvent.id!!)
                        .file(
                            MockMultipartFile(
                                "data", "", "application/json",
                                objectMapper.writeValueAsBytes(
                                    mapOf(
                                        "title" to "공동 주최로 수정",
                                        "startAt" to "2026-08-01T09:00:00",
                                        "uri" to "https://example.com/updated",
                                        "eventType" to "CONFERENCE",
                                        "hosts" to hostIds.map { mapOf("hostId" to it) }
                                    )
                                )
                            )
                        )
                        .with { it.method = "PUT"; it }
                        .header("Authorization", adminAuthHeader(user.id!!))
                ).andDo(print()).andExpect(status().isOk).also {
                    entityManager.flush()
                    entityManager.clear()
                }

                putHosts(host.id!!, otherHost.id!!)
                    .andExpect(jsonPath("$.hosts[*].id").value(contains(host.id!!.toInt(), otherHost.id!!.toInt())))
                putHosts(otherHost.id!!, host.id!!)
                    .andExpect(jsonPath("$.hosts[*].id").value(contains(otherHost.id!!.toInt(), host.id!!.toInt())))
                    .andExpect(jsonPath("$.host.id").value(otherHost.id!!.toInt()))

                val storedOrder = entityManager.createQuery(
                    "SELECT eh.host.id FROM EventHost eh WHERE eh.event.id = :eventId ORDER BY eh.sortOrder",
                    Long::class.javaObjectType
                ).setParameter("eventId", approvedEvent.id!!).resultList
                assertEquals(listOf(otherHost.id!!, host.id!!), storedOrder)
            }

            @Test
            @DisplayName("주최를 바꾸면 남은 행사가 없는 이전 주최는 삭제되고, 다른 행사가 있는 주최는 남는다")
            fun updateEventRemovesHostWithoutEvents() {
                val soloHost = persistHost("이 행사만 연 주최")
                val soloEvent = persistEventOf(soloHost, "단독 주최 행사")
                entityManager.flush()
                entityManager.clear()

                fun putHosts(eventId: Long, hostId: Long) = mockMvc.perform(
                    multipart("/api/v1/events/{eventId}", eventId)
                        .file(
                            MockMultipartFile(
                                "data", "", "application/json",
                                objectMapper.writeValueAsBytes(
                                    mapOf(
                                        "title" to "주최 변경",
                                        "startAt" to "2026-08-01T09:00:00",
                                        "uri" to "https://example.com/updated",
                                        "eventType" to "CONFERENCE",
                                        "hosts" to listOf(mapOf("hostId" to hostId))
                                    )
                                )
                            )
                        )
                        .with { it.method = "PUT"; it }
                        .header("Authorization", adminAuthHeader(user.id!!))
                ).andDo(print()).andExpect(status().isOk).also {
                    entityManager.flush()
                    entityManager.clear()
                }

                putHosts(soloEvent.id!!, host.id!!)
                assertNull(findHost(soloHost.id!!))

                putHosts(approvedEvent.id!!, persistHost("새 주최").id!!)
                assertNotNull(findHost(host.id!!))
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("존재하지 않는 eventId로 요청하면 404를 반환한다")
            fun notFoundEvent() {
                val updateData = objectMapper.writeValueAsBytes(
                    mapOf(
                        "title" to "수정",
                        "startAt" to "2026-08-01T09:00:00",
                        "uri" to "https://example.com",
                        "eventType" to "CONFERENCE",
                        "hostId" to host.id!!
                    )
                )
                val data = MockMultipartFile("data", "", "application/json", updateData)

                mockMvc.perform(
                    multipart("/api/v1/events/{eventId}", 999999)
                        .file(data)
                        .with { it.method = "PUT"; it }
                        .header("Authorization", adminAuthHeader(user.id!!))
                )
                    .andDo(print())
                    .andExpect(status().isNotFound)
            }

            @Test
            @DisplayName("인증 없이 접근하면 401을 반환한다")
            fun unauthorized() {
                val updateData = objectMapper.writeValueAsBytes(
                    mapOf(
                        "title" to "수정",
                        "startAt" to "2026-08-01T09:00:00",
                        "uri" to "https://example.com",
                        "eventType" to "CONFERENCE",
                        "hostId" to host.id!!
                    )
                )
                val data = MockMultipartFile("data", "", "application/json", updateData)

                mockMvc.perform(
                    multipart("/api/v1/events/{eventId}", approvedEvent.id!!)
                        .file(data)
                        .with { it.method = "PUT"; it }
                )
                    .andDo(print())
                    .andExpect(status().isUnauthorized)
            }
        }
    }

    @Nested
    @DisplayName("DELETE /api/v1/events/batch - 행사 일괄 삭제")
    inner class BatchDeleteEventsTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("행사를 일괄 삭제한다")
            fun batchDeleteEvents() {
                mockMvc.perform(
                    delete("/api/v1/events/batch")
                        .header("Authorization", adminAuthHeader(user.id!!))
                        .param("eventIds", approvedEvent.id!!.toString(), pendingEvent.id!!.toString())
                )
                    .andDo(print())
                    .andExpect(status().isOk)

                entityManager.flush()
                entityManager.clear()
                assertNotNull(findHost(host.id!!))
            }

            @Test
            @DisplayName("주최의 마지막 행사를 지우면 주최도 삭제되고 주최 목록 캐시도 비워진다")
            fun deletesHostWithoutEvents() {
                val soloHost = persistHost("이 행사만 연 주최")
                // 승인된 행사가 있어야 주최 목록에 나온다
                val soloEvent = persistEventOf(soloHost, "단독 주최 행사").apply { status = EventStatus.ACTIVE }
                entityManager.flush()
                entityManager.clear()

                mockMvc.perform(get("/api/v1/hosts").param("size", "100"))
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content[*].id", hasItem(soloHost.id!!.toInt())))

                mockMvc.perform(
                    delete("/api/v1/events/batch")
                        .header("Authorization", adminAuthHeader(user.id!!))
                        .param("eventIds", soloEvent.id!!.toString())
                )
                    .andDo(print())
                    .andExpect(status().isOk)

                entityManager.flush()
                entityManager.clear()
                assertNull(findHost(soloHost.id!!))
                mockMvc.perform(get("/api/v1/hosts").param("size", "100"))
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content[*].id", not(hasItem(soloHost.id!!.toInt()))))
            }

            @Test
            @DisplayName("구독자가 있는 주최는 행사가 남지 않아도 남긴다")
            fun keepsSubscribedHost() {
                val subscribedHost = persistHost("구독자가 있는 주최")
                val event = persistEventOf(subscribedHost, "구독 주최 행사")
                entityManager.persist(Subscription(user = user, type = SubscriptionType.EVENT_HOST, host = subscribedHost))
                entityManager.flush()
                entityManager.clear()

                mockMvc.perform(
                    delete("/api/v1/events/batch")
                        .header("Authorization", adminAuthHeader(user.id!!))
                        .param("eventIds", event.id!!.toString())
                )
                    .andDo(print())
                    .andExpect(status().isOk)

                entityManager.flush()
                entityManager.clear()
                assertNotNull(findHost(subscribedHost.id!!))
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("인증 없이 접근하면 401을 반환한다")
            fun unauthorized() {
                mockMvc.perform(
                    delete("/api/v1/events/batch")
                        .param("eventIds", approvedEvent.id!!.toString())
                )
                    .andDo(print())
                    .andExpect(status().isUnauthorized)
            }
        }
    }
}
