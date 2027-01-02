package duit.server.domain.job.controller

import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.EducationLevel
import duit.server.domain.job.entity.EmploymentType
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobSyncState
import duit.server.domain.job.entity.SalaryType
import duit.server.domain.job.entity.SourceType
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.jobapplication.support.SelectionNotices
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.everyItem
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultHandlers.print
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Base64

@DisplayName("채용공고 API 통합 테스트")
class JobPostingControllerIntegrationTest : IntegrationTestSupport() {

    private lateinit var user1: User

    @BeforeEach
    fun setUp() {
        user1 = TestFixtures.user(providerId = "job-test-user-1", nickname = "잡테스트유저")
        entityManager.persist(user1)

        entityManager.persist(
            TestFixtures.jobPosting(
                title = "서울 정규직 간호사",
                companyName = "서울대병원",
                workRegion = WorkRegion.SEOUL,
                employmentType = EmploymentType.FULL_TIME,
                educationLevel = EducationLevel.BACHELOR,
                salaryMin = 50_000_000,
                salaryMax = 60_000_000,
                salaryType = SalaryType.ANNUAL,
                closeType = CloseType.FIXED,
                expiresAt = java.time.LocalDateTime.now().plusDays(5),
                isActive = true,
            )
        )
        entityManager.persist(
            TestFixtures.jobPosting(
                title = "부산 계약직 간호사",
                companyName = "부산병원",
                workRegion = WorkRegion.BUSAN,
                employmentType = EmploymentType.CONTRACT,
                educationLevel = EducationLevel.ASSOCIATE,
                salaryMin = 30_000_000,
                salaryMax = 35_000_000,
                salaryType = SalaryType.ANNUAL,
                closeType = CloseType.FIXED,
                expiresAt = java.time.LocalDateTime.now().plusDays(10),
                isActive = true,
            )
        )
        entityManager.persist(
            TestFixtures.jobPosting(
                title = "경기 파트타임 간호조무사",
                companyName = "경기의원",
                jobCategory = "간호조무사",
                jobsCd = "307500",
                workRegion = WorkRegion.GYEONGGI,
                employmentType = EmploymentType.PART_TIME,
                educationLevel = EducationLevel.HIGH_SCHOOL,
                salaryMin = 18_000_000,
                salaryMax = null,
                salaryType = SalaryType.MONTHLY,
                closeType = CloseType.ON_HIRE,
                expiresAt = null,
                isActive = true,
            )
        )
        entityManager.persist(
            TestFixtures.jobPosting(
                title = "서울 상시채용 간호사",
                companyName = "강남클리닉",
                workRegion = WorkRegion.SEOUL,
                employmentType = EmploymentType.FULL_TIME,
                educationLevel = EducationLevel.ASSOCIATE,
                salaryMin = 40_000_000,
                salaryMax = 45_000_000,
                salaryType = SalaryType.ANNUAL,
                closeType = CloseType.ONGOING,
                expiresAt = null,
                isActive = true,
            )
        )
        entityManager.persist(
            TestFixtures.jobPosting(
                title = "대구 정규직 간호사",
                companyName = "대구병원",
                workRegion = WorkRegion.DAEGU,
                employmentType = EmploymentType.FULL_TIME,
                educationLevel = EducationLevel.BACHELOR,
                salaryMin = 45_000_000,
                salaryMax = 55_000_000,
                salaryType = SalaryType.ANNUAL,
                closeType = CloseType.FIXED,
                expiresAt = java.time.LocalDateTime.now().plusDays(20),
                isActive = true,
            )
        )
        entityManager.persist(
            TestFixtures.jobPosting(
                title = "인천 계약직 간호사",
                companyName = "인천병원",
                workRegion = WorkRegion.INCHEON,
                employmentType = EmploymentType.CONTRACT,
                educationLevel = EducationLevel.ASSOCIATE,
                salaryMin = 32_000_000,
                salaryMax = 38_000_000,
                salaryType = SalaryType.ANNUAL,
                closeType = CloseType.FIXED,
                expiresAt = java.time.LocalDateTime.now().plusDays(15),
                isActive = true,
            )
        )
        entityManager.persist(
            TestFixtures.jobPosting(
                title = "광주 시급 간호사",
                companyName = "광주병원",
                workRegion = WorkRegion.GWANGJU,
                employmentType = EmploymentType.PART_TIME,
                educationLevel = EducationLevel.HIGH_SCHOOL,
                salaryMin = 30_096_000,
                salaryMax = null,
                salaryType = SalaryType.HOURLY,
                closeType = CloseType.ON_HIRE,
                expiresAt = null,
                isActive = true,
            )
        )
        entityManager.persist(
            TestFixtures.jobPosting(
                title = "비활성 공고",
                companyName = "폐업병원",
                workRegion = WorkRegion.SEOUL,
                isActive = false,
                closeType = CloseType.FIXED,
                expiresAt = java.time.LocalDateTime.now().minusDays(1),
            )
        )
        entityManager.persist(
            TestFixtures.jobPosting(
                title = "대전 정규직 간호사",
                companyName = "대전병원",
                workRegion = WorkRegion.DAEJEON,
                employmentType = EmploymentType.FULL_TIME,
                educationLevel = EducationLevel.BACHELOR,
                salaryMin = 48_000_000,
                salaryMax = 52_000_000,
                salaryType = SalaryType.ANNUAL,
                closeType = CloseType.FIXED,
                expiresAt = java.time.LocalDateTime.now().plusDays(3),
                isActive = true,
            )
        )
        entityManager.persist(
            TestFixtures.jobPosting(
                title = "울산 정규직 간호사",
                companyName = "울산병원",
                workRegion = WorkRegion.ULSAN,
                employmentType = EmploymentType.FULL_TIME,
                educationLevel = EducationLevel.BACHELOR,
                salaryMin = 55_000_000,
                salaryMax = 65_000_000,
                salaryType = SalaryType.ANNUAL,
                closeType = CloseType.FIXED,
                expiresAt = java.time.LocalDateTime.now().plusDays(25),
                isActive = true,
            )
        )

        entityManager.flush()
        entityManager.clear()
    }

    @Nested
    @DisplayName("GET /api/v1/job-postings")
    inner class GetJobPostings {

        @Nested
        @DisplayName("성공 케이스")
        inner class SuccessTests {

            @Test
            fun `기본 목록 조회 - active 공고만 반환`() {
                mockMvc.perform(get("/api/v1/job-postings"))
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.pageInfo.pageSize").isNumber)
                    .andExpect(jsonPath("$.content[0].wantedTitle").exists())
                    .andExpect(jsonPath("$.content[0].postedAt").exists())
                    .andExpect(jsonPath("$.content[0].expiresAt").exists())
                    .andExpect(jsonPath("$.content[0].salaryMin").isNumber)
            }

            @Test
            fun `페이지네이션 - size 지정`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("size", "3")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(3))
                    .andExpect(jsonPath("$.pageInfo.hasNext").value(true))
            }

            @Test
            fun `커서 페이지네이션 - 두 번째 페이지 조회`() {
                val firstPageResult = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("size", "3")
                )
                    .andExpect(status().isOk)
                    .andReturn()

                val body = firstPageResult.response.contentAsString
                val nextCursor = com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(body)
                    .get("pageInfo")
                    .get("nextCursor")
                    .asText()

                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("size", "3")
                        .param("cursor", nextCursor)
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(3))
            }

            @Test
            fun `지역 필터 - workRegions 다중 선택`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("workRegions", "SEOUL", "BUSAN")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(3))
            }

            @Test
            fun `지역 필터 - 고용24 지역 코드로 원문 주소 공고 매칭`() {
                val posting = TestFixtures.jobPosting(
                    title = "고용24 서울 원문 주소 공고",
                    companyName = "서울원문병원",
                    location = "(07516)  서울특별시 강서구 양천로 31",
                    workRegion = null,
                    employmentType = EmploymentType.FULL_TIME,
                ).apply {
                    regionCd = "11500"
                    empTpCd = "10"
                    empTpNm = "기간의 정함이 없는 근로계약/ 파견근로 비희망"
                }
                entityManager.persist(posting)
                entityManager.flush()
                entityManager.clear()

                val result = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("workRegions", "SEOUL")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andReturn()

                val titles = objectMapper.readTree(result.response.contentAsString)
                    .get("content")
                    .map { it.get("wantedTitle").asText() }
                assertThat(titles).contains("고용24 서울 원문 주소 공고")
            }

            @Test
            fun `지역 필터 - 지역 코드가 없으면 우편번호 주소 원문으로 fallback 매칭`() {
                val posting = TestFixtures.jobPosting(
                    title = "고용24 서울 원문 fallback 공고",
                    companyName = "서울fallback병원",
                    location = "(07516)  서울특별시 강서구 양천로 31",
                    workRegion = null,
                    employmentType = EmploymentType.FULL_TIME,
                ).apply {
                    regionCd = null
                }
                entityManager.persist(posting)
                entityManager.flush()
                entityManager.clear()

                val result = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("workRegions", "SEOUL")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andReturn()

                val titles = objectMapper.readTree(result.response.contentAsString)
                    .get("content")
                    .map { it.get("wantedTitle").asText() }
                assertThat(titles).contains("고용24 서울 원문 fallback 공고")
            }

            @Test
            fun `지역 필터 - 지역 코드가 있으면 원문 도시명보다 코드를 우선`() {
                val posting = TestFixtures.jobPosting(
                    title = "고용24 경기 광주시 공고",
                    companyName = "경기광주병원",
                    location = "(12760)  경기도 광주시 중앙로 1",
                    workRegion = null,
                    employmentType = EmploymentType.FULL_TIME,
                ).apply {
                    regionCd = "41610"
                }
                entityManager.persist(posting)
                entityManager.flush()
                entityManager.clear()

                val gwangjuResult = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("workRegions", "GWANGJU")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andReturn()
                val gwangjuTitles = objectMapper.readTree(gwangjuResult.response.contentAsString)
                    .get("content")
                    .map { it.get("wantedTitle").asText() }
                assertThat(gwangjuTitles).doesNotContain("고용24 경기 광주시 공고")

                val gyeonggiResult = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("workRegions", "GYEONGGI")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andReturn()
                val gyeonggiTitles = objectMapper.readTree(gyeonggiResult.response.contentAsString)
                    .get("content")
                    .map { it.get("wantedTitle").asText() }
                assertThat(gyeonggiTitles).contains("고용24 경기 광주시 공고")
            }

            @Test
            fun `지역 필터 - 전남광주통합특별시 코드는 옛 광주 자치구면 광주, 나머지는 전남으로 매칭`() {
                val gwangjuCodes = listOf("29170", "12210", "12240", "12270", "12300", "12330")
                val jeonnamCodes = listOf(
                    "46110", "12110", "12130", "12150", "12170", "12190", "12710",
                    "12740", "12760", "12790", "12800", "12810", "12840", "12999",
                )
                (gwangjuCodes + jeonnamCodes).forEach { code ->
                    entityManager.persist(
                        TestFixtures.jobPosting(
                            title = "통합지역테스트 $code",
                            location = "(61234)  전남광주통합특별시",
                            workRegion = null,
                        ).apply { regionCd = code }
                    )
                }
                entityManager.persist(
                    TestFixtures.jobPosting(
                        title = "통합지역테스트 우편번호 12760",
                        location = "(12760)  경기도 광주시 중앙로 1",
                        workRegion = null,
                    ).apply { regionCd = "41610" }
                )
                entityManager.flush()
                entityManager.clear()

                fun titlesIn(vararg regions: String): List<String> = responseTitles(
                    mockMvc.perform(
                        get("/api/v1/job-postings")
                            .param("size", "50")
                            .param("searchKeyword", "통합지역테스트")
                            .param("workRegions", *regions)
                    ).andExpect(status().isOk).andReturn().response.contentAsString
                )

                val gwangju = gwangjuCodes.map { "통합지역테스트 $it" }
                val jeonnam = jeonnamCodes.map { "통합지역테스트 $it" }
                assertThat(titlesIn("GWANGJU")).containsExactlyInAnyOrderElementsOf(gwangju)
                assertThat(titlesIn("JEONNAM")).containsExactlyInAnyOrderElementsOf(jeonnam)
                assertThat(titlesIn("GWANGJU", "JEONNAM")).containsExactlyInAnyOrderElementsOf(gwangju + jeonnam)
                assertThat(titlesIn("GYEONGGI")).containsExactly("통합지역테스트 우편번호 12760")
            }

            @Test
            fun `고용형태 필터 - employmentTypes`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("employmentTypes", "CONTRACT")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(2))
            }

            @Test
            fun `고용형태 필터 - 고용24 근로계약 원문도 매칭`() {
                val posting = TestFixtures.jobPosting(
                    title = "고용24 계약직 원문 공고",
                    companyName = "계약원문병원",
                    employmentType = null,
                ).apply {
                    empTpCd = "20"
                    empTpNm = "기간의 정함이 있는 근로계약12 개월/ 계약기간 만료 후 상용직전환검토"
                }
                entityManager.persist(posting)
                entityManager.flush()
                entityManager.clear()

                val result = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("employmentTypes", "CONTRACT")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andReturn()

                val titles = objectMapper.readTree(result.response.contentAsString)
                    .get("content")
                    .map { it.get("wantedTitle").asText() }
                assertThat(titles).contains("고용24 계약직 원문 공고")
            }

            @Test
            fun `고용형태 필터 - 고용24 시간선택제는 파트타임이면서 정규직·계약직이다`() {
                listOf(
                    Triple("시간제코드 정규직", "10", "기간의 정함이 없는 근로계약"),
                    Triple("시간제코드 시간선택제 정규직", "11", "기간의 정함이 없는 근로계약(시간(선택)제)"),
                    Triple("시간제코드 계약직", "20", "기간의 정함이 있는 근로계약12 개월"),
                    Triple("시간제코드 시간선택제 계약직", "21", "기간의 정함이 있는 근로계약(시간(선택)제)12 개월"),
                ).forEach { (title, code, name) ->
                    TestFixtures.jobPosting(title = title)
                        .apply {
                            empTpCd = code
                            empTpNm = name
                        }
                        .also(entityManager::persist)
                }
                entityManager.flush()
                entityManager.clear()

                fun titlesOf(vararg types: String): List<String> = responseTitles(
                    mockMvc.perform(
                        get("/api/v1/job-postings")
                            .param("searchKeyword", "시간제코드")
                            .param("employmentTypes", *types)
                    ).andExpect(status().isOk).andReturn().response.contentAsString
                )

                assertThat(titlesOf("PART_TIME"))
                    .containsExactlyInAnyOrder("시간제코드 시간선택제 정규직", "시간제코드 시간선택제 계약직")
                assertThat(titlesOf("FULL_TIME"))
                    .containsExactlyInAnyOrder("시간제코드 정규직", "시간제코드 시간선택제 정규직")
                assertThat(titlesOf("CONTRACT"))
                    .containsExactlyInAnyOrder("시간제코드 계약직", "시간제코드 시간선택제 계약직")
                // 두 유형을 함께 골라도 한 번만 나온다
                assertThat(titlesOf("PART_TIME", "FULL_TIME")).containsExactlyInAnyOrder(
                    "시간제코드 정규직", "시간제코드 시간선택제 정규직", "시간제코드 시간선택제 계약직",
                )
            }

            @Test
            fun `고용형태 필터 - 고용형태 코드가 있으면 원문 문구보다 코드를 우선`() {
                val posting = TestFixtures.jobPosting(
                    title = "고용24 정규직 코드 우선 공고",
                    companyName = "정규코드병원",
                    employmentType = null,
                ).apply {
                    empTpCd = "10"
                    empTpNm = "기간의 정함이 있는 근로계약12 개월/ 계약기간 만료 후 상용직전환검토"
                }
                entityManager.persist(posting)
                entityManager.flush()
                entityManager.clear()

                val contractResult = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("employmentTypes", "CONTRACT")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andReturn()
                val contractTitles = objectMapper.readTree(contractResult.response.contentAsString)
                    .get("content")
                    .map { it.get("wantedTitle").asText() }
                assertThat(contractTitles).doesNotContain("고용24 정규직 코드 우선 공고")

                val fullTimeResult = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("employmentTypes", "FULL_TIME")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andReturn()
                val fullTimeTitles = objectMapper.readTree(fullTimeResult.response.contentAsString)
                    .get("content")
                    .map { it.get("wantedTitle").asText() }
                assertThat(fullTimeTitles).contains("고용24 정규직 코드 우선 공고")
            }

            @Test
            fun `학력 필터 - educationLevel`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("educationLevel", "BACHELOR")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(4))
            }

            @Test
            fun `급여유형 필터 - salaryType`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("salaryType", "HOURLY")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].company.corpNm").value("광주병원"))
            }

            @Test
            fun `마감유형 필터 - closeTypes`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("closeTypes", "ON_HIRE", "ONGOING")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(2))
            }

            @Test
            fun `간호조무사 직종코드 공고는 목록에서 제외`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("searchKeyword", "간호조무사")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(0))
            }

            @Test
            fun `검색 - 제목으로 검색`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("searchKeyword", "서울")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(2))
            }

            @Test
            fun `검색 - 회사명으로 검색`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("searchKeyword", "대구병원")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].company.corpNm").value("대구병원"))
            }

            @Test
            fun `기본 정렬은 고용24 최신 등록순이다`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content[0].company.corpNm").value("울산병원"))
            }

            @Test
            fun `CREATED_AT은 최신 등록순으로 정렬한다`() {
                val result = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("field", "CREATED_AT")
                        .param("size", "3")
                )
                    .andExpect(status().isOk)
                    .andReturn()

                assertThat(responseTitles(result.response.contentAsString))
                    .containsExactly("울산 정규직 간호사", "대전 정규직 간호사", "광주 시급 간호사")
            }

            @Test
            fun `EXPIRES_AT은 마감 임박순으로 정렬한다`() {
                val result = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("field", "EXPIRES_AT")
                        .param("size", "3")
                )
                    .andExpect(status().isOk)
                    .andReturn()

                assertThat(responseTitles(result.response.contentAsString))
                    .containsExactly("대전 정규직 간호사", "서울 정규직 간호사", "부산 계약직 간호사")
            }

            @Test
            fun `SALARY는 급여 높은순으로 정렬한다`() {
                val result = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("field", "SALARY")
                        .param("size", "3")
                )
                    .andExpect(status().isOk)
                    .andReturn()

                assertThat(responseTitles(result.response.contentAsString))
                    .containsExactly("울산 정규직 간호사", "서울 정규직 간호사", "대전 정규직 간호사")
            }

            @Test
            fun `EXPIRES_AT 커서는 다음 마감 공고부터 이어서 조회한다`() {
                val firstPage = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("field", "EXPIRES_AT")
                        .param("size", "2")
                )
                    .andExpect(status().isOk)
                    .andReturn()
                val firstBody = objectMapper.readTree(firstPage.response.contentAsString)

                val secondPage = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("field", "EXPIRES_AT")
                        .param("size", "2")
                        .param("cursor", firstBody.get("pageInfo").get("nextCursor").asText())
                )
                    .andExpect(status().isOk)
                    .andReturn()

                assertThat(responseTitles(firstPage.response.contentAsString))
                    .containsExactly("대전 정규직 간호사", "서울 정규직 간호사")
                assertThat(responseTitles(secondPage.response.contentAsString))
                    .containsExactly("부산 계약직 간호사", "인천 계약직 간호사")
            }

            @Test
            fun `EXPIRES_AT은 마감일 없는 공고를 제거하지 않고 마지막에 배치한다`() {
                entityManager.persist(
                    TestFixtures.jobPosting(
                        title = "마감보존 고정 공고",
                        closeType = CloseType.FIXED,
                        expiresAt = java.time.LocalDateTime.now().plusDays(1),
                    )
                )
                entityManager.persist(
                    TestFixtures.jobPosting(
                        title = "마감보존 채용시 공고",
                        closeType = CloseType.ON_HIRE,
                        expiresAt = null,
                    )
                )
                entityManager.flush()
                entityManager.clear()

                val pages = requestTwoSingleItemPages(field = "EXPIRES_AT", searchKeyword = "마감보존")

                assertThat(responseTitles(pages.first)).containsExactly("마감보존 고정 공고")
                assertThat(responseTitles(pages.second)).containsExactly("마감보존 채용시 공고")
            }

            @Test
            fun `EXPIRES_AT 커서는 같은 마감일에도 id 역순으로 이어서 조회한다`() {
                val expiresAt = java.time.LocalDateTime.now().plusDays(1)
                listOf("동일마감 첫 공고", "동일마감 둘째 공고").forEach { title ->
                    entityManager.persist(TestFixtures.jobPosting(title = title, expiresAt = expiresAt))
                }
                entityManager.flush()
                entityManager.clear()

                val pages = requestTwoSingleItemPages(field = "EXPIRES_AT", searchKeyword = "동일마감")

                assertThat(responseTitles(pages.first)).containsExactly("동일마감 둘째 공고")
                assertThat(responseTitles(pages.second)).containsExactly("동일마감 첫 공고")
            }

            @Test
            fun `활성 상태가 남아 있어도 마감일이 지난 공고는 제외한다`() {
                entityManager.persist(
                    TestFixtures.jobPosting(
                        title = "기한경과 활성 공고",
                        expiresAt = java.time.LocalDateTime.now().minusDays(1),
                        isActive = true,
                    )
                )
                entityManager.flush()
                entityManager.clear()

                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("searchKeyword", "기한경과")
                )
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content.length()").value(0))
            }

            @Test
            fun `CREATED_AT 커서는 등록 시각이 같아도 id 역순으로 이어서 조회한다`() {
                val postedAt = java.time.LocalDateTime.of(2027, 1, 1, 0, 0)
                val postings = listOf("동시등록 첫 공고", "동시등록 둘째 공고").map { title ->
                    TestFixtures.jobPosting(title = title).also(entityManager::persist)
                }
                entityManager.flush()
                entityManager.createNativeQuery(
                    "UPDATE job_postings SET posted_at = :postedAt WHERE id IN (:ids)"
                )
                    .setParameter("postedAt", postedAt)
                    .setParameter("ids", postings.map { it.id })
                    .executeUpdate()
                entityManager.clear()

                val pages = requestTwoSingleItemPages(field = "CREATED_AT", searchKeyword = "동시등록")

                assertThat(responseTitles(pages.first)).containsExactly("동시등록 둘째 공고")
                assertThat(responseTitles(pages.second)).containsExactly("동시등록 첫 공고")
            }

            @Test
            fun `SALARY 커서는 급여가 같아도 id 역순으로 이어서 조회한다`() {
                listOf("동일급여 첫 공고", "동일급여 둘째 공고").forEach { title ->
                    entityManager.persist(TestFixtures.jobPosting(title = title, salaryMin = 70_000_000))
                }
                entityManager.flush()
                entityManager.clear()

                val pages = requestTwoSingleItemPages(field = "SALARY", searchKeyword = "동일급여")

                assertThat(responseTitles(pages.first)).containsExactly("동일급여 둘째 공고")
                assertThat(responseTitles(pages.second)).containsExactly("동일급여 첫 공고")
            }

            @Test
            fun `SALARY는 급여 미공개 공고를 제거하지 않고 마지막에 배치한다`() {
                entityManager.persist(
                    TestFixtures.jobPosting(title = "급여보존 공개 공고", salaryMin = 40_000_000)
                )
                entityManager.persist(
                    TestFixtures.jobPosting(title = "급여보존 미공개 공고", salaryMin = null)
                )
                entityManager.flush()
                entityManager.clear()

                val pages = requestTwoSingleItemPages(field = "SALARY", searchKeyword = "급여보존")

                assertThat(responseTitles(pages.first)).containsExactly("급여보존 공개 공고")
                assertThat(responseTitles(pages.second)).containsExactly("급여보존 미공개 공고")
            }

            @Test
            fun `기존 id 전용 커서는 기본 정렬에서 이어서 조회한다`() {
                val firstPage = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("field", "CREATED_AT")
                        .param("size", "1")
                )
                    .andExpect(status().isOk)
                    .andReturn()
                val firstBody = objectMapper.readTree(firstPage.response.contentAsString)
                val firstId = firstBody.get("content").first().get("id").asLong()
                val legacyCursor = Base64.getUrlEncoder().encodeToString(
                    "{\"id\":$firstId}".toByteArray(Charsets.UTF_8)
                )

                val secondPage = mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("field", "CREATED_AT")
                        .param("size", "1")
                        .param("cursor", legacyCursor)
                )
                    .andExpect(status().isOk)
                    .andReturn()

                assertThat(responseTitles(secondPage.response.contentAsString))
                    .containsExactly("대전 정규직 간호사")
            }

            @Test
            fun `기존 id 전용 커서를 다른 정렬에 사용하면 400을 반환한다`() {
                val legacyCursor = Base64.getUrlEncoder().encodeToString(
                    "{\"id\":1}".toByteArray(Charsets.UTF_8)
                )

                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("field", "SALARY")
                        .param("cursor", legacyCursor)
                )
                    .andExpect(status().isBadRequest)
                    .andExpect(jsonPath("$.message").value("유효하지 않은 커서입니다"))
            }

            @Test
            fun `비활성 공고 제외 확인`() {
                mockMvc.perform(
                    get("/api/v1/job-postings")
                        .param("searchKeyword", "비활성")
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.content").isArray)
                    .andExpect(jsonPath("$.content.length()").value(0))
            }
        }
    }

    private fun responseTitles(body: String): List<String> = objectMapper.readTree(body)
        .get("content")
        .map { it.get("wantedTitle").asText() }

    private fun requestTwoSingleItemPages(field: String, searchKeyword: String): Pair<String, String> {
        val firstPage = mockMvc.perform(
            get("/api/v1/job-postings")
                .param("field", field)
                .param("searchKeyword", searchKeyword)
                .param("size", "1")
        )
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString
        val cursor = objectMapper.readTree(firstPage).get("pageInfo").get("nextCursor").asText()
        val secondPage = mockMvc.perform(
            get("/api/v1/job-postings")
                .param("field", field)
                .param("searchKeyword", searchKeyword)
                .param("size", "1")
                .param("cursor", cursor)
        )
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString

        return firstPage to secondPage
    }

    @Nested
    @DisplayName("잡알리오 공고")
    inner class AlioJobPostings {

        private fun persistAlio(
            title: String,
            regionCodes: String = "R3010",
            hireTypeCodes: String = "R1010",
            duplicateOfId: Long? = null,
        ) = TestFixtures.alioJobPosting(
            title = title,
            regionCodes = regionCodes,
            hireTypeCodes = hireTypeCodes,
            duplicateOfId = duplicateOfId,
        ).also(entityManager::persist)

        private fun listedTitles(vararg params: Pair<String, String>, authorization: String? = null): List<String> {
            val request = get("/api/v1/job-postings").param("size", "50")
                .apply { params.forEach { (name, value) -> param(name, value) } }
                .apply { authorization?.let { header("Authorization", it) } }
            return responseTitles(mockMvc.perform(request).andExpect(status().isOk).andReturn().response.contentAsString)
        }

        @Test
        fun `잡알리오 공고는 출처와 잡알리오 공고 페이지 주소로 내려간다`() {
            val posting = persistAlio("잡알리오테스트 신규간호사 채용")
            entityManager.flush()
            entityManager.clear()

            mockMvc.perform(get("/api/v1/job-postings").param("searchKeyword", "잡알리오테스트"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].sourceType").value("ALIO"))
                .andExpect(jsonPath("$.content[0].wantedAuthNo").value(posting.wantedAuthNo))
                .andExpect(jsonPath("$.content[0].dtlRecrContUrl").value(posting.dtlRecrContUrl!!))
                .andExpect(jsonPath("$.content[0].jobsCd").doesNotExist())
                .andExpect(jsonPath("$.content[0].company.corpNm").value("국립중앙의료원"))

            mockMvc.perform(get("/api/v1/job-postings").param("searchKeyword", "서울 정규직 간호사"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content[0].sourceType").value("WORK24"))
        }

        @Test
        fun `고용24와 겹치는 잡알리오 공고는 목록에서 숨기고 북마크 목록과 상세 조회에서는 보여 준다`() {
            val work24 = TestFixtures.jobPosting(title = "잡알리오테스트 고용24 원본").also(entityManager::persist)
            entityManager.flush()
            val duplicate = persistAlio("잡알리오테스트 겹친 공고", duplicateOfId = work24.id)
            entityManager.persist(TestFixtures.jobBookmark(user1, duplicate))
            entityManager.flush()
            entityManager.clear()

            assertThat(listedTitles("searchKeyword" to "잡알리오테스트"))
                .containsExactly("잡알리오테스트 고용24 원본")
            assertThat(
                listedTitles(
                    "searchKeyword" to "잡알리오테스트",
                    "bookmarked" to "true",
                    authorization = authHeader(user1.id!!),
                )
            ).containsExactly("잡알리오테스트 겹친 공고")
            mockMvc.perform(get("/api/v1/job-postings/{id}", duplicate.id!!))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.sourceType").value("ALIO"))
        }

        @Test
        fun `지역 필터 - 잡알리오 지역 코드는 여러 지역과 전남광주 통합 지역을 모두 매칭한다`() {
            persistAlio("잡알리오테스트 서울부산", regionCodes = "R3010,R3014")
            persistAlio("잡알리오테스트 전남광주", regionCodes = "R3027")
            entityManager.flush()
            entityManager.clear()

            fun titlesIn(region: String) = listedTitles("searchKeyword" to "잡알리오테스트", "workRegions" to region)

            assertThat(titlesIn("BUSAN")).containsExactly("잡알리오테스트 서울부산")
            assertThat(titlesIn("GWANGJU")).containsExactly("잡알리오테스트 전남광주")
            assertThat(titlesIn("JEONNAM")).containsExactly("잡알리오테스트 전남광주")
            assertThat(titlesIn("DAEGU")).isEmpty()
        }

        @Test
        fun `고용형태 필터 - 잡알리오 무기계약직은 정규직, 비정규직은 계약직으로 매칭한다`() {
            persistAlio("잡알리오테스트 무기계약직", hireTypeCodes = "R1030")
            persistAlio("잡알리오테스트 비정규직", hireTypeCodes = "R1040")
            entityManager.flush()
            entityManager.clear()

            fun titlesOf(type: String) = listedTitles("searchKeyword" to "잡알리오테스트", "employmentTypes" to type)

            assertThat(titlesOf("FULL_TIME")).containsExactly("잡알리오테스트 무기계약직")
            assertThat(titlesOf("CONTRACT")).containsExactly("잡알리오테스트 비정규직")
            assertThat(titlesOf("PART_TIME")).isEmpty()
        }
    }

    @Nested
    @DisplayName("병원 채용 페이지 공고")
    inner class HospitalJobPostings {

        private fun listedTitles(vararg params: Pair<String, String>): List<String> {
            val request = get("/api/v1/job-postings").param("size", "50").param("searchKeyword", "병원공고테스트")
                .apply { params.forEach { (name, value) -> param(name, value) } }
            return responseTitles(mockMvc.perform(request).andExpect(status().isOk).andReturn().response.contentAsString)
        }

        @Test
        fun `병원 공고는 출처와 병원 공고 주소로 내려가고, 우선 출처와 겹치면 목록에서 빠진다`() {
            val original = TestFixtures.jobPosting(title = "병원공고테스트 고용24 원본", companyName = "듀잇대학교병원")
                .also(entityManager::persist)
            entityManager.flush()
            val posting = TestFixtures.hospitalJobPosting(title = "병원공고테스트 신규간호사", expiresAt = null)
                .also(entityManager::persist)
            TestFixtures.hospitalJobPosting(title = "병원공고테스트 겹친 공고", duplicateOfId = original.id)
                .also(entityManager::persist)
            entityManager.flush()
            entityManager.clear()

            assertThat(listedTitles()).containsExactlyInAnyOrder("병원공고테스트 고용24 원본", "병원공고테스트 신규간호사")
            mockMvc.perform(get("/api/v1/job-postings/{id}", posting.id))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.sourceType").value("HOSPITAL"))
                .andExpect(jsonPath("$.wantedAuthNo").value(posting.wantedAuthNo))
                .andExpect(jsonPath("$.dtlRecrContUrl").value(posting.dtlRecrContUrl!!))
                .andExpect(jsonPath("$.receiptCloseDt").value("채용시까지"))
                .andExpect(jsonPath("$.postedAtEstimated").value(false))
        }

        @Test
        fun `지역 필터 - 병원 공고는 시도 두 자리 코드로, 코드가 없으면 주소로 매칭한다`() {
            TestFixtures.hospitalJobPosting(title = "병원공고테스트 서울", regionCode = "11").also(entityManager::persist)
            TestFixtures.hospitalJobPosting(title = "병원공고테스트 강원", address = "강원특별자치도 춘천시 백령로 156", regionCode = "51")
                .also(entityManager::persist)
            TestFixtures.hospitalJobPosting(title = "병원공고테스트 코드 없는 전북", address = "전북특별자치도 전주시 덕진구 건지로 20", regionCode = null)
                .also(entityManager::persist)
            entityManager.flush()
            entityManager.clear()

            fun titlesIn(region: String) = listedTitles("workRegions" to region)

            assertThat(titlesIn("SEOUL")).containsExactly("병원공고테스트 서울")
            assertThat(titlesIn("GANGWON")).containsExactly("병원공고테스트 강원")
            assertThat(titlesIn("JEONBUK")).containsExactly("병원공고테스트 코드 없는 전북")
            assertThat(titlesIn("BUSAN")).isEmpty()
        }

        @Test
        fun `고용형태 필터 - 병원 공고는 고용형태 이름으로 매칭하고 임시직은 계약직이다`() {
            TestFixtures.hospitalJobPosting(title = "병원공고테스트 정규직·계약직", employmentTypes = "정규직, 계약직")
                .also(entityManager::persist)
            TestFixtures.hospitalJobPosting(title = "병원공고테스트 임시직", employmentTypes = "임시직").also(entityManager::persist)
            TestFixtures.hospitalJobPosting(title = "병원공고테스트 시간제", employmentTypes = "시간제").also(entityManager::persist)
            entityManager.flush()
            entityManager.clear()

            fun titlesOf(type: String) = listedTitles("employmentTypes" to type)

            assertThat(titlesOf("FULL_TIME")).containsExactly("병원공고테스트 정규직·계약직")
            assertThat(titlesOf("CONTRACT")).containsExactlyInAnyOrder("병원공고테스트 정규직·계약직", "병원공고테스트 임시직")
            assertThat(titlesOf("PART_TIME")).containsExactly("병원공고테스트 시간제")
        }
    }

    @Nested
    @DisplayName("GET /api/v1/job-postings/calendar")
    inner class GetCalendarJobPostings {

        @BeforeEach
        fun setUpCalendarPostings() {
            fun persist(
                title: String,
                postedAt: LocalDateTime,
                expiresAt: LocalDateTime?,
                closeType: CloseType = CloseType.FIXED,
                jobsCd: String = "304000",
                isActive: Boolean = true,
            ) = TestFixtures.jobPosting(
                title = title,
                companyName = "달력테스트병원",
                jobsCd = jobsCd,
                postedAt = postedAt,
                expiresAt = expiresAt,
                closeType = closeType,
                isActive = isActive,
            ).also(entityManager::persist)

            val postedInMarch = persist("달력테스트 3월 등록 4월 마감", march(10), LocalDateTime.of(2031, 4, 5, 0, 0))
            val closingInMarch = persist("달력테스트 2월 등록 3월 마감", LocalDateTime.of(2031, 2, 20, 0, 0), march(15))
            persist("달력테스트 3월 등록 채용시까지", march(12), null, closeType = CloseType.ON_HIRE)
            persist("달력테스트 2월 등록 4월 마감", LocalDateTime.of(2031, 2, 25, 0, 0), LocalDateTime.of(2031, 4, 30, 0, 0))
            persist("달력테스트 비활성", march(5), march(25), isActive = false)
            persist("달력테스트 간호조무사", march(6), march(26), jobsCd = "307500")
            entityManager.flush()
            val duplicate = TestFixtures.alioJobPosting(
                title = "달력테스트 겹친 잡알리오",
                postedAt = march(11),
                expiresAt = LocalDateTime.of(2031, 4, 5, 0, 0),
                duplicateOfId = postedInMarch.id,
            ).also(entityManager::persist)

            entityManager.persist(TestFixtures.jobBookmark(user1, closingInMarch))
            entityManager.persist(TestFixtures.jobBookmark(user1, duplicate))
            entityManager.flush()
            entityManager.clear()
        }

        private fun march(day: Int): LocalDateTime = LocalDateTime.of(2031, 3, day, 0, 0)

        private fun calendar(month: Int, vararg params: Pair<String, String>, userId: Long? = null) =
            mockMvc.perform(
                get("/api/v1/job-postings/calendar")
                    .param("year", "2031")
                    .param("month", month.toString())
                    .apply { params.forEach { (name, value) -> param(name, value) } }
                    .apply { userId?.let { header("Authorization", authHeader(it)) } }
            ).andDo(print())

        @Test
        fun `등록일이나 마감일이 그 달에 있는 공고를 등록일 순으로 - 비활성·간호조무사·겹친 잡알리오 공고는 빠진다`() {
            calendar(3)
                .andExpect(status().isOk)
                .andExpect(
                    jsonPath("$[*].wantedTitle").value(
                        contains("달력테스트 2월 등록 3월 마감", "달력테스트 3월 등록 4월 마감", "달력테스트 3월 등록 채용시까지")
                    )
                )
                .andExpect(jsonPath("$[0].corpNm").value("달력테스트병원"))
                .andExpect(jsonPath("$[0].sourceType").value("WORK24"))
                .andExpect(jsonPath("$[0].postedAt").value("2031-02-20T00:00:00"))
                .andExpect(jsonPath("$[0].expiresAt").value("2031-03-15T00:00:00"))
                .andExpect(jsonPath("$[2].expiresAt").doesNotExist())
                .andExpect(jsonPath("$[2].receiptCloseDt").value("채용시까지"))
                .andExpect(jsonPath("$[*].isBookmarked").value(contains(false, false, false)))
        }

        @Test
        fun `마감일만 그 달에 있는 공고도 포함한다`() {
            calendar(4)
                .andExpect(status().isOk)
                .andExpect(jsonPath("$[*].wantedTitle").value(contains("달력테스트 2월 등록 4월 마감", "달력테스트 3월 등록 4월 마감")))
        }

        @Test
        fun `로그인하면 북마크한 공고에 isBookmarked=true`() {
            calendar(3, userId = user1.id!!)
                .andExpect(status().isOk)
                .andExpect(jsonPath("$[*].isBookmarked").value(contains(true, false, false)))
        }

        @Test
        fun `bookmarked=true 는 북마크한 공고만, 겹친 잡알리오 공고도 그대로 보여 준다`() {
            calendar(3, "bookmarked" to "true", userId = user1.id!!)
                .andExpect(status().isOk)
                .andExpect(jsonPath("$[*].wantedTitle").value(contains("달력테스트 2월 등록 3월 마감", "달력테스트 겹친 잡알리오")))
                .andExpect(jsonPath("$[*].isBookmarked").value(contains(true, true)))
        }

        @Test
        fun `bookmarked=true 를 로그인 없이 요청하면 401`() {
            calendar(3, "bookmarked" to "true")
                .andExpect(status().isUnauthorized)
        }

        @Test
        fun `월이 범위를 벗어나면 400`() {
            calendar(0)
                .andExpect(status().isBadRequest)
        }
    }

    @Nested
    @DisplayName("GET /api/v1/job-postings/{id}")
    inner class GetJobPostingDetail {

        @Test
        fun `상세 조회 성공`() {
            val posting = TestFixtures.jobPosting(
                title = "상세조회 테스트 공고",
                companyName = "상세조회병원",
            )
            entityManager.persist(posting)
            entityManager.flush()
            entityManager.clear()

            mockMvc.perform(get("/api/v1/job-postings/{id}", posting.id!!))
                .andDo(print())
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.id").value(posting.id!!.toInt()))
                .andExpect(jsonPath("$.wantedTitle").value("상세조회 테스트 공고"))
                .andExpect(jsonPath("$.company.corpNm").value("상세조회병원"))
                .andExpect(jsonPath("$.isBookmarked").value(false))
        }

        private fun save(posting: JobPosting): JobPosting = posting.also {
            entityManager.persist(it)
            entityManager.flush()
            entityManager.clear()
        }

        @Test
        fun `접수 시작일을 아는 공고는 그 날짜를, 모르는 공고는 null 을 준다`() {
            val known = save(TestFixtures.hospitalJobPosting().apply { applicationStartOn = LocalDate.of(2026, 12, 28) })
            val unknown = save(TestFixtures.jobPosting())

            mockMvc.perform(get("/api/v1/job-postings/{id}", known.id!!))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.applicationStartOn").value("2026-12-28"))
            mockMvc.perform(get("/api/v1/job-postings/{id}", unknown.id!!))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.applicationStartOn").value(null))
        }

        @Test
        fun `진행 중인 공고는 그 출처를 마지막으로 빠짐없이 읽은 때를 확인한 시각으로 준다`() {
            // 부분만 읽은 때(lastSyncedAt)는 모든 공고를 확인한 때가 아니다
            entityManager.persist(
                JobSyncState(
                    SourceType.HOSPITAL,
                    lastSyncedAt = LocalDateTime.of(2026, 12, 26, 14, 30),
                    lastFullSyncAt = LocalDateTime.of(2026, 12, 26, 6, 30),
                )
            )
            entityManager.persist(JobSyncState(SourceType.ALIO, lastSyncedAt = LocalDateTime.of(2026, 12, 26, 14, 30)))
            val attachments = listOf("https://example.com/a.hwp", "https://example.com/b.pdf")
            val hospital = save(TestFixtures.hospitalJobPosting().apply { corpAttachList += attachments })
            val closed = save(TestFixtures.hospitalJobPosting(isActive = false))
            val neverFullyRead = save(JobPosting(wantedAuthNo = "ALIO-900001", sourceType = SourceType.ALIO))
            val neverRead = save(TestFixtures.jobPosting())

            mockMvc.perform(get("/api/v1/job-postings/{id}", hospital.id!!))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.checkedAt").value("2026-12-26T06:30:00"))
                .andExpect(jsonPath("$.corpAttachList", contains(*attachments.toTypedArray())))
            for (posting in listOf(closed, neverFullyRead, neverRead)) {
                mockMvc.perform(get("/api/v1/job-postings/{id}", posting.id!!))
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.checkedAt").value(null))
            }
        }

        @Test
        fun `상세에서만 공고 글에서 읽은 전형 일정을 준다`() {
            val closesOn = LocalDate.now().plusDays(7)
            val notice = SelectionNotices.of(documentResultOn = closesOn.plusDays(3), finalResultOn = closesOn.plusDays(9))
            val written = save(SelectionNotices.posting(notice, closesOn))
            val unwritten = save(SelectionNotices.posting(closesOn = closesOn))

            mockMvc.perform(get("/api/v1/job-postings/{id}", written.id!!))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.selectionSchedule.documentResultOn").value(closesOn.plusDays(3).toString()))
                .andExpect(jsonPath("$.selectionSchedule.interviewOn").value(null))
                .andExpect(jsonPath("$.selectionSchedule.finalResultOn").value(closesOn.plusDays(9).toString()))
            mockMvc.perform(get("/api/v1/job-postings/{id}", unwritten.id!!))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.selectionSchedule").value(null))
            mockMvc.perform(get("/api/v1/job-postings"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content[*].id", hasItem(written.id!!.toInt())))
                .andExpect(jsonPath("$.content[*].selectionSchedule", everyItem(nullValue())))
        }

        @Test
        fun `존재하지 않는 ID 조회 시 404`() {
            mockMvc.perform(get("/api/v1/job-postings/{id}", 999999L))
                .andDo(print())
                .andExpect(status().isNotFound)
        }
    }
}
