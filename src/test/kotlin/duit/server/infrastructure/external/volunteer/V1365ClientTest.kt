package duit.server.infrastructure.external.volunteer

import duit.server.domain.common.quota.ExternalApi
import duit.server.domain.common.quota.ExternalApiQuota
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
import duit.server.infrastructure.external.volunteer.v1365.V1365Client
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.core.io.ClassPathResource
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.time.LocalDate
import java.time.LocalTime

class V1365ClientTest {

    private lateinit var server: MockRestServiceServer
    private lateinit var client: V1365Client
    private val quota = mockk<ExternalApiQuota>(relaxed = true)

    @BeforeEach
    fun setUp() {
        every { quota.tryReserve(any(), any()) } returns true
        val builder = RestClient.builder().baseUrl(V1365Client.BASE_URL)
        server = MockRestServiceServer.bindTo(builder).build()
        client = V1365Client(
            serviceKey = "test+key",
            quota = quota,
            restClient = builder.build(),
            pacer = ExternalCallPacer(0),
            retryBackoffMillis = 0,
        )
    }

    private fun xml(name: String) = ClassPathResource("volunteer/$name").getContentAsString(Charsets.UTF_8)

    @Test
    fun `목록을 읽어 공고로 바꾼다 — 정원이 찬 프로그램은 마감, 번호 없는 행은 버린다`() {
        server.expect(requestTo(startsWith("${V1365Client.BASE_URL}/getVltrSearchWordList")))
            .andExpect(method(HttpMethod.GET))
            .andExpect(queryParam("serviceKey", "test%2Bkey"))
            .andExpect(queryParam("pageNo", "1"))
            .andRespond(withSuccess(xml("v1365-list.xml"), MediaType.APPLICATION_XML))

        val batch = client.fetchListings()

        server.verify()
        assertThat(batch.complete).isTrue()
        assertThat(batch.listings).hasSize(2)
        val open = batch.listings.first()
        assertThat(open.sourceId).isEqualTo("3516760")
        assertThat(open.title).isEqualTo("'사랑' 병동 식사보조 봉사")
        assertThat(open.organizationName).isEqualTo("테스트대학교병원")
        assertThat(open.region).isEqualTo(WorkRegion.SEOUL)
        assertThat(open.sigungu).isEqualTo("종로구")
        assertThat(open.recruitEndDate).isEqualTo(LocalDate.of(2026, 12, 31))
        assertThat(open.activityStartTime).isEqualTo(LocalTime.of(9, 0))
        assertThat(open.activityEndTime).isEqualTo(LocalTime.of(23, 59, 59))
        assertThat(open.youthAllowed).isFalse()
        assertThat(open.open).isTrue()
        assertThat(open.sourceUrl).endsWith("progrmRegistNo=3516760")
        assertThat(batch.listings[1].open).isFalse()
        verify(exactly = 1) { quota.tryReserve(ExternalApi.V1365_LIST, any()) }
    }

    @Test
    fun `상세 — 제어문자를 지우고 담당자 이름·메일은 읽지 않으며 본문 메일은 가린다`() {
        server.expect(requestTo(startsWith("${V1365Client.BASE_URL}/getVltrPartcptnItem")))
            .andExpect(queryParam("progrmRegistNo", "3516760"))
            .andRespond(withSuccess(xml("v1365-detail.xml"), MediaType.APPLICATION_XML))

        val detail = (client.fetchDetail("3516760") as VolunteerDetailResult.Found).detail

        assertThat(detail.organizationName).isEqualTo("테스트대학교병원 자원봉사센터")
        assertThat(detail.latitude).isEqualTo(37.5796)
        assertThat(detail.longitude).isEqualTo(126.9990)
        assertThat(detail.weekdays).isEqualTo("1111100")
        assertThat(detail.recruitCount).isEqualTo(5)
        assertThat(detail.content).isEqualTo("식사 보조\n문의 [이메일]")
        assertThat(detail.contentTruncated).isFalse()
        assertThat(detail.phone).isEqualTo("02-000-0000")
        assertThat(detail.toString()).doesNotContain("홍길동").doesNotContain("person@example.org")
    }

    @Test
    fun `마감·삭제된 프로그램은 Missing`() {
        server.expect(requestTo(startsWith("${V1365Client.BASE_URL}/getVltrPartcptnItem")))
            .andRespond(
                withSuccess(
                    "<response><header><resultCode>00</resultCode></header><body><items/><totalCount>0</totalCount></body></response>",
                    MediaType.APPLICATION_XML,
                )
            )

        assertThat(client.fetchDetail("1")).isEqualTo(VolunteerDetailResult.Missing)
    }

    @Test
    fun `429 는 잠시 뒤 다시 부른다`() {
        server.expect(ExpectedCount.once(), requestTo(startsWith("${V1365Client.BASE_URL}/getVltrPartcptnItem")))
            .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS))
        server.expect(ExpectedCount.once(), requestTo(startsWith("${V1365Client.BASE_URL}/getVltrPartcptnItem")))
            .andRespond(withSuccess(xml("v1365-detail.xml"), MediaType.APPLICATION_XML))

        assertThat(client.fetchDetail("3516760")).isInstanceOf(VolunteerDetailResult.Found::class.java)
        verify(exactly = 2) { quota.tryReserve(ExternalApi.V1365_DETAIL, any()) }
    }

    @Test
    fun `공급자가 한도 초과라 하면 오늘은 막고 QuotaExhausted`() {
        server.expect(requestTo(startsWith("${V1365Client.BASE_URL}/getVltrPartcptnItem")))
            .andRespond(withSuccess(xml("data-go-kr-quota.xml"), MediaType.APPLICATION_XML))

        assertThat(client.fetchDetail("3516760")).isEqualTo(VolunteerDetailResult.QuotaExhausted)
        verify { quota.block(ExternalApi.V1365_DETAIL, any()) }
    }

    @Test
    fun `예산을 다 쓰면 부르지 않는다`() {
        every { quota.tryReserve(ExternalApi.V1365_DETAIL, any()) } returns false

        assertThat(client.fetchDetail("3516760")).isEqualTo(VolunteerDetailResult.QuotaExhausted)
        server.verify()
    }

    @Test
    fun `목록 중간에 실패하면 complete=false (목록에 없는 공고를 마감하지 않는다)`() {
        server.expect(requestTo(startsWith("${V1365Client.BASE_URL}/getVltrSearchWordList")))
            .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR))

        val batch = client.fetchListings()

        assertThat(batch.complete).isFalse()
        assertThat(batch.listings).isEmpty()
    }

    @Test
    fun `키가 없으면 부르지 않는다`() {
        val unconfigured = V1365Client(serviceKey = "", quota = quota, pacer = ExternalCallPacer(0))

        assertThat(unconfigured.configured).isFalse()
        assertThat(unconfigured.fetchListings().complete).isFalse()
        assertThat(unconfigured.fetchDetail("1")).isEqualTo(VolunteerDetailResult.Missing)
    }
}
