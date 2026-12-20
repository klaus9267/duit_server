package duit.server.domain.eventtype.controller

import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.EventTypeFixtures
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.everyItem
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.emptyString
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@DisplayName("GET /api/v1/event-types - 행사 유형 목록")
class EventTypeControllerIntegrationTest : IntegrationTestSupport() {

    @Test
    fun `로그인 없이 기본 유형 11개를 보여 줄 순서대로 받는다`() {
        mockMvc.perform(get("/api/v1/event-types"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(11))
            .andExpect(jsonPath("$[*].code").value(EventTypeFixtures.BUILT_IN_NAMES.keys.toList()))
            .andExpect(jsonPath("$[*].name").value(EventTypeFixtures.BUILT_IN_NAMES.values.toList()))
            .andExpect(jsonPath("$[*].description").value(everyItem(not(emptyString()))))
            .andExpect(jsonPath("$[0].displayOrder").value(10))
            .andExpect(jsonPath("$[10].code").value("ETC"))
            .andExpect(jsonPath("$[0].legacyCode").doesNotExist())
    }

    @Test
    fun `ETag 와 캐시 기간을 준다`() {
        mockMvc.perform(get("/api/v1/event-types"))
            .andExpect(status().isOk)
            .andExpect(header().string(HttpHeaders.ETAG, org.hamcrest.Matchers.matchesPattern("\"[0-9a-f]{32}\"")))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=300")))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("public")))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("stale-while-revalidate=86400")))
    }

    @Test
    fun `가진 목록의 ETag 를 보내면 바뀌지 않았을 때 본문 없이 304 다`() {
        val etag = mockMvc.perform(get("/api/v1/event-types")).andReturn().response.getHeader(HttpHeaders.ETAG)!!

        val notModified = mockMvc.perform(get("/api/v1/event-types").header(HttpHeaders.IF_NONE_MATCH, etag))
            .andExpect(status().isNotModified)
            .andExpect(header().string(HttpHeaders.ETAG, etag))
            .andReturn()
        assertThat(notModified.response.contentAsByteArray).isEmpty()

        mockMvc.perform(get("/api/v1/event-types").header(HttpHeaders.IF_NONE_MATCH, "\"old\""))
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith("application/json"))
    }
}
