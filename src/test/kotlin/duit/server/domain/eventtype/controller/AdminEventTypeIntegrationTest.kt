package duit.server.domain.eventtype.controller

import duit.server.domain.admin.repository.AdminRepository
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.repository.EventRepository
import duit.server.domain.eventtype.repository.EventTypeRepository
import duit.server.domain.eventtype.service.EventTypeCatalog
import duit.server.domain.host.entity.Host
import duit.server.domain.host.repository.HostRepository
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.user.entity.User
import duit.server.domain.user.repository.UserRepository
import duit.server.support.IntegrationTestSupport
import duit.server.support.TestEventTypeSeeder
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * 행사 유형 관리 API 와 옛·새 클라이언트 호환.
 *
 * 유형 목록(EventTypeCatalog)은 커밋된 행만 읽고 커밋 뒤에 갱신되므로 테스트 트랜잭션 없이(NOT_SUPPORTED) 돌린다.
 * 끝나면 만든 행을 지우고 기본 유형 11개를 V18 의 값으로 되돌린다
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("행사 유형 관리 API")
class AdminEventTypeIntegrationTest : IntegrationTestSupport() {

    @Autowired private lateinit var transactionTemplate: TransactionTemplate
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate
    @Autowired private lateinit var catalog: EventTypeCatalog
    @Autowired private lateinit var eventTypeRepository: EventTypeRepository
    @Autowired private lateinit var eventRepository: EventRepository
    @Autowired private lateinit var subscriptionRepository: SubscriptionRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var adminRepository: AdminRepository
    @Autowired private lateinit var hostRepository: HostRepository

    private val apiKey = "Bearer test-service-key"
    private lateinit var adminUser: User
    private lateinit var member: User
    private lateinit var host: Host
    private val createdEventIds = mutableListOf<Long>()

    @BeforeEach
    fun setUpCommittedFixtures() {
        transactionTemplate.executeWithoutResult {
            adminUser = userRepository.save(TestFixtures.user(nickname = "유형관리자", providerId = "event-type-admin", email = null))
            adminRepository.save(TestFixtures.admin(user = adminUser, adminId = "event-type-admin"))
            member = userRepository.save(TestFixtures.user(nickname = "유형구독자", providerId = "event-type-member", email = null))
            host = hostRepository.save(TestFixtures.host(name = "유형테스트 주최"))
        }
    }

    @AfterEach
    fun restore() {
        transactionTemplate.executeWithoutResult {
            eventRepository.deleteAllById(createdEventIds)
            subscriptionRepository.deleteAll(subscriptionRepository.findAll().filter { it.user.id == member.id })
            hostRepository.deleteById(host.id!!)
            adminRepository.deleteAll(adminRepository.findAll().filter { it.user.id == adminUser.id })
            userRepository.deleteAllById(listOf(adminUser.id!!, member.id!!))
            jdbcTemplate.update("DELETE FROM event_types")
            jdbcTemplate.execute(TestEventTypeSeeder.builtInInsert)
        }
        catalog.invalidate()
    }

    private fun createType(
        code: String = "INTERNSHIP",
        name: String = "인턴십·수련",
        legacyCode: String? = "TRAINING",
        auth: String = apiKey,
    ): ResultActions = mockMvc.perform(
        post("/api/v1/admin/event-types")
            .header(HttpHeaders.AUTHORIZATION, auth)
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                objectMapper.writeValueAsString(
                    mapOf("code" to code, "name" to name, "description" to "학생·신규 간호사가 기관에서 실무를 경험하는 프로그램", "legacyCode" to legacyCode),
                ),
            ),
    )

    private fun patchType(code: String, body: Map<String, Any?>): ResultActions = mockMvc.perform(
        patch("/api/v1/admin/event-types/$code")
            .header(HttpHeaders.AUTHORIZATION, apiKey)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)),
    )

    private fun deleteType(code: String): ResultActions =
        mockMvc.perform(delete("/api/v1/admin/event-types/$code").header(HttpHeaders.AUTHORIZATION, apiKey))

    private fun publicCodes(): List<String> =
        objectMapper.readTree(mockMvc.perform(get("/api/v1/event-types")).andReturn().response.contentAsString).map { it["code"].asText() }

    /** 관리자 제보로 만든 행사 (바로 공개) */
    private fun createEvent(typeFields: Map<String, String>, title: String = "유형 테스트 행사"): Long {
        val data = mapOf(
            "title" to title,
            "startAt" to "2027-03-02T09:00:00",
            "endAt" to "2027-03-02T18:00:00",
            "uri" to "https://example.com/event-type-test",
            "hostId" to host.id!!,
        ) + typeFields
        val response = mockMvc.perform(
            multipart("/api/v1/events/admin")
                .file(MockMultipartFile("data", "", "application/json", objectMapper.writeValueAsBytes(data)))
                .header(HttpHeaders.AUTHORIZATION, apiKey),
        ).andExpect(status().isCreated).andReturn().response.contentAsString
        return objectMapper.readTree(response)["id"].asLong().also(createdEventIds::add)
    }

    private fun updateEvent(eventId: Long, typeFields: Map<String, String>): ResultActions {
        val data = mapOf(
            "title" to "유형 테스트 행사 (수정)",
            "startAt" to "2027-03-02T09:00:00",
            "endAt" to "2027-03-02T18:00:00",
            "uri" to "https://example.com/event-type-test",
            "hostId" to host.id!!,
        ) + typeFields
        return mockMvc.perform(
            multipart("/api/v1/events/$eventId")
                .file(MockMultipartFile("data", "", "application/json", objectMapper.writeValueAsBytes(data)))
                .with { it.method = "PUT"; it }
                .header(HttpHeaders.AUTHORIZATION, apiKey),
        )
    }

    private fun storedType(eventId: Long): String = transactionTemplate.execute { eventRepository.findById(eventId).get().eventType }!!

    @Nested
    @DisplayName("권한")
    inner class Access {

        @Test
        fun `로그인하지 않으면 401, 일반 사용자는 403 이다`() {
            mockMvc.perform(get("/api/v1/admin/event-types")).andExpect(status().isUnauthorized)
            mockMvc.perform(get("/api/v1/admin/event-types").header(HttpHeaders.AUTHORIZATION, authHeader(member.id!!)))
                .andExpect(status().isForbidden)
            createType(auth = authHeader(member.id!!)).andExpect(status().isForbidden)
            assertThat(publicCodes()).doesNotContain("INTERNSHIP")
        }

        @Test
        fun `관리자와 API 키는 목록을 사용 수와 함께 본다`() {
            transactionTemplate.executeWithoutResult {
                subscriptionRepository.save(Subscription(user = member, type = SubscriptionType.EVENT_TYPE, eventType = "SEMINAR"))
            }
            createEvent(mapOf("eventTypeCode" to "SEMINAR"))

            mockMvc.perform(get("/api/v1/admin/event-types").header(HttpHeaders.AUTHORIZATION, adminAuthHeader(adminUser.id!!)))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.length()").value(11))
            mockMvc.perform(get("/api/v1/admin/event-types").header(HttpHeaders.AUTHORIZATION, apiKey))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$[?(@.code == 'SEMINAR')].eventCount").value(1))
                .andExpect(jsonPath("$[?(@.code == 'SEMINAR')].subscriptionCount").value(1))
                .andExpect(jsonPath("$[?(@.code == 'SEMINAR')].deletable").value(false))
                .andExpect(jsonPath("$[?(@.code == 'SEMINAR')].builtIn").value(true))
                .andExpect(jsonPath("$[?(@.code == 'WEBINAR')].deletable").value(true))
                .andExpect(jsonPath("$[?(@.code == 'ETC')].deletable").value(false))
        }
    }

    @Nested
    @DisplayName("추가")
    inner class Create {

        @Test
        fun `기타 바로 앞에 추가되고, 공개 목록에 바로 보인다`() {
            val etagBefore = mockMvc.perform(get("/api/v1/event-types")).andReturn().response.getHeader(HttpHeaders.ETAG)

            createType(auth = adminAuthHeader(adminUser.id!!))
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$.code").value("INTERNSHIP"))
                .andExpect(jsonPath("$.legacyCode").value("TRAINING"))
                .andExpect(jsonPath("$.displayOrder").value(110))
                .andExpect(jsonPath("$.builtIn").value(false))
                .andExpect(jsonPath("$.deletable").value(true))

            assertThat(publicCodes()).endsWith("SUPPORTERS", "INTERNSHIP", "ETC")
            mockMvc.perform(get("/api/v1/event-types"))
                .andExpect(jsonPath("$[10].name").value("인턴십·수련"))
                .andExpect(jsonPath("$[11].displayOrder").value(120))
            val etagAfter = mockMvc.perform(get("/api/v1/event-types")).andReturn().response.getHeader(HttpHeaders.ETAG)
            assertThat(etagAfter).isNotEqualTo(etagBefore)
            mockMvc.perform(get("/api/v1/event-types").header(HttpHeaders.IF_NONE_MATCH, etagBefore!!)).andExpect(status().isOk)
        }

        @Test
        fun `대체 유형을 정하지 않으면 기타다`() {
            createType(code = "MENTORING", name = "멘토링", legacyCode = null)
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$.legacyCode").value("ETC"))
        }

        @Test
        fun `코드·이름이 이미 있으면 409 다 (이름은 공백·대소문자·보이지 않는 문자 무시)`() {
            createType().andExpect(status().isCreated)

            createType(name = "다른 이름").andExpect(status().isConflict)
            createType(code = "SEMINAR", name = "세미나2").andExpect(status().isConflict)
            createType(code = "INTERN2", name = " 인턴십·수련 ").andExpect(status().isConflict)
            createType(code = "INTERN3", name = "인턴십 · 수련").andExpect(status().isConflict)
            createType(code = "INTERN4", name = "인턴십\u200B·수련").andExpect(status().isConflict)
            createType(code = "WEB_X", name = "웨비나").andExpect(status().isConflict)
            createType(code = "SUPPORTERS_X", name = "서 포 터 즈").andExpect(status().isConflict)
        }

        @Test
        fun `이름·설명은 보이지 않는 문자를 빼고 공백을 한 칸으로, 전각 문자는 반각으로 저장한다`() {
            createType(code = "AI_CLASS", name = "  ＡＩ\u200B   교육  ")
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$.name").value("AI 교육"))

            mockMvc.perform(get("/api/v1/event-types")).andExpect(jsonPath("$[?(@.code == 'AI_CLASS')].name").value("AI 교육"))
        }

        @Test
        fun `잘못된 코드나 대체 유형은 400 이다`() {
            createType(code = "intern").andExpect(status().isBadRequest)
            createType(code = "1ST").andExpect(status().isBadRequest)
            createType(code = "A".repeat(31)).andExpect(status().isBadRequest)
            createType(legacyCode = "INTERNSHIP").andExpect(status().isBadRequest)
            // 기본 유형이 아닌 대체 유형은 지워진 기본 유형(409)이 아니라 잘못된 값이다
            createType(legacyCode = "FOO").andExpect(status().isBadRequest)
            createType(name = " ").andExpect(status().isBadRequest)
            createType(name = "가".repeat(31)).andExpect(status().isBadRequest)
            assertThat(publicCodes()).hasSize(11)
        }
    }

    @Nested
    @DisplayName("수정")
    inner class Update {

        @Test
        fun `이름을 바꾸면 행사 응답의 유형 이름도 바로 바뀐다`() {
            createType().andExpect(status().isCreated)
            val eventId = createEvent(mapOf("eventTypeCode" to "INTERNSHIP"))
            mockMvc.perform(get("/api/v2/events")).andExpect(jsonPath("$.content[?(@.id == $eventId)].eventTypeName").value("인턴십·수련"))

            patchType("INTERNSHIP", mapOf("name" to "인턴십")).andExpect(status().isOk).andExpect(jsonPath("$.name").value("인턴십"))

            mockMvc.perform(get("/api/v2/events")).andExpect(jsonPath("$.content[?(@.id == $eventId)].eventTypeName").value("인턴십"))
            mockMvc.perform(get("/api/v2/events/$eventId")).andExpect(jsonPath("$.eventTypeName").value("인턴십"))
        }

        @Test
        fun `새 유형의 대체 유형을 바꾸면 옛 앱이 받는 eventType 이 바뀐다`() {
            createType().andExpect(status().isCreated)
            val eventId = createEvent(mapOf("eventTypeCode" to "INTERNSHIP"))
            mockMvc.perform(get("/api/v2/events")).andExpect(jsonPath("$.content[?(@.id == $eventId)].eventType").value("TRAINING"))

            patchType("INTERNSHIP", mapOf("legacyCode" to "EDUCATION"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.legacyCode").value("EDUCATION"))
                .andExpect(jsonPath("$.eventCount").value(1))

            mockMvc.perform(get("/api/v2/events")).andExpect(jsonPath("$.content[?(@.id == $eventId)].eventType").value("EDUCATION"))
        }

        @Test
        fun `기본 유형의 대체 유형은 바꿀 수 없고, 설명은 바꿀 수 있다`() {
            patchType("SEMINAR", mapOf("legacyCode" to "WEBINAR")).andExpect(status().isBadRequest)
            patchType("SEMINAR", mapOf("legacyCode" to "FOO")).andExpect(status().isBadRequest)
            patchType("SEMINAR", mapOf("description" to "  짧은 강연  "))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.description").value("짧은 강연"))
            mockMvc.perform(get("/api/v1/event-types")).andExpect(jsonPath("$[1].description").value("짧은 강연"))
        }

        @Test
        fun `바꿀 값이 없으면 400, 없는 유형은 404, 겹치는 이름은 409 다`() {
            patchType("SEMINAR", emptyMap()).andExpect(status().isBadRequest)
            patchType("NOPE", mapOf("name" to "없음")).andExpect(status().isNotFound)
            patchType("SEMINAR", mapOf("name" to "웨비나")).andExpect(status().isConflict)
            patchType("SEMINAR", mapOf("name" to "세미나")).andExpect(status().isOk)
        }
    }

    @Nested
    @DisplayName("순서 변경")
    inner class Reorder {

        private fun reorder(codes: List<String>): ResultActions = mockMvc.perform(
            put("/api/v1/admin/event-types/order")
                .header(HttpHeaders.AUTHORIZATION, apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("codes" to codes))),
        )

        @Test
        fun `보낸 순서대로 10씩 띄워 매기고 공개 목록에 바로 반영한다`() {
            val reversed = publicCodes().reversed()

            reorder(reversed).andExpect(status().isOk).andExpect(jsonPath("$[0].code").value("ETC")).andExpect(jsonPath("$[0].displayOrder").value(10))

            assertThat(publicCodes()).isEqualTo(reversed)
        }

        @Test
        fun `그사이 목록이 바뀌어 코드가 다르면 409 다`() {
            val codes = publicCodes()
            createType().andExpect(status().isCreated)

            reorder(codes).andExpect(status().isConflict)
        }

        @Test
        fun `같은 코드가 두 번 들어 있으면 400 이다`() {
            val codes = publicCodes()

            reorder(codes + codes.first()).andExpect(status().isBadRequest)
            assertThat(publicCodes()).isEqualTo(codes)
        }
    }

    @Nested
    @DisplayName("삭제")
    inner class Delete {

        @Test
        fun `행사가 없는 유형은 지우고, 그 유형 구독도 함께 지운다`() {
            createType().andExpect(status().isCreated)
            transactionTemplate.executeWithoutResult {
                subscriptionRepository.save(Subscription(user = member, type = SubscriptionType.EVENT_TYPE, eventType = "INTERNSHIP"))
                subscriptionRepository.save(Subscription(user = member, type = SubscriptionType.EVENT_TYPE, eventType = "SEMINAR"))
            }

            deleteType("INTERNSHIP").andExpect(status().isNoContent)

            assertThat(publicCodes()).doesNotContain("INTERNSHIP").hasSize(11)
            assertThat(transactionTemplate.execute { subscriptionRepository.findAll().filter { it.user.id == member.id }.map { it.eventType } })
                .containsExactly("SEMINAR")
            mockMvc.perform(get("/api/v1/event-types")).andExpect(jsonPath("$[10].displayOrder").value(110))
        }

        @Test
        fun `행사가 하나라도 있으면 409 이고 지우지 않는다 (승인 대기 행사 포함)`() {
            createType().andExpect(status().isCreated)
            transactionTemplate.executeWithoutResult {
                val pending = TestFixtures.event(title = "승인 대기 인턴십", eventType = "INTERNSHIP", status = EventStatus.PENDING, statusGroup = EventStatusGroup.PENDING, host = host)
                createdEventIds += eventRepository.save(pending).id!!
            }

            deleteType("INTERNSHIP").andExpect(status().isConflict).andExpect(jsonPath("$.message").value(containsString("1개")))

            assertThat(publicCodes()).contains("INTERNSHIP")
        }

        @Test
        fun `기타는 지울 수 없고, 없는 유형은 404 다`() {
            deleteType("ETC").andExpect(status().isConflict)
            deleteType("NOPE").andExpect(status().isNotFound)
            assertThat(eventTypeRepository.count()).isEqualTo(11)
        }

        @Test
        fun `다른 유형의 대체 유형인 기본 유형은 지우지 않고, 지운 기본 유형은 대체 유형으로 고를 수 없다`() {
            createType(code = "ONLINE_LECTURE", name = "온라인 강의", legacyCode = "WEBINAR").andExpect(status().isCreated)
            mockMvc.perform(get("/api/v1/admin/event-types").header(HttpHeaders.AUTHORIZATION, apiKey))
                .andExpect(jsonPath("$[?(@.code == 'WEBINAR')].deletable").value(false))

            deleteType("WEBINAR").andExpect(status().isConflict).andExpect(jsonPath("$.message").value(containsString("온라인 강의")))

            deleteType("ONLINE_LECTURE").andExpect(status().isNoContent)
            deleteType("WEBINAR").andExpect(status().isNoContent)
            createType(code = "ONLINE_LECTURE", name = "온라인 강의", legacyCode = "WEBINAR").andExpect(status().isConflict)
            createType().andExpect(status().isCreated)
            patchType("INTERNSHIP", mapOf("legacyCode" to "WEBINAR")).andExpect(status().isConflict)

            // 지운 기본 유형을 같은 코드로 다시 만들면 대체 유형은 자기 자신이다
            createType(code = "WEBINAR", name = "웨비나", legacyCode = null)
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$.legacyCode").value("WEBINAR"))
                .andExpect(jsonPath("$.builtIn").value(true))
        }
    }

    @Nested
    @DisplayName("옛 앱·새 클라이언트 호환")
    inner class Compatibility {

        @BeforeEach
        fun createInternship() {
            createType().andExpect(status().isCreated)
        }

        @Test
        fun `새 유형 행사는 옛 앱에 대체 유형으로, 새 클라이언트에 실제 코드와 이름으로 나간다`() {
            val eventId = createEvent(mapOf("eventTypeCode" to "INTERNSHIP", "eventType" to "TRAINING"))

            assertThat(storedType(eventId)).isEqualTo("INTERNSHIP")
            mockMvc.perform(get("/api/v2/events/$eventId"))
                .andExpect(jsonPath("$.eventType").value("TRAINING"))
                .andExpect(jsonPath("$.eventTypeCode").value("INTERNSHIP"))
                .andExpect(jsonPath("$.eventTypeName").value("인턴십·수련"))
        }

        @Test
        fun `옛 앱의 제보는 eventType 그대로 저장한다`() {
            val eventId = createEvent(mapOf("eventType" to "TRAINING"))

            assertThat(storedType(eventId)).isEqualTo("TRAINING")
            mockMvc.perform(get("/api/v2/events/$eventId"))
                .andExpect(jsonPath("$.eventType").value("TRAINING"))
                .andExpect(jsonPath("$.eventTypeCode").value("TRAINING"))
                .andExpect(jsonPath("$.eventTypeName").value("연수"))
        }

        @Test
        fun `유형이 없거나 없는 유형이면 400 이다`() {
            val data = mapOf("title" to "유형 없음", "startAt" to "2027-03-02T09:00:00", "uri" to "https://example.com/x", "hostId" to host.id!!)
            mockMvc.perform(
                multipart("/api/v1/events/admin")
                    .file(MockMultipartFile("data", "", "application/json", objectMapper.writeValueAsBytes(data)))
                    .header(HttpHeaders.AUTHORIZATION, apiKey),
            ).andExpect(status().isBadRequest)
            mockMvc.perform(
                multipart("/api/v1/events/admin")
                    .file(MockMultipartFile("data", "", "application/json", objectMapper.writeValueAsBytes(data + ("eventTypeCode" to "NOPE"))))
                    .header(HttpHeaders.AUTHORIZATION, apiKey),
            ).andExpect(status().isBadRequest)
        }

        @Test
        fun `옛 앱의 수정은 새 유형 행사의 유형을 바꾸지 않고, 새 유형은 eventTypeCode 로 바꾼다`() {
            val eventId = createEvent(mapOf("eventTypeCode" to "INTERNSHIP"))

            updateEvent(eventId, mapOf("eventType" to "TRAINING")).andExpect(status().isOk).andExpect(jsonPath("$.eventTypeCode").value("INTERNSHIP"))
            updateEvent(eventId, mapOf("eventType" to "SEMINAR")).andExpect(status().isOk).andExpect(jsonPath("$.eventTypeCode").value("INTERNSHIP"))
            assertThat(storedType(eventId)).isEqualTo("INTERNSHIP")

            updateEvent(eventId, mapOf("eventTypeCode" to "SEMINAR", "eventType" to "TRAINING")).andExpect(status().isOk)
            assertThat(storedType(eventId)).isEqualTo("SEMINAR")

            // 기본 유형 행사는 옛 앱이 고른 유형으로 바뀐다
            updateEvent(eventId, mapOf("eventType" to "TRAINING")).andExpect(status().isOk).andExpect(jsonPath("$.eventType").value("TRAINING"))
            assertThat(storedType(eventId)).isEqualTo("TRAINING")

            updateEvent(eventId, mapOf("eventTypeCode" to "INTERNSHIP", "eventType" to "TRAINING")).andExpect(status().isOk)
            assertThat(storedType(eventId)).isEqualTo("INTERNSHIP")
        }

        @Test
        fun `옛 앱의 연수 필터에는 인턴십도 나오고, 코드 필터는 정확히 그 유형만 고른다`() {
            val internship = createEvent(mapOf("eventTypeCode" to "INTERNSHIP"), title = "인턴십 행사")
            val training = createEvent(mapOf("eventTypeCode" to "TRAINING"), title = "연수 행사")
            val seminar = createEvent(mapOf("eventTypeCode" to "SEMINAR"), title = "세미나 행사")

            mockMvc.perform(get("/api/v2/events").param("types", "TRAINING"))
                .andExpect(jsonPath("$.content[*].id").value(containsInAnyOrder(internship.toInt(), training.toInt())))
            mockMvc.perform(get("/api/v2/events").param("typeCodes", "INTERNSHIP"))
                .andExpect(jsonPath("$.content[*].id").value(containsInAnyOrder(internship.toInt())))
            mockMvc.perform(get("/api/v2/events").param("typeCodes", "INTERNSHIP", "SEMINAR"))
                .andExpect(jsonPath("$.content[*].id").value(containsInAnyOrder(internship.toInt(), seminar.toInt())))
            mockMvc.perform(get("/api/v2/events").param("types", "SEMINAR").param("typeCodes", "INTERNSHIP"))
                .andExpect(jsonPath("$.content[*].id").value(containsInAnyOrder(internship.toInt(), seminar.toInt())))
        }

        // v1 목록(GET /api/v1/events)은 MySQL 전용 FIND_IN_SET 을 써 H2 에서 돌릴 수 없다. 같은 EventTypeResolver.filter 를 쓰고, 그 규칙은 단위 테스트가 본다
        @Test
        fun `달력도 옛 앱의 유형 필터에 새 유형 행사를 함께, 코드 필터에는 그 유형만 낸다`() {
            val internship = createEvent(mapOf("eventTypeCode" to "INTERNSHIP"), title = "인턴십 행사").toInt()
            val training = createEvent(mapOf("eventTypeCode" to "TRAINING"), title = "연수 행사").toInt()
            val onlyInternship = allOf(hasItem(internship), not(hasItem(training)))

            fun calendar(vararg filter: Pair<String, String>) = mockMvc.perform(
                get("/api/v1/events/calendar").param("year", "2027").param("month", "3").param("bookmarked", "false")
                    .apply { filter.forEach { (name, value) -> param(name, value) } },
            ).andExpect(status().isOk)

            calendar("type" to "TRAINING").andExpect(jsonPath("$[*].id").value(hasItems(internship, training)))
            calendar("typeCode" to "INTERNSHIP").andExpect(jsonPath("$[*].id").value(onlyInternship))
            calendar("typeCode" to "INTERNSHIP").andExpect(jsonPath("$[?(@.id == $internship)].eventType").value("TRAINING"))
        }

        @Test
        fun `모르는 유형만 고르면 오류 없이 빈 목록이다`() {
            createEvent(mapOf("eventTypeCode" to "SEMINAR"))

            mockMvc.perform(get("/api/v2/events").param("typeCodes", "NOPE"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content").isEmpty)
                .andExpect(jsonPath("$.pageInfo.hasNext").value(false))
            mockMvc.perform(get("/api/v2/events").param("types", "NOPE")).andExpect(status().isOk).andExpect(jsonPath("$.content").isEmpty)
        }

        @Test
        fun `구독은 옛 앱의 eventType 과 새 eventTypeCode 를 모두 받고, 응답에 둘 다 담는다`() {
            fun subscribe(body: Map<String, String>) = mockMvc.perform(
                post("/api/v1/subscriptions")
                    .header(HttpHeaders.AUTHORIZATION, authHeader(member.id!!))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(mapOf("type" to "EVENT_TYPE") + body)),
            )

            subscribe(mapOf("eventType" to "TRAINING")).andExpect(status().isCreated)
            subscribe(mapOf("eventTypeCode" to "INTERNSHIP")).andExpect(status().isCreated)
            subscribe(mapOf("eventTypeCode" to "NOPE")).andExpect(status().isBadRequest)
            subscribe(emptyMap()).andExpect(status().isBadRequest)

            mockMvc.perform(get("/api/v1/subscriptions").header(HttpHeaders.AUTHORIZATION, authHeader(member.id!!)))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$..eventTypeCode").value(containsInAnyOrder("TRAINING", "INTERNSHIP")))
                .andExpect(jsonPath("$..eventType").value(containsInAnyOrder("TRAINING", "TRAINING")))
                .andExpect(jsonPath("$..eventTypeName").value(containsInAnyOrder("연수", "인턴십·수련")))
                .andExpect(jsonPath("$..eventType").value(not(hasItem("INTERNSHIP"))))

            // 옛 앱의 연수 구독은 연수로 보이는 인턴십 행사에도 울리고, 새 클라이언트의 구독은 그 유형에만 울린다
            assertThat(
                transactionTemplate.execute {
                    subscriptionRepository.findAll().filter { it.user.id == member.id }.associate { it.eventType to it.legacyMatch }
                },
            ).containsExactlyInAnyOrderEntriesOf(mapOf("TRAINING" to true, "INTERNSHIP" to false))
            assertThat(
                transactionTemplate.execute {
                    subscriptionRepository.findAllByTypeAndEventTypeAndLegacyMatchTrue(SubscriptionType.EVENT_TYPE, "TRAINING")
                        .filter { it.user.id == member.id }.map { it.eventType }
                },
            ).containsExactly("TRAINING")
        }
    }
}
