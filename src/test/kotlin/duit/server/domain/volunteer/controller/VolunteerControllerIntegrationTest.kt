package duit.server.domain.volunteer.controller

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
import duit.server.domain.volunteer.dto.source.VolunteerListing
import duit.server.domain.volunteer.entity.VolunteerBookmark
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import duit.server.domain.volunteer.service.VolunteerSyncWriter
import duit.server.domain.volunteer.support.VolunteerFixtures.TODAY
import duit.server.domain.volunteer.support.VolunteerFixtures.detail
import duit.server.domain.volunteer.support.VolunteerFixtures.v1365
import duit.server.domain.volunteer.support.VolunteerFixtures.vms
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.lessThan
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("봉사 피드 API")
class VolunteerControllerIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var writer: VolunteerSyncWriter

    @Autowired
    private lateinit var postingRepository: VolunteerPostingRepository

    @Autowired
    private lateinit var programRepository: VolunteerProgramRepository

    private val now: LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)
    private val apiKeyHeader = "Bearer test-service-key"

    private lateinit var meal: VolunteerProgram
    private lateinit var licensed: VolunteerProgram
    private lateinit var busan: VolunteerProgram
    private lateinit var river: VolunteerProgram
    private lateinit var user: User

    private fun sync(vararg listings: VolunteerListing) {
        listings.groupBy { it.source }.values.forEach { writer.applyListings(it, now) }
    }

    private fun programOf(source: VolunteerSource, id: String): VolunteerProgram =
        programRepository.findWithOrganizationById(postingRepository.findBySourceAndSourceId(source, id)!!.program.id!!)!!

    @BeforeEach
    fun setUp() {
        sync(
            v1365("1", recruitEnd = TODAY.plusDays(10)),
            v1365("2", title = "독거 어르신 방문 간호 봉사", organization = "행복간호봉사회", recruitEnd = TODAY.plusDays(3)),
            v1365("3", title = "외래 접수 안내 봉사", organization = "부산테스트의료원", region = WorkRegion.BUSAN, sigungu = "서구", recruitEnd = TODAY.plusDays(20)),
            v1365("4", title = "하천 환경 정화", organization = "행복동주민센터", serviceField = "환경보호", recruitEnd = TODAY.plusDays(1)),
            v1365("5", title = "청소년 병원 체험 봉사", organization = "청소년수련관", adultAllowed = false, youthAllowed = true),
        )
        sync(vms("500"))
        val postingId = postingRepository.findBySourceAndSourceId(VolunteerSource.V1365, "2")!!.id!!
        writer.applyDetail(postingId, VolunteerDetailResult.Found(detail(content = "방문 간호", requirements = "간호사 면허 소지자", latitude = 37.50, longitude = 127.00, recruitEnd = TODAY.plusDays(3))), now)
        val mealPostingId = postingRepository.findBySourceAndSourceId(VolunteerSource.V1365, "1")!!.id!!
        writer.applyDetail(mealPostingId, VolunteerDetailResult.Found(detail(latitude = 37.5796, longitude = 126.9990)), now)
        user = TestFixtures.user(nickname = "봉사자", providerId = "vol-1").also(entityManager::persist)
        entityManager.flush()
        entityManager.clear()
        meal = programOf(VolunteerSource.V1365, "1")
        licensed = programOf(VolunteerSource.V1365, "2")
        busan = programOf(VolunteerSource.V1365, "3")
        river = programOf(VolunteerSource.V1365, "4")
    }

    @Nested
    @DisplayName("피드")
    inner class Feed {
        @Test
        fun `기본은 모집 중·예정인 간호·의료 현장·캠페인, 마감 임박순 — 기타와 청소년 전용은 빠진다`() {
            mockMvc.perform(get("/api/v1/volunteers"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content[*].id").value(contains(licensed.id!!.toInt(), meal.id!!.toInt(), busan.id!!.toInt())))
                .andExpect(jsonPath("$.content[1].sources", containsInAnyOrder("V1365", "VMS")))
                .andExpect(jsonPath("$.content[1].organization.name").value("테스트대학교병원"))
                .andExpect(jsonPath("$.content[1].isBookmarked").value(false))
                .andExpect(jsonPath("$.pageInfo.hasNext").value(false))
        }

        @Test
        fun `간호학생만 — 면허가 필요한 봉사는 빠진다`() {
            mockMvc.perform(get("/api/v1/volunteers").param("eligibility", "NURSING_STUDENT"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content[*].id").value(containsInAnyOrder(meal.id!!.toInt(), busan.id!!.toInt())))
        }

        @Test
        fun `지역·검색어·분류로 거른다`() {
            mockMvc.perform(get("/api/v1/volunteers").param("regions", "BUSAN"))
                .andExpect(jsonPath("$.content[*].id").value(contains(busan.id!!.toInt())))
            mockMvc.perform(get("/api/v1/volunteers").param("keyword", "행복간호"))
                .andExpect(jsonPath("$.content[*].id").value(contains(licensed.id!!.toInt())))
            mockMvc.perform(get("/api/v1/volunteers").param("categories", "OTHER"))
                .andExpect(jsonPath("$.content[*].id").value(contains(river.id!!.toInt())))
        }

        @Test
        fun `커서로 다음 쪽을 읽는다 — 겹치거나 빠지는 카드가 없다`() {
            val first = mockMvc.perform(get("/api/v1/volunteers").param("size", "2"))
                .andExpect(jsonPath("$.content", hasSize<Any>(2)))
                .andExpect(jsonPath("$.pageInfo.hasNext").value(true))
                .andReturn().response.contentAsString
            val cursor = objectMapper.readTree(first).path("pageInfo").path("nextCursor").asText()

            mockMvc.perform(get("/api/v1/volunteers").param("size", "2").param("cursor", cursor))
                .andExpect(jsonPath("$.content[*].id").value(contains(busan.id!!.toInt())))
                .andExpect(jsonPath("$.pageInfo.hasNext").value(false))
        }

        @Test
        fun `거리순 — 좌표가 있는 카드만, 가까운 순`() {
            mockMvc.perform(
                get("/api/v1/volunteers").param("sort", "DISTANCE").param("latitude", "37.5800").param("longitude", "126.9990").param("radiusKm", "20")
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content[*].id").value(contains(meal.id!!.toInt(), licensed.id!!.toInt())))
                .andExpect(jsonPath("$.content[0].distanceMeters").value(lessThan(100)))
        }

        @Test
        fun `잘못된 조건은 400`() {
            mockMvc.perform(get("/api/v1/volunteers").param("sort", "DISTANCE")).andExpect(status().isBadRequest)
            mockMvc.perform(get("/api/v1/volunteers").param("sigungu", "종로구")).andExpect(status().isBadRequest)
            mockMvc.perform(get("/api/v1/volunteers").param("size", "0")).andExpect(status().isBadRequest)
            mockMvc.perform(get("/api/v1/volunteers").param("cursor", "broken")).andExpect(status().isBadRequest)
        }

        @Test
        fun `숨긴 카드는 피드와 상세에서 빠진다`() {
            mockMvc.perform(
                patch("/api/v1/admin/volunteers/programs/${meal.id}/hidden")
                    .header(HttpHeaders.AUTHORIZATION, apiKeyHeader)
                    .contentType(MediaType.APPLICATION_JSON).content("""{"hidden":true}""")
            ).andExpect(status().isOk).andExpect(jsonPath("$.hidden").value(true))

            mockMvc.perform(get("/api/v1/volunteers"))
                .andExpect(jsonPath("$.content[*].id").value(not(hasItem(meal.id!!.toInt()))))
            mockMvc.perform(get("/api/v1/volunteers/${meal.id}")).andExpect(status().isNotFound)
        }
    }

    @Nested
    @DisplayName("상세")
    inner class Detail {
        @Test
        fun `본문·회차·연락처를 준다`() {
            mockMvc.perform(get("/api/v1/volunteers/${meal.id}"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.summary.id").value(meal.id!!.toInt()))
                .andExpect(jsonPath("$.content").value("병동 환자 식사 보조"))
                .andExpect(jsonPath("$.phone").value("02-000-0000"))
                .andExpect(jsonPath("$.sessions", hasSize<Any>(2)))
                .andExpect(jsonPath("$.sessions[*].source", containsInAnyOrder("V1365", "VMS")))
                .andExpect(jsonPath("$.event").value(nullValue()))
        }

        @Test
        fun `없는 카드는 404`() {
            mockMvc.perform(get("/api/v1/volunteers/999999")).andExpect(status().isNotFound)
        }
    }

    @Nested
    @DisplayName("북마크")
    inner class Bookmarks {
        @Test
        fun `토글하면 피드에 표시되고 목록에 나온다, 다시 토글하면 해제`() {
            mockMvc.perform(post("/api/v1/volunteer-bookmarks/${meal.id}").header(HttpHeaders.AUTHORIZATION, authHeader(user.id!!)))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.isBookmarked").value(true))

            mockMvc.perform(get("/api/v1/volunteers").header(HttpHeaders.AUTHORIZATION, authHeader(user.id!!)).param("regions", "SEOUL"))
                .andExpect(jsonPath("$.content[?(@.id == ${meal.id})].isBookmarked").value(contains(true)))
            mockMvc.perform(get("/api/v1/volunteer-bookmarks").header(HttpHeaders.AUTHORIZATION, authHeader(user.id!!)))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content[*].id").value(contains(meal.id!!.toInt())))

            mockMvc.perform(post("/api/v1/volunteer-bookmarks/${meal.id}").header(HttpHeaders.AUTHORIZATION, authHeader(user.id!!)))
                .andExpect(jsonPath("$.isBookmarked").value(false))
        }

        @Test
        fun `로그인하지 않으면 401`() {
            mockMvc.perform(post("/api/v1/volunteer-bookmarks/${meal.id}")).andExpect(status().isUnauthorized)
        }
    }

    @Nested
    @DisplayName("기관")
    inner class Organizations {
        @Test
        fun `이름으로 찾고 기관의 카드를 본다`() {
            mockMvc.perform(get("/api/v1/volunteers/organizations").param("keyword", "테스트대"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$[0].name").value("테스트대학교병원"))
                .andExpect(jsonPath("$[0].openProgramCount").value(1))

            mockMvc.perform(get("/api/v1/volunteers/organizations/${meal.organization.id}"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.programs[*].id").value(contains(meal.id!!.toInt())))
                .andExpect(jsonPath("$.subscriptionId").value(nullValue()))
        }
    }

    @Nested
    @DisplayName("운영 API")
    inner class Admin {
        @Test
        fun `사용자 토큰은 403, 운영 도구 키는 수집 상태를 본다`() {
            mockMvc.perform(get("/api/v1/admin/volunteers/sync-status").header(HttpHeaders.AUTHORIZATION, authHeader(user.id!!)))
                .andExpect(status().isForbidden)
            mockMvc.perform(get("/api/v1/admin/volunteers/sync-status").header(HttpHeaders.AUTHORIZATION, apiKeyHeader))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.tasks").isArray)
                .andExpect(jsonPath("$.quotas[?(@.api == 'V1365_DETAIL')].budget").value(contains(900)))
                .andExpect(jsonPath("$.activePostings.V1365").value(5))
        }

        @Test
        fun `서퍼 중복 확인 — 공고 링크나 제목으로 피드의 카드를 찾는다`() {
            mockMvc.perform(
                get("/api/v1/admin/volunteers/matches").header(HttpHeaders.AUTHORIZATION, apiKeyHeader)
                    .param("url", "https://www.vms.or.kr/partspace/recruitView.do?seq=500")
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$[0].id").value(meal.id!!.toInt()))
                .andExpect(jsonPath("$[0].matchedBy").value("URL"))

            mockMvc.perform(
                get("/api/v1/admin/volunteers/matches").header(HttpHeaders.AUTHORIZATION, apiKeyHeader)
                    .param("title", "[2월] 병동 환자 식사보조 자원봉사자 모집").param("hostName", "테스트대학교병원")
            )
                .andExpect(jsonPath("$[*].id").value(contains(meal.id!!.toInt())))

            mockMvc.perform(get("/api/v1/admin/volunteers/matches").header(HttpHeaders.AUTHORIZATION, apiKeyHeader))
                .andExpect(status().isBadRequest)
        }

        @Test
        fun `AI 정리 — 대기 본문을 받아 결과를 넣으면 카드 요약·자격이 바뀐다`() {
            val pending = mockMvc.perform(
                get("/api/v1/admin/volunteers/enrichments/pending").header(HttpHeaders.AUTHORIZATION, apiKeyHeader).param("promptVersion", "volunteer-v1")
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$", hasSize<Any>(2)))
                .andReturn().response.contentAsString
            val mealKey = objectMapper.readTree(pending).first { it.path("title").asText() == "병동 환자 식사보조 봉사" }.path("contentKey").asText()

            mockMvc.perform(
                put("/api/v1/admin/volunteers/enrichments").header(HttpHeaders.AUTHORIZATION, apiKeyHeader)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        objectMapper.writeValueAsString(
                            mapOf(
                                "items" to listOf(
                                    mapOf(
                                        "contentKey" to mealKey, "promptVersion" to "volunteer-v1", "model" to "test-model",
                                        "summary" to "병동 점심 식사를 돕는 봉사", "details" to "- 월·수·금 11:30", "studentWelcome" to true,
                                    ),
                                    mapOf("contentKey" to "f".repeat(64), "promptVersion" to "volunteer-v1", "summary" to "x", "details" to "y"),
                                )
                            )
                        )
                    )
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.saved").value(1))
                .andExpect(jsonPath("$.unknownContentKeys[0]").value("f".repeat(64)))
                .andExpect(jsonPath("$.refreshedPrograms").value(1))

            mockMvc.perform(get("/api/v1/volunteers/${meal.id}"))
                .andExpect(jsonPath("$.summary.summary").value("병동 점심 식사를 돕는 봉사"))
                .andExpect(jsonPath("$.ai.details").value("- 월·수·금 11:30"))
            mockMvc.perform(
                get("/api/v1/admin/volunteers/enrichments/pending").header(HttpHeaders.AUTHORIZATION, apiKeyHeader).param("promptVersion", "volunteer-v1")
            ).andExpect(jsonPath("$", hasSize<Any>(1)))
        }

        @Test
        fun `카드 합치기 — 공고와 북마크를 옮기고 빈 카드는 지운다`() {
            entityManager.persist(VolunteerBookmark(user = entityManager.find(User::class.java, user.id), program = entityManager.find(VolunteerProgram::class.java, busan.id)))
            entityManager.persist(VolunteerBookmark(user = entityManager.find(User::class.java, user.id), program = entityManager.find(VolunteerProgram::class.java, meal.id)))
            entityManager.flush()
            entityManager.clear()

            mockMvc.perform(
                post("/api/v1/admin/volunteers/programs/${busan.id}/merge").header(HttpHeaders.AUTHORIZATION, apiKeyHeader)
                    .contentType(MediaType.APPLICATION_JSON).content("""{"targetProgramId":${meal.id}}""")
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.id").value(meal.id!!.toInt()))
                .andExpect(jsonPath("$.openSessionCount").value(3))

            mockMvc.perform(get("/api/v1/volunteers/${busan.id}")).andExpect(status().isNotFound)
            mockMvc.perform(get("/api/v1/volunteer-bookmarks").header(HttpHeaders.AUTHORIZATION, authHeader(user.id!!)))
                .andExpect(jsonPath("$.content[*].id").value(contains(meal.id!!.toInt())))
        }

        @Test
        fun `공고 떼어 내기 — 잘못 묶인 회차를 새 카드로`() {
            val vmsPosting = postingRepository.findBySourceAndSourceId(VolunteerSource.VMS, "500")!!

            mockMvc.perform(post("/api/v1/admin/volunteers/postings/${vmsPosting.id}/detach").header(HttpHeaders.AUTHORIZATION, apiKeyHeader))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.id").value(not(meal.id!!.toInt())))
                .andExpect(jsonPath("$.sources", containsInAnyOrder("VMS")))

            mockMvc.perform(get("/api/v1/volunteers/${meal.id}")).andExpect(jsonPath("$.sessions", hasSize<Any>(1)))
            mockMvc.perform(post("/api/v1/admin/volunteers/postings/${vmsPosting.id}/detach").header(HttpHeaders.AUTHORIZATION, apiKeyHeader))
                .andExpect(status().isConflict)
        }
    }
}
