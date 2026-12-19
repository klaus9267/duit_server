package duit.server.infrastructure.external.volunteer

import duit.server.domain.common.quota.ExternalApiQuota
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
import duit.server.infrastructure.external.volunteer.vms.VmsClient
import duit.server.infrastructure.external.volunteer.vms.VmsRecruitPageClient
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.core.io.ClassPathResource
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.time.LocalDate

class VmsClientTest {

    private fun resource(name: String) = ClassPathResource("volunteer/$name").getContentAsString(Charsets.UTF_8)

    private val emptyPage =
        "<response><header><resultCode>00</resultCode></header><body><items/><totalCount>0</totalCount></body></response>"

    @Nested
    inner class Recruitments {
        private lateinit var server: MockRestServiceServer
        private lateinit var client: VmsClient
        private val quota = mockk<ExternalApiQuota>(relaxed = true)

        @BeforeEach
        fun setUp() {
            every { quota.tryReserve(any(), any()) } returns true
            val builder = RestClient.builder().baseUrl(VmsClient.BASE_URL)
            server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build()
            client = VmsClient(serviceKey = "test-key", quota = quota, restClient = builder.build(), pacer = ExternalCallPacer(0), retryBackoffMillis = 0)
        }

        @Test
        fun `지역마다 모집 중 공고를 읽는다`() {
            VmsClient.AREA_CODES.forEach { area ->
                server.expect(ExpectedCount.once(), requestTo(startsWith("${VmsClient.BASE_URL}/getVollcolectionList")))
                    .andExpect(queryParam("areaCode", area))
                    .andExpect(queryParam("status", "1"))
                    .andRespond(withSuccess(if (area == "0101") resource("vms-list.xml") else emptyPage, MediaType.APPLICATION_XML))
            }

            val batch = client.fetchOpen(LocalDate.of(2026, 12, 20))

            server.verify()
            assertThat(batch.complete).isTrue()
            val listing = batch.listings.single()
            assertThat(listing.sourceId).isEqualTo("500122")
            assertThat(listing.organizationName).isEqualTo("테스트대학교병원")
            assertThat(listing.registrantCode).isEqualTo("C001")
            assertThat(listing.requestCode).isEqualTo("R001")
            assertThat(listing.region).isEqualTo(WorkRegion.SEOUL)
            assertThat(listing.recurring).isTrue()
            assertThat(listing.recruitCount).isEqualTo(5)
            assertThat(listing.appliedCount).isEqualTo(2)
            assertThat(listing.open).isTrue()
            assertThat(listing.sourceUrl).isEqualTo("${VmsClient.RECRUIT_URL}500122")
        }

        @Test
        fun `한 지역이 실패해도 나머지는 읽고 complete=false`() {
            VmsClient.AREA_CODES.forEach { area ->
                server.expect(ExpectedCount.once(), requestTo(startsWith("${VmsClient.BASE_URL}/getVollcolectionList")))
                    .andExpect(queryParam("areaCode", area))
                    .andRespond(
                        when (area) {
                            "0102" -> withStatus(HttpStatus.BAD_GATEWAY)
                            "0101" -> withSuccess(resource("vms-list.xml"), MediaType.APPLICATION_XML)
                            else -> withSuccess(emptyPage, MediaType.APPLICATION_XML)
                        }
                    )
            }

            val batch = client.fetchOpen(LocalDate.of(2026, 12, 20))

            assertThat(batch.complete).isFalse()
            assertThat(batch.listings).hasSize(1)
        }
    }

    @Nested
    inner class RecruitPage {
        @Test
        fun `모집글 페이지에서 상세를 읽는다 — 담당자 이름·메일은 읽지 않고 본문 메일은 가린다`() {
            val detail = VmsRecruitPageClient.parse(resource("vms-recruit-page.html"))!!

            assertThat(detail.organizationName).isEqualTo("테스트대학교병원")
            assertThat(detail.serviceField).isEqualTo("보건의료 - 병원 봉사")
            assertThat(detail.region).isEqualTo(WorkRegion.SEOUL)
            assertThat(detail.sigungu).isEqualTo("종로구")
            assertThat(detail.place).isEqualTo("본관 3층 병동")
            assertThat(detail.address).isEqualTo("서울특별시 종로구 대학로 101 테스트대학교병원")
            assertThat(detail.recruitStartDate).isEqualTo(LocalDate.of(2026, 12, 1))
            assertThat(detail.recruitEndDate).isEqualTo(LocalDate.of(2026, 12, 31))
            assertThat(detail.activityStartDate).isEqualTo(LocalDate.of(2027, 1, 2))
            assertThat(detail.activityEndDate).isEqualTo(LocalDate.of(2027, 2, 28))
            assertThat(detail.recurring).isTrue()
            assertThat(detail.online).isFalse()
            assertThat(detail.recruitCount).isEqualTo(10)
            assertThat(detail.appliedCount).isEqualTo(4)
            assertThat(detail.minAge).isEqualTo(19)
            assertThat(detail.maxAge).isNull()
            assertThat(detail.gender).isNull()
            assertThat(detail.requirements).isEqualTo("간호학과 학생 우대")
            assertThat(detail.preTraining).isNull()
            assertThat(detail.targetGroup).isEqualTo("입원 환자")
            assertThat(detail.closed).isFalse()
            assertThat(detail.content)
                .contains("병동 환자 식사 보조 봉사자를 모집합니다.")
                .contains("[이메일]")
                .doesNotContain("volunteer.desk@example.org")
                .doesNotContain("자원봉사활동일지")
                .doesNotContain("tracking")
            assertThat(detail.toString()).doesNotContain("홍길동")
        }

        @Test
        fun `모집완료 표시를 읽는다`() {
            val html = resource("vms-recruit-page.html").replace("모집중", "모집완료")

            assertThat(VmsRecruitPageClient.parse(html)!!.closed).isTrue()
        }

        @Test
        fun `모집글 표가 없으면(삭제된 글) null`() {
            assertThat(VmsRecruitPageClient.parse("<html><body><p>존재하지 않는 글입니다</p></body></html>")).isNull()
        }

        @Test
        fun `페이지를 불러와 읽는다, 404 는 Missing`() {
            val builder = RestClient.builder().baseUrl(VmsRecruitPageClient.BASE_URL)
            val server = MockRestServiceServer.bindTo(builder).build()
            val client = VmsRecruitPageClient(builder.build(), ExternalCallPacer(0))
            server.expect(requestTo("${VmsRecruitPageClient.BASE_URL}/partspace/recruitView.do?seq=500122"))
                .andRespond(withSuccess(resource("vms-recruit-page.html"), MediaType.TEXT_HTML))
            server.expect(requestTo("${VmsRecruitPageClient.BASE_URL}/partspace/recruitView.do?seq=1"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND))

            assertThat(client.fetchDetail("500122")).isInstanceOf(VolunteerDetailResult.Found::class.java)
            assertThat(client.fetchDetail("1")).isEqualTo(VolunteerDetailResult.Missing)
        }
    }
}
