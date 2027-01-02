package duit.server.application.exception

import duit.server.domain.common.dto.pagination.PaginationField
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.http.MediaType.APPLICATION_OCTET_STREAM_VALUE
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.Base64

/** 서버 오류는 운영 알림을 울린다. 누구나 잘못된 요청을 되풀이해 알림을 쏟아 낼 수 없어야 한다 */
@ExtendWith(OutputCaptureExtension::class)
@DisplayName("엉뚱하게 만든 요청")
class MalformedRequestTest : IntegrationTestSupport() {

    @AfterEach
    fun noServerError(output: CapturedOutput) {
        assertThat(output.all).doesNotContain("Server error")
    }

    @Test
    fun `질의 이름이 안쪽을 가리키면 무시하거나 400`() {
        listOf("/api/v2/events", "/api/v1/hosts", "/api/v1/job-postings", "/api/v1/volunteers").forEach { path ->
            listOf("page[0]", "size[3]", "page.x", "class.module.classLoader", "cursor[0]").forEach { name ->
                mockMvc.perform(get(path).param(name, "1")).andExpect(status().isOk)
            }
            listOf("typeCodes[300]", "workRegions[2147483647]", "categories[-1]", "types[", "page[0][0]", "page['a']").forEach { name ->
                refused(get(path).param(name, "1"))
            }
        }
    }

    @Test
    fun `목록은 이름을 되풀이하거나 대괄호를 붙여 보낸다`() {
        listOf(listOf("workRegions" to "SEOUL", "workRegions" to "BUSAN"), listOf("workRegions[]" to "SEOUL"), listOf("workRegions[0]" to "SEOUL", "workRegions[1]" to "BUSAN"))
            .forEach { query ->
                mockMvc.perform(query.fold(get("/api/v1/job-postings/count")) { request, (name, value) -> request.param(name, value) }).andExpect(status().isOk)
            }
    }

    @Test
    fun `목록의 빈 칸과 되풀이한 값은 버린다`() {
        mapOf(
            "/api/v1/job-postings" to listOf("workRegions" to "SEOUL", "employmentTypes" to "FULL_TIME", "closeTypes" to "FIXED", "facilityTypes" to "HOSPITAL", "careers" to "ENTRY", "shifts" to "DAY"),
            "/api/v1/job-postings/count" to listOf("workRegions" to "SEOUL", "employmentTypes" to "FULL_TIME"),
            "/api/v1/volunteers" to listOf("categories" to "NURSING", "regions" to "SEOUL", "dates" to "2027-01-02", "weekdays" to "MONDAY", "timeSlots" to "MORNING"),
            "/api/v2/events" to listOf("types" to "SEMINAR", "typeCodes" to "SEMINAR"),
        ).forEach { (path, lists) ->
            lists.forEach { (name, value) ->
                listOf(listOf(""), listOf(" "), listOf(","), listOf(value, ""), listOf("$value,,$value"), List(1_000) { value }, listOf(List(1_000) { value }.joinToString(","))).forEach { values ->
                    mockMvc.perform(get(path).param(name, *values.toTypedArray())).andExpect(status().isOk)
                }
            }
        }
        mockMvc.perform(delete("/api/v1/events/batch").param("eventIds", "1,,").header("Authorization", adminAuthHeader(givenAdmin()))).andExpect(status().isOk)
    }

    @Test
    fun `이미 있는 이름의 주최를 만들면 409`() {
        val admin = adminAuthHeader(givenAdmin())
        val create = { mockMvc.perform(multipart("/api/v1/hosts").param("name", "두 번 만든 주최").header("Authorization", admin)) }

        create().andExpect(status().isCreated)
        create().andExpect(status().isConflict)
    }

    @Test
    fun `아주 뒤의 페이지는 비어 있다`() {
        mockMvc.perform(get("/api/v1/hosts").param("page", "${Int.MAX_VALUE}")).andExpect(status().isOk).andExpect(jsonPath("$.content").isEmpty)
    }

    @Test
    fun `그 목록에 없는 기준으로 정렬하면 400`() {
        val admin = adminAuthHeader(givenAdmin())
        mapOf(
            "/api/v1/hosts" to setOf(PaginationField.ID, PaginationField.NAME),
            "/api/v1/users" to setOf(PaginationField.ID, PaginationField.CREATED_AT),
            "/api/v1/admin/user-reports" to setOf(PaginationField.ID, PaginationField.CREATED_AT),
            "/api/v1/bookmarks" to setOf(PaginationField.ID, PaginationField.CREATED_AT),
        ).forEach { (path, sortable) ->
            PaginationField.entries.forEach { field ->
                mockMvc.perform(get(path).param("field", field.name).header("Authorization", admin))
                    .andExpect(if (field in sortable) status().isOk else status().isBadRequest)
            }
        }
    }

    @Test
    fun `DB 가 다루지 못하는 날짜와 달은 400`() {
        listOf("+999999999-12-31", "-999999999-01-01", "9999-12-31", "0000-01-01", " ").forEach {
            refused(get("/api/v1/wake/mates").param("dutyDate", it).header("Authorization", authHeader(1)))
            refused(delete("/api/v1/meetups/{date}", it).header("Authorization", authHeader(1)))
        }
        refused(delete("/api/v1/ward/rosters/{month}", "+999999999-12").header("Authorization", authHeader(1)))
        refused(get("/api/v2/events").param("eventDateTo", "9999-12-31"))

        mockMvc.perform(get("/api/v2/events").param("eventDateFrom", "").param("eventDateTo", "2027-01-31")).andExpect(status().isOk)
    }

    @Test
    fun `본문에 적은 날짜도 같다`() {
        val admin = adminAuthHeader(givenAdmin())
        listOf("\"+999999999-12-31\"", "\"-999999999-01-01\"", "\"9999-12-31\"", "\"0000-01-01\"", "2147483647").forEach { date ->
            refused(post("/api/v1/wake/awake").contentType(APPLICATION_JSON).content("""{"dutyDate":$date,"kind":"WAKE","ringsAt":1}""").header("Authorization", authHeader(1)))
            refused(put("/api/v1/admin/plus/gifts/1").contentType(APPLICATION_JSON).content("""{"until":$date}""").header("Authorization", admin))
        }
        listOf("\"+10000-01-01T00:00:00\"", "\"9999-12-31T23:59:59\"").forEach { refused(submission("""{"title":"먼 행사","uri":"https://example.com","eventType":"SEMINAR","startAt":$it,"hosts":[{"name":"주최"}]}""")) }
    }

    @Test
    fun `꾸민 커서에 적은 날짜도 같다`() {
        mapOf(
            "/api/v2/events" to """{"type":"CREATED_AT","createdAt":[%d,12,31,0,0],"id":1}""",
            "/api/v1/job-postings" to """{"postedAt":[%d,12,31,0,0],"id":1}""",
            "/api/v1/volunteers" to """{"recruitEndDate":[%d,12,31],"id":1}""",
        ).forEach { (path, cursor) ->
            val withYear = { year: Int -> get(path).param("cursor", Base64.getUrlEncoder().encodeToString(cursor.format(year).toByteArray())) }
            listOf(999_999_999, 10_000, 0, -999_999_999).forEach { refused(withYear(it)) }
            // 마감일을 모르는 봉사의 마감일은 9999-12-31 로 저장한다
            mockMvc.perform(withYear(9999)).andExpect(status().isOk)
        }
    }

    @Test
    fun `종류를 적지 않은 파트의 본문도 똑같이 살핀다`() {
        refused(submission("""{"title":"빈 주최","uri":"https://example.com","eventType":"SEMINAR","startAt":"2027-02-01T09:00:00","hosts":[null]}"""))
    }

    @Test
    fun `빠뜨린 파트와 빈 이름은 400`() {
        refused(multipart("/api/v1/events").header("X-Forwarded-For", "203.0.113.74"))

        mockMvc.perform(multipart("/api/v1/hosts").param("name", " ").header("Authorization", adminAuthHeader(givenAdmin())))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.message").value("주최 기관명은 필수입니다"))
    }

    @Test
    fun `거절한 까닭에 서버의 클래스 이름을 적지 않는다`() {
        listOf("page" to "1x", "sortDirection" to "1x", "field" to "1x", "typeCodes" to "1".repeat(3)).forEach { (name, value) ->
            val answer = mockMvc.perform(get("/api/v1/events").param(name, value)).andReturn().response.getContentAsString(Charsets.UTF_8)
            assertThat(answer).doesNotContain("java.", "duit.server", "springframework")
        }
    }

    private fun givenAdmin(): Long {
        val user = TestFixtures.user(nickname = "관리자").also(entityManager::persist)
        entityManager.persist(TestFixtures.admin(user))
        entityManager.flush()
        return user.id!!
    }

    private fun submission(json: String) = multipart("/api/v1/events")
        .file(MockMultipartFile("data", "blob", APPLICATION_OCTET_STREAM_VALUE, json.toByteArray()))
        .header("X-Forwarded-For", "203.0.113.75")

    private fun refused(request: AbstractMockHttpServletRequestBuilder<*>) {
        mockMvc.perform(request).andExpect(status().isBadRequest).andExpect(jsonPath("$.code").isNotEmpty)
    }
}
