package duit.server.infrastructure.external.job.alio

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import duit.server.domain.job.entity.SourceType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withServerError
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import org.hamcrest.Matchers.startsWith

@DisplayName("AlioJobFetcher 단위 테스트")
class AlioJobFetcherTest {

    private lateinit var server: MockRestServiceServer
    private lateinit var fetcher: AlioJobFetcher

    private val today = LocalDate.now()
    private val objectMapper = jacksonObjectMapper()

    @BeforeEach
    fun setUp() {
        val builder = RestClient.builder().baseUrl(AlioJobFetcher.BASE_URL)
        server = MockRestServiceServer.bindTo(builder).build()
        fetcher = AlioJobFetcher(serviceKey = "test+key", restClient = builder.build())
    }

    private fun ymd(date: LocalDate) = date.format(DateTimeFormatter.BASIC_ISO_DATE)

    private fun recruitment(
        serialNumber: Long,
        title: String = "2027년 신규간호사(간호직 6급, 간호부) 채용 공고",
        endDate: LocalDate = today.plusDays(7),
        qualification: String = "간호사 면허 소지자",
    ) = mapOf(
        "recrutPblntSn" to serialNumber,
        "instNm" to "국립중앙의료원",
        "recrutPbancTtl" to "\t$title",
        "hireTypeLst" to "R1010,R1040",
        "hireTypeNmLst" to "정규직,비정규직",
        "workRgnLst" to "R3010,R3027",
        "workRgnNmLst" to "서울,전남광주",
        "recrutSeNm" to "신입+경력",
        "recrutNope" to 97,
        "pbancBgngYmd" to ymd(today.minusDays(3)),
        "pbancEndYmd" to ymd(endDate),
        "aplyQlfcCn" to qualification,
        "scrnprcdrMthdExpln" to "1. 서류전형\r\n2. 면접",
        "prefCondCn" to "없음",
        "prefCn" to "장애인, 보훈대상자 우대",
        "acbgCondNmLst" to "대졸(2~3년),대졸(4년)",
        "unknownField" to "무시",
    )

    private fun page(totalCount: Int, vararg items: Map<String, Any>, resultCode: Int = 200) =
        objectMapper.writeValueAsString(
            mapOf(
                "resultCode" to resultCode,
                "resultMsg" to "성공했습니다.",
                "totalCount" to totalCount,
                "result" to items.toList(),
            )
        )

    private fun expectPage(pageNo: Int, body: String) {
        server.expect(requestTo(startsWith("${AlioJobFetcher.BASE_URL}/list")))
            .andExpect(method(HttpMethod.GET))
            .andExpect(queryParam("serviceKey", "test%2Bkey"))
            .andExpect(queryParam("resultType", "json"))
            .andExpect(queryParam("ongoingYn", "Y"))
            .andExpect(queryParam("numOfRows", "1000"))
            .andExpect(queryParam("pageNo", pageNo.toString()))
            .andRespond(withSuccess(body, MediaType.APPLICATION_JSON))
    }

    @Test
    fun `진행 중 공고에서 간호사 공고만 골라 고용24 필드 구조로 옮긴다`() {
        expectPage(
            1,
            page(
                2,
                recruitment(306799),
                recruitment(306701, title = "무기계약직 간호조무사(간호부-인력풀) 채용 공고", qualification = "간호조무사 자격증 소지자"),
            ),
        )

        val batch = fetcher.fetchAll()

        server.verify()
        assertThat(fetcher.sourceType).isEqualTo(SourceType.ALIO)
        assertThat(batch.isCompleteSnapshot).isTrue()
        assertThat(batch.activeExternalIds).containsExactly("ALIO-306799")
        val result = batch.postings.single()
        assertThat(result.externalId).isEqualTo("ALIO-306799")
        assertThat(result.isActive).isTrue()
        assertThat(result.company.corpNm).isEqualTo("국립중앙의료원")
        assertThat(result.company.businessNumber).isNull()
        with(result.detail) {
            assertThat(jobsNm).isEqualTo("간호사")
            assertThat(jobsCd).isNull()
            assertThat(wantedTitle).isEqualTo("2027년 신규간호사(간호직 6급, 간호부) 채용 공고")
            assertThat(receiptCloseDt).isEqualTo(ymd(today.plusDays(7)))
            assertThat(expiresAt).isEqualTo(today.plusDays(7).atStartOfDay())
            assertThat(postedAt).isEqualTo(today.minusDays(3).atStartOfDay())
            assertThat(empTpNm).isEqualTo("정규직, 비정규직")
            assertThat(empTpCd).isEqualTo("R1010,R1040")
            assertThat(workRegion).isEqualTo("서울, 전남광주")
            assertThat(regionCd).isEqualTo("R3010,R3027")
            assertThat(collectPsncnt).isEqualTo("97")
            assertThat(enterTpNm).isEqualTo("신입+경력")
            assertThat(eduNm).isEqualTo("대졸(2~3년), 대졸(4년)")
            assertThat(certificate).isEqualTo("간호사 면허 소지자")
            assertThat(selMthd).isEqualTo("1. 서류전형\r\n2. 면접")
            assertThat(pfCond).isEqualTo("없음")
            assertThat(etcPfCond).isEqualTo("장애인, 보훈대상자 우대")
            assertThat(dtlRecrContUrl).isEqualTo("https://job.alio.go.kr/recruitview.do?idx=306799")
            assertThat(salTpNm).isNull()
        }
    }

    @Test
    fun `총 건수에 닿을 때까지 다음 페이지를 이어서 받는다`() {
        expectPage(1, page(3, recruitment(1), recruitment(2)))
        expectPage(2, page(3, recruitment(3)))

        val batch = fetcher.fetchAll()

        server.verify()
        assertThat(batch.isCompleteSnapshot).isTrue()
        assertThat(batch.activeExternalIds).containsExactlyInAnyOrder("ALIO-1", "ALIO-2", "ALIO-3")
    }

    @Test
    fun `페이지 사이에 총 건수가 바뀌면 불완전한 snapshot 이다`() {
        expectPage(1, page(3, recruitment(1), recruitment(2)))
        expectPage(2, page(2, recruitment(3)))

        assertThat(fetcher.fetchAll().isCompleteSnapshot).isFalse()
    }

    @Test
    fun `마감일이 지난 공고는 비활성으로 담는다`() {
        expectPage(1, page(1, recruitment(1, endDate = today.minusDays(1))))

        val batch = fetcher.fetchAll()

        assertThat(batch.postings.single().isActive).isFalse()
        assertThat(batch.activeExternalIds).containsExactly("ALIO-1")
    }

    @Test
    fun `응답 코드가 성공이 아니면 불완전한 snapshot 이다`() {
        server.expect(ExpectedCount.times(3), requestTo(startsWith("${AlioJobFetcher.BASE_URL}/list")))
            .andRespond(withSuccess(page(0, resultCode = 500), MediaType.APPLICATION_JSON))

        val batch = fetcher.fetchAll()

        server.verify()
        assertThat(batch.isCompleteSnapshot).isFalse()
        assertThat(batch.postings).isEmpty()
    }

    @Test
    fun `서버 오류는 재시도하고 끝내 실패하면 불완전한 snapshot 이다`() {
        server.expect(ExpectedCount.times(3), requestTo(startsWith("${AlioJobFetcher.BASE_URL}/list")))
            .andRespond(withServerError())

        val batch = fetcher.fetchAll()

        server.verify()
        assertThat(batch.isCompleteSnapshot).isFalse()
    }

    @Test
    fun `인증키가 없으면 호출하지 않는다`() {
        val builder = RestClient.builder().baseUrl(AlioJobFetcher.BASE_URL)
        val noCallServer = MockRestServiceServer.bindTo(builder).build()

        val batch = AlioJobFetcher(serviceKey = "", restClient = builder.build()).fetchAll()

        noCallServer.verify()
        assertThat(batch.isCompleteSnapshot).isFalse()
        assertThat(batch.postings).isEmpty()
    }
}
