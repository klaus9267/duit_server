package duit.server.domain.event.service

import duit.server.support.fixture.EventTypeFixtures
import duit.server.domain.eventtype.service.EventTypeResolver
import duit.server.application.security.SecurityUtil
import duit.server.domain.bookmark.service.BookmarkedEventIdsCache
import duit.server.domain.deadline.service.PostingChangeNotificationService
import duit.server.domain.event.dto.*
import duit.server.domain.common.dto.pagination.PaginationField
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.repository.EventRepository
import duit.server.domain.host.entity.Host
import duit.server.domain.host.service.HostService
import duit.server.domain.subscription.service.SubscriptionNotificationService
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.file.FileStorageService
import io.mockk.*
import org.junit.jupiter.api.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException
import org.springframework.web.multipart.MultipartFile
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.*

@DisplayName("EventService 단위 테스트")
class EventServiceUnitTest {

    private fun createHost(id: Long = 1L, name: String = "테스트 주최", thumbnail: String? = null) =
        Host(id = id, name = name, thumbnail = thumbnail)

    /** findOrCreateHost 를 "새 주최 생성"으로 흉내낸다. 로고 람다를 실제로 호출하므로 업로드 여부와 결과 URL 을 검증할 수 있다 */
    private fun stubHostCreation(hostService: HostService, name: String, id: Long = 2L) {
        every { hostService.findOrCreateHost(name, any()) } answers {
            Host(id = id, name = name, thumbnail = secondArg<() -> String?>().invoke())
        }
    }

    private fun createEvent(
        id: Long = 1L,
        host: Host,
        hosts: List<Host> = listOf(host),
        title: String = "테스트 행사",
        startAt: LocalDateTime = LocalDateTime.now().plusDays(7),
        endAt: LocalDateTime? = LocalDateTime.now().plusDays(8),
        recruitmentStartAt: LocalDateTime? = null,
        recruitmentEndAt: LocalDateTime? = null,
        uri: String = "https://example.com",
        thumbnail: String? = null,
        eventType: String = "CONFERENCE",
        status: EventStatus = EventStatus.RECRUITMENT_WAITING,
        statusGroup: EventStatusGroup = EventStatusGroup.ACTIVE,
    ) = Event(
        id = id, title = title, startAt = startAt, endAt = endAt,
        recruitmentStartAt = recruitmentStartAt, recruitmentEndAt = recruitmentEndAt,
        uri = uri, thumbnail = thumbnail, eventType = eventType, hosts = hosts,
        status = status, statusGroup = statusGroup,
    )

    private val bookmarkedEventIdsCache = mockk<BookmarkedEventIdsCache>()
    private val eventTypes = EventTypeFixtures.catalog()

    private fun createEventService(
        eventRepository: EventRepository,
        securityUtil: SecurityUtil,
        discordService: DiscordService,
        hostService: HostService,
        fileStorageService: FileStorageService,
        eventQueryService: EventQueryService = mockk(relaxed = true),
        eventCacheEvictService: EventCacheEvictService = mockk(relaxed = true),
        subscriptionNotificationService: SubscriptionNotificationService = mockk(relaxed = true),
        postingChangeNotificationService: PostingChangeNotificationService = mockk(relaxed = true),
    ) = EventService(
        eventRepository, securityUtil, discordService, EventHostResolver(hostService, fileStorageService), fileStorageService,
        eventQueryService, eventCacheEvictService, subscriptionNotificationService, bookmarkedEventIdsCache, mockk(relaxed = true), hostService,
        eventTypes, EventTypeResolver(eventTypes), postingChangeNotificationService,
    )

    @Nested
    @DisplayName("createEvent")
    inner class CreateEventTests {
        private lateinit var eventRepository: EventRepository
        private lateinit var securityUtil: SecurityUtil
        private lateinit var discordService: DiscordService
        private lateinit var hostService: HostService
        private lateinit var fileStorageService: FileStorageService
        private lateinit var eventService: EventService

        @BeforeEach
        fun setUp() {
            eventRepository = mockk()
            securityUtil = mockk()
            discordService = mockk()
            hostService = mockk()
            fileStorageService = mockk()
            eventService = createEventService(eventRepository, securityUtil, discordService, hostService, fileStorageService)
        }

        @Test
        @DisplayName("hostId 사용 - 기존 Host로 Event 생성")
        fun createEventWithHostId() {
            val host = createHost()
            val savedEvent = createEvent(host = host)
            val eventRequest = EventCreateRequest(
                title = "테스트 행사", startAt = savedEvent.startAt, endAt = savedEvent.endAt,
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 1L, hostName = null
            )

            every { hostService.getHost(1L) } returns host
            every { eventRepository.save(any<Event>()) } returns savedEvent

            val result = eventService.createEvent(eventRequest, null, null, true)

            verify(exactly = 1) { hostService.getHost(1L) }
            verify(exactly = 0) { discordService.sendNewEventNotification(any(), any()) }
            assertEquals(1L, result.id)
        }

        @Test
        @DisplayName("hostName 사용 - 새 Host 생성하여 Event 생성")
        fun createEventWithHostName() {
            val host = createHost(id = 2L, name = "신규 주최")
            val savedEvent = createEvent(id = 2L, host = host)
            val eventRequest = EventCreateRequest(
                title = "테스트 행사", startAt = savedEvent.startAt, endAt = savedEvent.endAt,
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = null, hostName = "신규 주최"
            )

            stubHostCreation(hostService, "신규 주최")
            every { eventRepository.save(any<Event>()) } returns savedEvent

            val result = eventService.createEvent(eventRequest, null, null, true)

            verify(exactly = 1) { hostService.findOrCreateHost("신규 주최", any()) }
            verify(exactly = 0) { fileStorageService.uploadFile(any(), any()) }
            assertEquals(2L, result.id)
        }

        @Test
        @DisplayName("hostId 의 주최가 없고 hostName 이 함께 오면 그 이름으로 주최를 찾거나 만든다")
        fun createEventFallsBackToHostNameWhenHostIdMissing() {
            val request = EventCreateRequest(
                title = "테스트 행사", startAt = LocalDateTime.now().plusDays(7), endAt = null,
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 9L, hostName = "정리된 주최"
            )
            val eventSlot = slot<Event>()

            every { hostService.findHost(9L) } returns null
            stubHostCreation(hostService, "정리된 주최")
            every { eventRepository.save(capture(eventSlot)) } returns createEvent(host = createHost())

            eventService.createEvent(request, null, null, autoApprove = true)

            assertEquals("정리된 주최", eventSlot.captured.hosts.single().name)
            verify(exactly = 0) { hostService.getHost(any()) }
        }

        @Test
        @DisplayName("hostId 의 주최가 있으면 hostName 이 함께 와도 그 주최를 쓴다")
        fun createEventPrefersExistingHostId() {
            val host = createHost(id = 1L, name = "기존 주최")
            val request = EventCreateRequest(
                title = "테스트 행사", startAt = LocalDateTime.now().plusDays(7), endAt = null,
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 1L, hostName = "다른 이름"
            )
            val eventSlot = slot<Event>()

            every { hostService.findHost(1L) } returns host
            every { eventRepository.save(capture(eventSlot)) } returns createEvent(host = host)

            eventService.createEvent(request, null, null, autoApprove = true)

            assertEquals(host, eventSlot.captured.hosts.single())
            verify(exactly = 0) { hostService.findOrCreateHost(any(), any()) }
        }

        @Test
        @DisplayName("hostId, hostName 둘 다 없으면 IllegalArgumentException")
        fun createEventWithoutHostThrowsException() {
            val eventRequest = EventCreateRequest(
                title = "테스트 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = null, hostName = null
            )

            val exception = assertThrows<IllegalArgumentException> {
                eventService.createEvent(eventRequest, null, null, true)
            }
            assertTrue(exception.message!!.contains("hosts 또는 hostId/hostName"))
        }

        @Test
        @DisplayName("autoApprove=true - status=RECRUITMENT_WAITING, statusGroup=ACTIVE")
        fun createEventApprovedTrue() {
            val host = createHost()
            val savedEvent = createEvent(host = host)
            val eventRequest = EventCreateRequest(
                title = "테스트 행사", startAt = savedEvent.startAt, endAt = savedEvent.endAt,
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 1L, hostName = null
            )
            val eventSlot = slot<Event>()

            every { hostService.getHost(1L) } returns host
            every { eventRepository.save(capture(eventSlot)) } returns savedEvent

            eventService.createEvent(eventRequest, null, null, true)

            val captured = eventSlot.captured
            assertEquals(EventStatus.RECRUITMENT_WAITING, captured.status)
            assertEquals(EventStatusGroup.ACTIVE, captured.statusGroup)
            verify(exactly = 0) { discordService.sendNewEventNotification(any(), any()) }
        }

        @Test
        @DisplayName("autoApprove=false - status=PENDING, statusGroup=PENDING, Discord 호출")
        fun createEventApprovedFalse() {
            val host = createHost()
            val savedEvent = createEvent(
                host = host,
                status = EventStatus.PENDING, statusGroup = EventStatusGroup.PENDING
            )
            val eventRequest = EventCreateRequest(
                title = "테스트 행사", startAt = savedEvent.startAt, endAt = savedEvent.endAt,
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 1L, hostName = null
            )
            val eventSlot = slot<Event>()

            every { hostService.getHost(1L) } returns host
            every { eventRepository.save(capture(eventSlot)) } returns savedEvent
            every { discordService.sendNewEventNotification(any(), any()) } returns Unit

            eventService.createEvent(eventRequest, null, null, false)

            val captured = eventSlot.captured
            assertEquals(EventStatus.PENDING, captured.status)
            assertEquals(EventStatusGroup.PENDING, captured.statusGroup)
            verify(exactly = 1) { discordService.sendNewEventNotification(any(), any()) }
        }

        @Test
        @DisplayName("eventThumbnail 있으면 uploadFile 호출")
        fun createEventWithEventThumbnail() {
            val host = createHost()
            val savedEvent = createEvent(host = host, thumbnail = "https://storage.com/event.jpg")
            val eventRequest = EventCreateRequest(
                title = "테스트 행사", startAt = savedEvent.startAt, endAt = savedEvent.endAt,
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 1L, hostName = null
            )
            val eventThumbnail = mockk<MultipartFile>()

            every { hostService.getHost(1L) } returns host
            every { fileStorageService.uploadFile(eventThumbnail, "events") } returns "https://storage.com/event.jpg"
            every { eventRepository.save(any<Event>()) } returns savedEvent

            eventService.createEvent(eventRequest, eventThumbnail, null, true)

            verify(exactly = 1) { fileStorageService.uploadFile(eventThumbnail, "events") }
        }

        @Test
        @DisplayName("eventThumbnail 없으면 uploadFile 호출 안 함")
        fun createEventWithoutEventThumbnail() {
            val host = createHost()
            val savedEvent = createEvent(host = host)
            val eventRequest = EventCreateRequest(
                title = "테스트 행사", startAt = savedEvent.startAt, endAt = savedEvent.endAt,
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 1L, hostName = null
            )

            every { hostService.getHost(1L) } returns host
            every { eventRepository.save(any<Event>()) } returns savedEvent

            eventService.createEvent(eventRequest, null, null, true)

            verify(exactly = 0) { fileStorageService.uploadFile(any(), any()) }
        }

        @Test
        @DisplayName("hostThumbnail 있으면 uploadFile 호출하여 Host 생성")
        fun createEventWithHostThumbnail() {
            val host = createHost(id = 2L, name = "신규 주최", thumbnail = "https://storage.com/host.jpg")
            val savedEvent = createEvent(host = host)
            val eventRequest = EventCreateRequest(
                title = "테스트 행사", startAt = savedEvent.startAt, endAt = savedEvent.endAt,
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = null, hostName = "신규 주최"
            )
            val hostThumbnail = mockk<MultipartFile>()
            val eventSlot = slot<Event>()

            every { fileStorageService.uploadFile(hostThumbnail, "hosts") } returns "https://storage.com/host.jpg"
            stubHostCreation(hostService, "신규 주최")
            every { eventRepository.save(capture(eventSlot)) } returns savedEvent

            eventService.createEvent(eventRequest, null, hostThumbnail, true)

            verify(exactly = 1) { fileStorageService.uploadFile(hostThumbnail, "hosts") }
            assertEquals("https://storage.com/host.jpg", eventSlot.captured.hosts.single().thumbnail)
        }
    }

    @Nested
    @DisplayName("getEvents (커서 페이지네이션)")
    inner class GetEventsTests {
        private lateinit var eventRepository: EventRepository
        private lateinit var securityUtil: SecurityUtil
        private lateinit var discordService: DiscordService
        private lateinit var hostService: HostService
        private lateinit var fileStorageService: FileStorageService
        private lateinit var eventService: EventService

        @BeforeEach
        fun setUp() {
            eventRepository = mockk()
            securityUtil = mockk()
            discordService = mockk()
            hostService = mockk()
            fileStorageService = mockk()
            // 행사 조회의 DB 부분은 EventQueryService 가 맡는다 (D-027) — 실제 객체로 두고 저장소만 목으로 바꿔 함께 검증한다
            eventService = createEventService(
                eventRepository, securityUtil, discordService, hostService, fileStorageService,
                eventQueryService = EventQueryService(eventRepository, eventTypes),
            )
        }

        @Test
        @DisplayName("hasNext=true - events.size > param.size이면 nextCursor 존재")
        fun getEventsHasNextTrue() {
            val param = EventCursorPaginationParam(field = PaginationField.VIEW_COUNT, size = 2, statusGroup = EventStatusGroup.ACTIVE)
            val host = createHost()
            val events = (1L..3L).map { i -> createEvent(id = i, host = host, title = "행사$i") }

            every { securityUtil.getCurrentUserIdOrNull() } returns null
            every { eventRepository.findEvents(param, null) } returns events

            val result = eventService.getEvents(param)

            assertTrue(result.pageInfo.hasNext)
            assertNotNull(result.pageInfo.nextCursor)
            assertEquals(2, result.content.size)
            assertEquals(1L, result.content[0].id)
            assertEquals(2L, result.content[1].id)
        }

        @Test
        @DisplayName("hasNext=false - events.size <= param.size이면 nextCursor null")
        fun getEventsHasNextFalse() {
            val param = EventCursorPaginationParam(field = PaginationField.VIEW_COUNT, size = 5, statusGroup = EventStatusGroup.ACTIVE)
            val host = createHost()
            val events = listOf(createEvent(id = 1L, host = host))

            every { securityUtil.getCurrentUserIdOrNull() } returns null
            every { eventRepository.findEvents(param, null) } returns events

            val result = eventService.getEvents(param)

            assertFalse(result.pageInfo.hasNext)
            assertNull(result.pageInfo.nextCursor)
            assertEquals(1, result.content.size)
        }

        @Test
        @DisplayName("currentUserId != null && actualEvents.isNotEmpty() - 북마크 정보 포함")
        fun getEventsWithBookmark() {
            val param = EventCursorPaginationParam(field = PaginationField.VIEW_COUNT, size = 10, statusGroup = EventStatusGroup.ACTIVE)
            val host = createHost()
            val events = listOf(
                createEvent(id = 1L, host = host, title = "행사1"),
                createEvent(id = 2L, host = host, title = "행사2"),
            )

            every { securityUtil.getCurrentUserIdOrNull() } returns 100L
            every { eventRepository.findEvents(param, 100L) } returns events
            every { bookmarkedEventIdsCache.get(100L) } returns setOf(1L)

            val result = eventService.getEvents(param)

            assertEquals(2, result.content.size)
            assertTrue(result.content[0].isBookmarked)
            assertFalse(result.content[1].isBookmarked)
        }

        @Test
        @DisplayName("currentUserId == null - 북마크 정보 없이 반환")
        fun getEventsWithoutBookmark() {
            val param = EventCursorPaginationParam(field = PaginationField.VIEW_COUNT, size = 10, statusGroup = EventStatusGroup.ACTIVE)
            val host = createHost()
            val events = listOf(createEvent(id = 1L, host = host))

            every { securityUtil.getCurrentUserIdOrNull() } returns null
            every { eventRepository.findEvents(param, null) } returns events

            val result = eventService.getEvents(param)

            assertEquals(1, result.content.size)
            assertFalse(result.content[0].isBookmarked)
            verify(exactly = 0) { bookmarkedEventIdsCache.get(any()) }
        }

        @Test
        @DisplayName("currentUserId != null && actualEvents.isEmpty() - 북마크 조회 안 함")
        fun getEventsEmptyList() {
            val param = EventCursorPaginationParam(field = PaginationField.VIEW_COUNT, size = 10, statusGroup = EventStatusGroup.ACTIVE)

            every { securityUtil.getCurrentUserIdOrNull() } returns 100L
            every { eventRepository.findEvents(param, 100L) } returns emptyList()

            val result = eventService.getEvents(param)

            assertEquals(0, result.content.size)
            verify(exactly = 0) { bookmarkedEventIdsCache.get(any()) }
        }
    }

    @Nested
    @DisplayName("getEventDetail")
    inner class GetEventDetailTests {
        private lateinit var eventRepository: EventRepository
        private lateinit var securityUtil: SecurityUtil
        private lateinit var discordService: DiscordService
        private lateinit var hostService: HostService
        private lateinit var fileStorageService: FileStorageService
        private lateinit var eventService: EventService

        @BeforeEach
        fun setUp() {
            eventRepository = mockk()
            securityUtil = mockk()
            discordService = mockk()
            hostService = mockk()
            fileStorageService = mockk()
            // 행사 조회의 DB 부분은 EventQueryService 가 맡는다 (D-027) — 실제 객체로 두고 저장소만 목으로 바꿔 함께 검증한다
            eventService = createEventService(
                eventRepository, securityUtil, discordService, hostService, fileStorageService,
                eventQueryService = EventQueryService(eventRepository, eventTypes),
            )
        }

        @Test
        @DisplayName("로그인 상태 - 북마크 정보 포함")
        fun getEventDetailWithBookmark() {
            val host = createHost()
            val event = createEvent(id = 1L, host = host)

            every { eventRepository.findWithHostById(1L) } returns event
            every { securityUtil.getCurrentUserIdOrNull() } returns 100L
            every { bookmarkedEventIdsCache.get(100L) } returns setOf(1L)

            val result = eventService.getEventDetail(1L)

            assertTrue(result.isBookmarked)
            assertEquals(1L, result.id)
        }

        @Test
        @DisplayName("비로그인 상태 - isBookmarked=false")
        fun getEventDetailWithoutBookmark() {
            val host = createHost()
            val event = createEvent(id = 1L, host = host)

            every { eventRepository.findWithHostById(1L) } returns event
            every { securityUtil.getCurrentUserIdOrNull() } returns null

            val result = eventService.getEventDetail(1L)

            assertFalse(result.isBookmarked)
            verify(exactly = 0) { bookmarkedEventIdsCache.get(any()) }
        }
    }

    @Nested
    @DisplayName("updateEvent")
    inner class UpdateEventTests {
        private lateinit var eventRepository: EventRepository
        private lateinit var securityUtil: SecurityUtil
        private lateinit var discordService: DiscordService
        private lateinit var hostService: HostService
        private lateinit var fileStorageService: FileStorageService
        private lateinit var eventService: EventService

        @BeforeEach
        fun setUp() {
            eventRepository = mockk()
            securityUtil = mockk()
            discordService = mockk()
            hostService = mockk()
            fileStorageService = mockk()
            eventService = createEventService(eventRepository, securityUtil, discordService, hostService, fileStorageService)
            every { hostService.deleteHostsWithoutEvents(any()) } returns 0
        }

        @Test
        @DisplayName("deleteEventThumbnail=true - 기존 썸네일 삭제")
        fun updateEventDeleteThumbnail() {
            val host = createHost()
            val event = createEvent(host = host, thumbnail = "https://storage.com/old.jpg")
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 1L, deleteEventThumbnail = true
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)
            every { fileStorageService.deleteFile("https://storage.com/old.jpg") } returns true
            every { hostService.getHost(1L) } returns host
            every { eventRepository.save(event) } returns event

            eventService.updateEvent(1L, updateRequest, null, null)

            verify(exactly = 1) { fileStorageService.deleteFile("https://storage.com/old.jpg") }
            assertNull(event.thumbnail, "썸네일이 null로 설정되어야 합니다")
        }

        @Test
        @DisplayName("eventThumbnail != null - 기존 삭제 후 새거 업로드")
        fun updateEventWithNewThumbnail() {
            val host = createHost()
            val event = createEvent(host = host, thumbnail = "https://storage.com/old.jpg")
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 1L, deleteEventThumbnail = false
            )
            val newThumbnail = mockk<MultipartFile>()

            every { eventRepository.findById(1L) } returns Optional.of(event)
            every { fileStorageService.deleteFile("https://storage.com/old.jpg") } returns true
            every { fileStorageService.uploadFile(newThumbnail, "events") } returns "https://storage.com/new.jpg"
            every { hostService.getHost(1L) } returns host
            every { eventRepository.save(event) } returns event

            eventService.updateEvent(1L, updateRequest, newThumbnail, null)

            verify(exactly = 1) { fileStorageService.deleteFile("https://storage.com/old.jpg") }
            verify(exactly = 1) { fileStorageService.uploadFile(newThumbnail, "events") }
        }

        @Test
        @DisplayName("썸네일 변경 없음 - 기존 유지")
        fun updateEventKeepThumbnail() {
            val host = createHost()
            val event = createEvent(host = host, thumbnail = "https://storage.com/old.jpg")
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 1L, deleteEventThumbnail = false
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)
            every { hostService.getHost(1L) } returns host
            every { eventRepository.save(event) } returns event

            eventService.updateEvent(1L, updateRequest, null, null)

            verify(exactly = 0) { fileStorageService.deleteFile(any()) }
            verify(exactly = 0) { fileStorageService.uploadFile(any(), any()) }
        }

        @Test
        @DisplayName("hostId 있음 - 기존 Host 사용")
        fun updateEventWithHostId() {
            val newHost = createHost(id = 2L, name = "변경된 주최")
            val event = createEvent(host = createHost())
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = 2L, hostName = null
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)
            every { hostService.getHost(2L) } returns newHost
            every { eventRepository.save(event) } returns event

            eventService.updateEvent(1L, updateRequest, null, null)

            verify(exactly = 1) { hostService.getHost(2L) }
            verify(exactly = 0) { hostService.findOrCreateHost(any(), any()) }
            assertEquals(listOf(newHost), event.hosts)
        }

        @Test
        @DisplayName("hostName + deleteHostThumbnail=true - 썸네일 null로 Host 생성")
        fun updateEventWithHostNameDeleteThumbnail() {
            val event = createEvent(host = createHost(thumbnail = "https://storage.com/oldhost.jpg"))
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = null, hostName = "신규 주최", deleteHostThumbnail = true
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)
            stubHostCreation(hostService, "신규 주최")
            every { eventRepository.save(event) } returns event

            eventService.updateEvent(1L, updateRequest, null, mockk<MultipartFile>())

            verify(exactly = 1) { hostService.findOrCreateHost("신규 주최", any()) }
            verify(exactly = 0) { fileStorageService.uploadFile(any(), any()) }
            assertNull(event.hosts.single().thumbnail)
        }

        @Test
        @DisplayName("hostName + hostThumbnail - 새 썸네일로 Host 생성")
        fun updateEventWithHostThumbnail() {
            val event = createEvent(host = createHost())
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = null, hostName = "신규 주최"
            )
            val hostThumbnail = mockk<MultipartFile>()

            every { eventRepository.findById(1L) } returns Optional.of(event)
            every { fileStorageService.uploadFile(hostThumbnail, "hosts") } returns "https://storage.com/newhost.jpg"
            stubHostCreation(hostService, "신규 주최")
            every { eventRepository.save(event) } returns event

            eventService.updateEvent(1L, updateRequest, null, hostThumbnail)

            verify(exactly = 1) { fileStorageService.uploadFile(hostThumbnail, "hosts") }
            assertEquals("https://storage.com/newhost.jpg", event.hosts.single().thumbnail)
        }

        @Test
        @DisplayName("hostName + 썸네일 변경 없음 - 기존 Host 썸네일 유지")
        fun updateEventKeepHostThumbnail() {
            val oldHost = createHost(thumbnail = "https://storage.com/oldhost.jpg")
            val event = createEvent(host = oldHost)
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = null, hostName = "신규 주최", deleteHostThumbnail = false
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)
            stubHostCreation(hostService, "신규 주최")
            every { eventRepository.save(event) } returns event

            eventService.updateEvent(1L, updateRequest, null, null)

            verify(exactly = 1) { hostService.findOrCreateHost("신규 주최", any()) }
            assertEquals("https://storage.com/oldhost.jpg", event.hosts.single().thumbnail)
        }

        @Test
        @DisplayName("hosts - 여러 주최로 교체하고 순서를 유지한다")
        fun updateEventWithMultipleHosts() {
            val hostA = createHost(id = 1L, name = "주최A")
            val hostB = createHost(id = 2L, name = "주최B")
            val event = createEvent(host = hostA)
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hosts = listOf(EventHostRequest(hostId = 2L), EventHostRequest(hostId = 1L))
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)
            every { hostService.getHost(1L) } returns hostA
            every { hostService.getHost(2L) } returns hostB
            every { eventRepository.save(event) } returns event

            val result = eventService.updateEvent(1L, updateRequest, null, null)

            assertEquals(listOf(hostB, hostA), event.hosts)
            assertEquals(listOf(2L, 1L), result.hosts.map { it.id })
            assertEquals(2L, result.host.id)
        }

        @Test
        @DisplayName("hosts - 빠진 주최만 정리 대상으로 넘긴다")
        fun updateEventPassesRemovedHostsToCleanup() {
            val hostA = createHost(id = 1L, name = "주최A")
            val hostB = createHost(id = 2L, name = "주최B")
            val event = createEvent(host = hostA)
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hosts = listOf(EventHostRequest(hostId = 2L))
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)
            every { hostService.getHost(2L) } returns hostB
            every { eventRepository.save(event) } returns event

            eventService.updateEvent(1L, updateRequest, null, null)

            verify(exactly = 1) { hostService.deleteHostsWithoutEvents(listOf(1L)) }
        }

        @Test
        @DisplayName("hosts - 주최를 모두 남기면 정리할 주최가 없다")
        fun updateEventKeepingHostsPassesNothingToCleanup() {
            val hostA = createHost(id = 1L, name = "주최A")
            val hostB = createHost(id = 2L, name = "주최B")
            val event = createEvent(host = hostA)
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hosts = listOf(EventHostRequest(hostId = 2L), EventHostRequest(hostId = 1L))
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)
            every { hostService.getHost(1L) } returns hostA
            every { hostService.getHost(2L) } returns hostB
            every { eventRepository.save(event) } returns event

            eventService.updateEvent(1L, updateRequest, null, null)

            verify(exactly = 1) { hostService.deleteHostsWithoutEvents(emptyList()) }
        }

        @Test
        @DisplayName("hosts 와 deleteHostThumbnail 을 함께 쓰면 IllegalArgumentException")
        fun updateEventWithHostsAndDeleteHostThumbnailThrowsException() {
            val event = createEvent(host = createHost())
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hosts = listOf(EventHostRequest(hostId = 1L)), deleteHostThumbnail = true
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)

            val exception = assertThrows<IllegalArgumentException> {
                eventService.updateEvent(1L, updateRequest, null, null)
            }
            assertTrue(exception.message!!.contains("deleteHostThumbnail"))
        }

        @Test
        @DisplayName("hostId, hostName 둘 다 없으면 IllegalArgumentException")
        fun updateEventWithoutHostThrowsException() {
            val event = createEvent(host = createHost())
            val updateRequest = EventUpdateRequest(
                title = "수정된 행사", startAt = LocalDateTime.now().plusDays(7),
                endAt = LocalDateTime.now().plusDays(8),
                recruitmentStartAt = null, recruitmentEndAt = null,
                uri = "https://example.com", eventType = "CONFERENCE",
                hostId = null, hostName = null
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)

            val exception = assertThrows<IllegalArgumentException> {
                eventService.updateEvent(1L, updateRequest, null, null)
            }
            assertTrue(exception.message!!.contains("hosts 또는 hostId/hostName"))
        }
    }

    @Nested
    @DisplayName("deleteEvents")
    inner class DeleteEventsTests {
        private lateinit var eventRepository: EventRepository
        private lateinit var securityUtil: SecurityUtil
        private lateinit var discordService: DiscordService
        private lateinit var hostService: HostService
        private lateinit var fileStorageService: FileStorageService
        private lateinit var eventService: EventService

        @BeforeEach
        fun setUp() {
            eventRepository = mockk()
            securityUtil = mockk()
            discordService = mockk()
            hostService = mockk()
            fileStorageService = mockk()
            eventService = createEventService(eventRepository, securityUtil, discordService, hostService, fileStorageService)
            every { eventRepository.findHostIdsByEventIds(any()) } returns emptyList()
            every { hostService.deleteHostsWithoutEvents(any()) } returns 0
        }

        @Test
        @DisplayName("썸네일 있는 이벤트들 - deleteFile 호출 후 deleteAllById")
        fun deleteEventsWithThumbnails() {
            val eventIds = listOf(1L, 2L, 3L)
            val host = createHost()
            val eventsWithThumbnails = listOf(
                createEvent(id = 1L, host = host, thumbnail = "https://storage.com/1.jpg"),
                createEvent(id = 2L, host = host, thumbnail = "https://storage.com/2.jpg"),
            )

            every { eventRepository.findAllByIdInAndThumbnailNotNull(eventIds) } returns eventsWithThumbnails
            every { fileStorageService.deleteFile(any()) } returns true
            every { eventRepository.deleteAllById(eventIds) } returns Unit

            eventService.deleteEvents(eventIds)

            verify(exactly = 1) { fileStorageService.deleteFile("https://storage.com/1.jpg") }
            verify(exactly = 1) { fileStorageService.deleteFile("https://storage.com/2.jpg") }
            verify(exactly = 1) { eventRepository.deleteAllById(eventIds) }
        }

        @Test
        @DisplayName("썸네일 없는 이벤트들 - deleteFile 호출 안 함")
        fun deleteEventsWithoutThumbnails() {
            val eventIds = listOf(1L, 2L)

            every { eventRepository.findAllByIdInAndThumbnailNotNull(eventIds) } returns emptyList()
            every { eventRepository.deleteAllById(eventIds) } returns Unit

            eventService.deleteEvents(eventIds)

            verify(exactly = 0) { fileStorageService.deleteFile(any()) }
            verify(exactly = 1) { eventRepository.deleteAllById(eventIds) }
        }

        @Test
        @DisplayName("행사를 지운 뒤 그 행사들의 주최를 정리 대상으로 넘긴다")
        fun deleteEventsPassesHostsToCleanup() {
            val eventIds = listOf(1L, 2L)

            every { eventRepository.findHostIdsByEventIds(eventIds) } returns listOf(10L, 20L)
            every { eventRepository.findAllByIdInAndThumbnailNotNull(eventIds) } returns emptyList()
            every { eventRepository.deleteAllById(eventIds) } returns Unit

            eventService.deleteEvents(eventIds)

            verifyOrder {
                eventRepository.deleteAllById(eventIds)
                hostService.deleteHostsWithoutEvents(listOf(10L, 20L))
            }
        }
    }

    @Nested
    @DisplayName("updateStatus")
    inner class UpdateStatusTests {
        private lateinit var eventRepository: EventRepository
        private lateinit var securityUtil: SecurityUtil
        private lateinit var discordService: DiscordService
        private lateinit var hostService: HostService
        private lateinit var fileStorageService: FileStorageService
        private lateinit var eventService: EventService

        @BeforeEach
        fun setUp() {
            eventRepository = mockk()
            securityUtil = mockk()
            discordService = mockk()
            hostService = mockk()
            fileStorageService = mockk()
            eventService = createEventService(eventRepository, securityUtil, discordService, hostService, fileStorageService)
        }

        @Test
        @DisplayName("승인 처리 - status 변경 및 updateStatus 호출")
        fun updateStatusSuccess() {
            val host = createHost()
            val event = createEvent(
                host = host,
                status = EventStatus.PENDING, statusGroup = EventStatusGroup.PENDING,
                recruitmentStartAt = LocalDateTime.now().plusDays(1),
            )

            every { eventRepository.findById(1L) } returns Optional.of(event)

            eventService.updateStatus(1L)

            assertEquals(EventStatus.RECRUITMENT_WAITING, event.status)
            assertEquals(EventStatusGroup.ACTIVE, event.statusGroup)
        }
    }

    @Nested
    @DisplayName("getEvents4Calendar")
    inner class GetEvents4CalendarTests {
        private lateinit var eventRepository: EventRepository
        private lateinit var securityUtil: SecurityUtil
        private lateinit var eventService: EventService

        private val february = YearMonth.of(2026, 2)
        private val host = createHost()
        private val events = listOf(
            createEvent(id = 1L, host = host, startAt = LocalDateTime.of(2026, 2, 15, 9, 0), eventType = "CONFERENCE"),
            createEvent(id = 2L, host = host, startAt = LocalDateTime.of(2026, 2, 20, 10, 0), eventType = "SEMINAR"),
        )

        @BeforeEach
        fun setUp() {
            eventRepository = mockk()
            securityUtil = mockk()
            eventService = createEventService(
                eventRepository, securityUtil, mockk(), mockk(), mockk(),
                eventQueryService = EventQueryService(eventRepository, eventTypes),
            )
        }

        @Test
        @DisplayName("북마크 달력(기본값) - 그 달 행사 중 북마크 ID 캐시에 있는 행사만 남기고 isBookmarked=true")
        fun bookmarkedCalendar() {
            every { securityUtil.getCurrentUserIdOrNull() } returns 100L
            every { eventRepository.findCalendarEvents(february) } returns events
            every { bookmarkedEventIdsCache.get(100L) } returns setOf(2L, 999L)

            val result = eventService.getEvents4Calendar(Event4CalendarRequest(month = 2, year = 2026))

            assertEquals(listOf(2L), result.map { it.id })
            assertTrue(result.all { it.isBookmarked })
        }

        @Test
        @DisplayName("특정 EventType으로 필터링 - 그 달 행사 전체를 한 번 읽고 유형은 메모리에서 거른다")
        fun bookmarkedCalendarWithType() {
            every { securityUtil.getCurrentUserIdOrNull() } returns 100L
            every { eventRepository.findCalendarEvents(february) } returns events
            every { bookmarkedEventIdsCache.get(100L) } returns setOf(1L, 2L)

            val result = eventService.getEvents4Calendar(Event4CalendarRequest(month = 2, year = 2026, type = "CONFERENCE"))

            assertEquals(listOf(1L), result.map { it.id })
            assertTrue(result[0].isBookmarked)
            verify(exactly = 1) { eventRepository.findCalendarEvents(february) }
        }

        @Test
        @DisplayName("북마크 달력을 비로그인으로 요청하면 조회 없이 인증 예외(401)")
        fun bookmarkedCalendarWithoutLogin() {
            every { securityUtil.getCurrentUserIdOrNull() } returns null

            assertThrows<AuthenticationCredentialsNotFoundException> {
                eventService.getEvents4Calendar(Event4CalendarRequest(month = 2, year = 2026))
            }
            verify(exactly = 0) { eventRepository.findCalendarEvents(any()) }
        }

        @Test
        @DisplayName("전체 달력 - 로그인하면 북마크 ID 캐시로 isBookmarked 를 채운다")
        fun allEventsCalendarWithLogin() {
            every { securityUtil.getCurrentUserIdOrNull() } returns 100L
            every { eventRepository.findCalendarEvents(february) } returns events
            every { bookmarkedEventIdsCache.get(100L) } returns setOf(2L)

            val result = eventService.getEvents4Calendar(Event4CalendarRequest(month = 2, year = 2026, bookmarked = false))

            assertEquals(listOf(1L, 2L), result.map { it.id })
            assertEquals(listOf(false, true), result.map { it.isBookmarked })
        }

        @Test
        @DisplayName("전체 달력 - 비로그인이면 캐시를 보지 않고 isBookmarked=false")
        fun allEventsCalendarWithoutLogin() {
            every { securityUtil.getCurrentUserIdOrNull() } returns null
            every { eventRepository.findCalendarEvents(february) } returns events

            val result = eventService.getEvents4Calendar(Event4CalendarRequest(month = 2, year = 2026, bookmarked = false))

            assertTrue(result.none { it.isBookmarked })
            verify(exactly = 0) { bookmarkedEventIdsCache.get(any()) }
        }
    }

    @Nested
    @DisplayName("countActiveEvents")
    inner class CountActiveEventsTests {
        private lateinit var eventRepository: EventRepository
        private lateinit var securityUtil: SecurityUtil
        private lateinit var discordService: DiscordService
        private lateinit var hostService: HostService
        private lateinit var fileStorageService: FileStorageService
        private lateinit var eventService: EventService

        @BeforeEach
        fun setUp() {
            eventRepository = mockk()
            securityUtil = mockk()
            discordService = mockk()
            hostService = mockk()
            fileStorageService = mockk()
            eventService = createEventService(eventRepository, securityUtil, discordService, hostService, fileStorageService)
        }

        @Test
        @DisplayName("eventRepository.countActiveEvents() 위임 확인")
        fun countActiveEventsSuccess() {
            every { eventRepository.countActiveEvents() } returns 42L

            val result = eventService.countActiveEvents()

            assertEquals(42L, result)
            verify(exactly = 1) { eventRepository.countActiveEvents() }
        }
    }
}
