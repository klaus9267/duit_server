package duit.server.infrastructure.external.job.hospital

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import duit.server.domain.job.entity.SourceType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withServerError
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

@DisplayName("HospitalJobFetcher 단위 테스트")
class HospitalJobFetcherTest {

    private lateinit var server: MockRestServiceServer
    private lateinit var fetcher: HospitalJobFetcher

    private val kst = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 12, 15)
    private val objectMapper = jacksonObjectMapper()

    companion object {
        private const val BASE_URL = "https://surfer.example"
        private const val TOKEN = "test-token-0123456789abcdef0123456789abcdef"
        private const val ETAG = "\"sha256-abc\""
    }

    @BeforeEach
    fun setUp() {
        fetcher = fetcherWith(TOKEN)
    }

    private fun fetcherWith(token: String): HospitalJobFetcher {
        val builder = RestClient.builder().baseUrl(BASE_URL)
        server = MockRestServiceServer.bindTo(builder).build()
        return HospitalJobFetcher(
            token = token,
            baseUrl = BASE_URL,
            restClient = builder.build(),
            clock = Clock.fixed(today.atTime(10, 0).atZone(kst).toInstant(), kst),
        )
    }

    private fun posting(
        id: String = "HOSP-0123456789abcdef01234567",
        url: String = "https://www.amc.seoul.kr/recruit/view.do?id=1",
        deadlineKind: String = "fixed",
        applicationEnd: String? = "2026-12-20",
        visibleUntil: String = "2026-12-20",
        postedOn: String? = "2026-12-10",
        applicationStart: String? = "2026-12-11",
        firstSeenAt: String = "2026-12-11T00:30:00.000Z",
        hospital: Map<String, Any?>? = mapOf(
            "id" to "hjh_1",
            "name" to "서울아산병원",
            "officialName" to "재단법인아산사회복지재단서울아산병원",
            "regionCode" to "11",
            "region" to "서울 송파구",
            "address" to "서울특별시 송파구 올림픽로43길 88",
            "homepage" to "http://www.amc.seoul.kr/",
        ),
        sameAsDuitPostingIds: List<Long> = listOf(501L, 502L),
    ) = mapOf(
        "id" to id,
        "title" to " 2027년도 신규간호사 공개채용 ",
        "url" to url,
        "listUrl" to "https://www.amc.seoul.kr/recruit/list.do",
        "hospital" to hospital,
        "postedOn" to postedOn,
        "applicationStart" to applicationStart,
        "applicationEnd" to applicationEnd,
        "deadlineKind" to deadlineKind,
        "visibleUntil" to visibleUntil,
        "nurseRoles" to listOf("병동 간호사", "수술실 간호사", "병동 간호사"),
        "employmentTypes" to listOf("정규직"),
        "careerLevels" to listOf("신입", "경력"),
        "details" to mapOf(
            "headcount" to "3명",
            "workplace" to "본원 병동",
            "duties" to "입원 환자 간호",
            "requirements" to "간호사 면허 소지자",
            "preferences" to null,
            "workSchedule" to "3교대",
            "salary" to "내규에 따름",
            "selectionSteps" to "서류전형 → 면접",
            "applyMethod" to "홈페이지 온라인 접수",
            "documents" to "자기소개서",
        ),
        "sameAsDuitPostingIds" to sameAsDuitPostingIds,
        "firstSeenAt" to firstSeenAt,
        "publishedAt" to "2026-12-11T01:00:00.000Z",
        "updatedAt" to "2026-12-11T01:00:00.000Z",
        "unknownField" to "무시",
    )

    private fun snapshot(
        vararg postings: Map<String, Any?>,
        complete: Boolean = true,
        schemaVersion: String = HospitalJobFetcher.SCHEMA_VERSION,
        withdrawn: List<String>? = null,
    ) =
        objectMapper.writeValueAsString(
            mapOf(
                "schemaVersion" to schemaVersion,
                "generatedAt" to "2026-12-15T01:00:00.000Z",
                "complete" to complete,
                "lastCollectedAt" to "2026-12-15T00:50:00.000Z",
                "postings" to postings.toList(),
            ) + (withdrawn?.let { ids -> mapOf("withdrawn" to ids.map { mapOf("id" to it, "withdrawnAt" to "2026-12-15T00:40:00.000Z") }) } ?: emptyMap())
        )

    @Test
    fun `병원이 아닌 곳에서 일하는 공고는 그곳을 근무지로 둔다`() {
        fun at(id: String, workplace: Map<String, Any?>?) = posting(id = "HOSP-$id".padEnd(29, '0')) + mapOf("workplace" to workplace)
        expectSnapshot(
            snapshot(
                at("1", mapOf("name" to "광명소하검진센터", "address" to "경기도 광명시 소하로 190", "region" to "경기", "regionCode" to "41")),
                at("2", mapOf("name" to "수원종합건진센터", "address" to null, "region" to "경기", "regionCode" to "41")),
                at("3", mapOf("name" to "제2캠퍼스", "address" to "부산광역시 해운대구 해운대로 875", "region" to null, "regionCode" to null)),
                at("4", null),
            )
        )

        val batch = fetcher.fetchAll()

        assertThat(batch.postings.map { it.detail.workRegion to it.detail.regionCd }).containsExactly(
            "경기도 광명시 소하로 190" to "41",
            "경기 수원종합건진센터" to "41",
            "부산광역시 해운대구 해운대로 875" to null,
            "서울특별시 송파구 올림픽로43길 88" to "11",
        )
        // 회사 주소는 병원 그대로다
        assertThat(batch.postings.map { it.company.corpAddr }.toSet()).containsExactly("서울특별시 송파구 올림픽로43길 88")
    }

    private fun expectSnapshot(body: String, etag: String? = ETAG) {
        server.expect(requestTo("$BASE_URL${HospitalJobFetcher.PATH}"))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer $TOKEN"))
            .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
            .andExpect(headerDoesNotExist(HttpHeaders.IF_NONE_MATCH))
            .andRespond(
                withSuccess(body, MediaType.APPLICATION_JSON).apply { etag?.let { headers(HttpHeaders().apply { eTag = it }) } }
            )
    }

    @Test
    fun `공고를 고용24 필드 구조로 옮기고 같은 공고라고 알려 준 ID 를 넘긴다`() {
        expectSnapshot(snapshot(posting()))

        val batch = fetcher.fetchAll()

        server.verify()
        assertThat(fetcher.sourceType).isEqualTo(SourceType.HOSPITAL)
        assertThat(batch.isCompleteSnapshot).isTrue()
        assertThat(batch.activeExternalIds).containsExactly("HOSP-0123456789abcdef01234567")
        val result = batch.postings.single()
        assertThat(result.isActive).isTrue()
        assertThat(result.duplicateHintIds).containsExactly(501L, 502L)
        with(result.detail) {
            assertThat(jobsNm).isEqualTo("간호사")
            assertThat(wantedTitle).isEqualTo("2027년도 신규간호사 공개채용")
            assertThat(relJobsNm).isEqualTo("병동 간호사, 수술실 간호사")
            assertThat(jobCont).isEqualTo("근무지: 본원 병동\n입원 환자 간호")
            assertThat(receiptCloseDt).isEqualTo("20261220")
            assertThat(expiresAt).isEqualTo(LocalDate.of(2026, 12, 20).atStartOfDay())
            assertThat(postedAt).isEqualTo(LocalDate.of(2026, 12, 10).atStartOfDay())
            assertThat(postedAtEstimated).isFalse()
            assertThat(empTpNm).isEqualTo("정규직")
            assertThat(enterTpNm).isEqualTo("신입, 경력")
            assertThat(collectPsncnt).isEqualTo("3")
            assertThat(certificate).isEqualTo("간호사 면허 소지자")
            assertThat(pfCond).isNull()
            assertThat(workdayWorkhrCont).isEqualTo("3교대")
            assertThat(salTpNm).isEqualTo("내규에 따름")
            assertThat(selMthd).isEqualTo("서류전형 → 면접")
            assertThat(rcptMthd).isEqualTo("홈페이지 온라인 접수")
            assertThat(submitDoc).isEqualTo("자기소개서")
            assertThat(workRegion).isEqualTo("서울특별시 송파구 올림픽로43길 88")
            assertThat(regionCd).isEqualTo("11")
            assertThat(dtlRecrContUrl).isEqualTo("https://www.amc.seoul.kr/recruit/view.do?id=1")
            assertThat(jobsCd).isNull()
        }
        with(result.company) {
            assertThat(corpNm).isEqualTo("서울아산병원")
            assertThat(corpAddr).isEqualTo("서울특별시 송파구 올림픽로43길 88")
            assertThat(homePg).isEqualTo("http://www.amc.seoul.kr/")
            assertThat(businessNumber).isNull()
        }
    }

    @Test
    fun `마감일이 없는 공고는 마감 문구만 두고, 보여 줄 기한이 지나면 비활성으로 넘긴다`() {
        expectSnapshot(
            snapshot(
                posting(id = "HOSP-00000000000000000000000a", deadlineKind = "until_filled", applicationEnd = null, visibleUntil = "2027-01-20"),
                posting(id = "HOSP-00000000000000000000000b", deadlineKind = "always_open", applicationEnd = null, visibleUntil = "2026-12-29"),
                posting(id = "HOSP-00000000000000000000000c", deadlineKind = "unknown", applicationEnd = null, visibleUntil = "2026-12-14"),
            )
        )

        val results = fetcher.fetchAll().postings.associateBy { it.externalId.last() }

        assertThat(results.getValue('a').detail.receiptCloseDt).isEqualTo(HospitalJobFetcher.UNTIL_FILLED)
        assertThat(results.getValue('b').detail.receiptCloseDt).isEqualTo(HospitalJobFetcher.ALWAYS_OPEN)
        assertThat(results.getValue('c').detail.receiptCloseDt).isNull()
        assertThat(results.values.map { it.detail.expiresAt }).containsOnlyNulls()
        assertThat(results.getValue('a').isActive).isTrue()
        assertThat(results.getValue('c').isActive).isFalse()
    }

    @Test
    fun `등록일은 처음 본 날(한국 시간)보다 늦지 않다`() {
        expectSnapshot(
            snapshot(
                posting(id = "HOSP-00000000000000000000000a", postedOn = null, applicationStart = "2026-12-18"),
                posting(id = "HOSP-00000000000000000000000b", postedOn = null, applicationStart = null, firstSeenAt = "2026-12-12T16:00:00.000Z"),
            )
        )

        val results = fetcher.fetchAll().postings.associateBy { it.externalId.last() }

        assertThat(results.getValue('a').detail.postedAt).isEqualTo(LocalDate.of(2026, 12, 11).atStartOfDay())
        assertThat(results.getValue('b').detail.postedAt).isEqualTo(LocalDate.of(2026, 12, 13).atStartOfDay())
    }

    @Test
    fun `등록일도 접수 시작일도 없어 처음 본 날을 넣은 공고만 추정값으로 표시한다`() {
        expectSnapshot(
            snapshot(
                posting(id = "HOSP-00000000000000000000000a", postedOn = "2026-12-10", applicationStart = null),
                posting(id = "HOSP-00000000000000000000000b", postedOn = null, applicationStart = "2026-12-10"),
                posting(id = "HOSP-00000000000000000000000c", postedOn = null, applicationStart = null),
            )
        )

        val results = fetcher.fetchAll().postings.associateBy { it.externalId.last() }

        assertThat(results.mapValues { it.value.detail.postedAtEstimated })
            .isEqualTo(mapOf('a' to false, 'b' to false, 'c' to true))
    }

    @Test
    fun `접수 시작일을 넘기고, 없거나 읽을 수 없거나 마감보다 늦으면 모르는 것으로 둔다`() {
        val postings = listOf(
            posting(id = "HOSP-00000000000000000000000a", applicationStart = "2026-12-18"),
            posting(id = "HOSP-00000000000000000000000b", applicationStart = "2026-12-20"),
            posting(id = "HOSP-00000000000000000000000c", applicationStart = "2026-12-21"),
            posting(id = "HOSP-00000000000000000000000d", applicationStart = null),
            posting(id = "HOSP-00000000000000000000000e", applicationStart = "12월 18일"),
            posting(id = "HOSP-00000000000000000000000f", applicationStart = "2026-12-21", applicationEnd = null, deadlineKind = "until_filled"),
        )
        expectSnapshot(snapshot(*postings.toTypedArray()))

        val startOns = fetcher.fetchAll().postings
            .associate { it.externalId.last() to it.detail.applicationStartOn }

        assertThat(startOns).isEqualTo(
            mapOf(
                'a' to LocalDate.of(2026, 12, 18),
                'b' to LocalDate.of(2026, 12, 20),
                'c' to null,
                'd' to null,
                'e' to null,
                'f' to LocalDate.of(2026, 12, 21),
            )
        )
    }

    @Test
    fun `ID 를 읽을 수 없는 공고가 있으면 어떤 공고를 지킬지 모르니 불완전한 snapshot 으로 둔다`() {
        expectSnapshot(snapshot(posting(), posting(id = "HOSP-BAD")))

        val batch = fetcher.fetchAll()

        assertThat(batch.postings.map { it.externalId }).containsExactly("HOSP-0123456789abcdef01234567")
        assertThat(batch.isCompleteSnapshot).isFalse()
    }

    @Test
    fun `다른 값을 읽지 못한 공고는 갱신하지 않지만 내리지도 않고, 나머지 공고는 정합화한다`() {
        expectSnapshot(
            snapshot(
                posting(),
                posting(id = "HOSP-00000000000000000000000b", hospital = null),
                posting(id = "HOSP-00000000000000000000000c", visibleUntil = "언젠가"),
            )
        )

        val batch = fetcher.fetchAll()

        assertThat(batch.postings.map { it.externalId }).containsExactly("HOSP-0123456789abcdef01234567")
        assertThat(batch.activeExternalIds).containsExactlyInAnyOrder(
            "HOSP-0123456789abcdef01234567",
            "HOSP-00000000000000000000000b",
            "HOSP-00000000000000000000000c",
        )
        assertThat(batch.isCompleteSnapshot).isTrue()
    }

    @Test
    fun `다른 값을 읽지 못해도 보여 줄 기한이 지났다고 읽히는 공고는 지키지 않는다`() {
        expectSnapshot(
            snapshot(
                posting(),
                posting(id = "HOSP-00000000000000000000000b", hospital = null, visibleUntil = "2026-12-14"),
                posting(id = "HOSP-00000000000000000000000c", hospital = null, visibleUntil = "2026-12-15"),
            )
        )

        val batch = fetcher.fetchAll()

        assertThat(batch.activeExternalIds).containsExactlyInAnyOrder(
            "HOSP-0123456789abcdef01234567",
            "HOSP-00000000000000000000000c",
        )
    }

    @Test
    fun `게시 중단된 공고는 지우라고 넘기고, 공고에 함께 와도 반영하지 않는다`() {
        expectSnapshot(
            snapshot(
                posting(),
                posting(id = "HOSP-00000000000000000000000b"),
                withdrawn = listOf("HOSP-00000000000000000000000b", "HOSP-00000000000000000000000d", "HOSP-BAD"),
            )
        )

        val batch = fetcher.fetchAll()

        assertThat(batch.postings.map { it.externalId }).containsExactly("HOSP-0123456789abcdef01234567")
        assertThat(batch.activeExternalIds).containsExactly("HOSP-0123456789abcdef01234567")
        assertThat(batch.removedExternalIds).containsExactlyInAnyOrder(
            "HOSP-00000000000000000000000b",
            "HOSP-00000000000000000000000d",
        )
        assertThat(batch.isCompleteSnapshot).isTrue()
    }

    @Test
    fun `본문 주소를 쓸 수 없으면 목록 주소를 쓰고, URI 가 받지 않는 문자는 인코딩한다`() {
        expectSnapshot(
            snapshot(
                posting(id = "HOSP-00000000000000000000000a", url = "javascript:view(1)"),
                posting(id = "HOSP-00000000000000000000000b", url = "https://h.example/view.asp?no=12|3&q={간호}&r=[1]&p=50%"),
                posting(id = "HOSP-00000000000000000000000c", url = "https://h.example/view?id=" + "1".repeat(1000)),
            )
        )

        val batch = fetcher.fetchAll()
        val urls = batch.postings.associate { it.externalId.last() to it.detail.dtlRecrContUrl }

        assertThat(urls.getValue('a')).isEqualTo("https://www.amc.seoul.kr/recruit/list.do")
        assertThat(urls.getValue('b')).isEqualTo("https://h.example/view.asp?no=12%7C3&q=%7B간호%7D&r=%5B1%5D&p=50%25")
        assertThat(urls.getValue('c')).isEqualTo("https://www.amc.seoul.kr/recruit/list.do")
        assertThat(batch.isCompleteSnapshot).isTrue()
    }

    @Test
    fun `길이를 정하지 않은 컬럼에 들어갈 값은 255자로 자른다`() {
        val long = "가".repeat(300)
        expectSnapshot(
            snapshot(
                posting().toMutableMap().apply {
                    put("employmentTypes", List(10) { "정규직$it-" + "나".repeat(90) })
                    put("careerLevels", List(10) { "경력$it-" + "다".repeat(90) })
                    put("details", mapOf("headcount" to long, "salary" to long))
                    put("hospital", (get("hospital") as Map<*, *>) + ("name" to "라".repeat(300)))
                }
            )
        )

        val result = fetcher.fetchAll().postings.single()

        assertThat(result.detail.empTpNm).hasSize(255)
        assertThat(result.detail.enterTpNm).hasSize(255)
        assertThat(result.detail.collectPsncnt).isNull()
        assertThat(result.detail.salTpNm).hasSize(255)
        assertThat(result.company.corpNm).hasSize(255)
    }

    @Test
    fun `모집인원은 1 이상의 숫자만 넘기고 자리표시는 모름으로 둔다`() {
        val headcounts = listOf(
            "2명", "12", "약 50명", "간호직 8명: 촉탁 간호직 6명, 단시간 간호직 2명", "1명(예비합격자 2명)", "1,200명", "10명",
            "0명", "00명", "O명", "○명", "계약직 0명", "간호사 00명", "0", "약간명", "미정",
        )
        expectSnapshot(
            snapshot(
                *headcounts.mapIndexed { index, headcount ->
                    posting(id = "HOSP-%024x".format(index + 1)).toMutableMap().apply {
                        put("details", mapOf("headcount" to headcount))
                    }
                }.toTypedArray()
            )
        )

        val result = fetcher.fetchAll().postings.associate { it.externalId to it.detail.collectPsncnt }

        assertThat(headcounts.indices.map { result["HOSP-%024x".format(it + 1)] }).containsExactly(
            "2", "12", "50", "8", "1", "1200", "10",
            null, null, null, null, null, null, null, null, null,
        )
    }

    @Test
    fun `서퍼가 불완전하다고 알린 snapshot 은 그대로 불완전하다`() {
        expectSnapshot(snapshot(posting(), complete = false))

        assertThat(fetcher.fetchAll().isCompleteSnapshot).isFalse()
    }

    @Test
    fun `바뀐 게 없으면 직전 응답을 다시 쓴다`() {
        expectSnapshot(snapshot(posting()))
        server.expect(requestTo("$BASE_URL${HospitalJobFetcher.PATH}"))
            .andExpect(header(HttpHeaders.IF_NONE_MATCH, ETAG))
            .andRespond(withStatus(HttpStatus.NOT_MODIFIED).headers(HttpHeaders().apply { eTag = ETAG }))

        val first = fetcher.fetchAll()
        val second = fetcher.fetchAll()

        server.verify()
        assertThat(second).isEqualTo(first)
    }

    @Test
    fun `토큰이 없으면 요청하지 않는다`() {
        val unconfigured = fetcherWith("")

        val batch = unconfigured.fetchAll()

        server.verify()
        assertThat(batch.postings).isEmpty()
        assertThat(batch.isCompleteSnapshot).isFalse()
    }

    @Test
    fun `인증에 실패하면 다시 보내지 않고 알린다`() {
        server.expect(ExpectedCount.once(), requestTo("$BASE_URL${HospitalJobFetcher.PATH}"))
            .andRespond(withStatus(HttpStatus.UNAUTHORIZED))

        assertThatThrownBy { fetcher.fetchAll() }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("401")
            .hasMessageNotContaining(TOKEN)
        server.verify()
    }

    @Test
    fun `서버 오류는 두 번 더 시도하고 실패하면 불완전한 빈 snapshot 을 준다`() {
        server.expect(ExpectedCount.times(3), requestTo("$BASE_URL${HospitalJobFetcher.PATH}"))
            .andRespond(withServerError())

        val batch = fetcher.fetchAll()

        server.verify()
        assertThat(batch.postings).isEmpty()
        assertThat(batch.isCompleteSnapshot).isFalse()
    }

    @Test
    fun `형식이 다른 응답은 반영하지 않고 알린다`() {
        expectSnapshot(snapshot(posting(), schemaVersion = "hospital-job-postings-api.v2"))

        assertThatThrownBy { fetcher.fetchAll() }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("hospital-job-postings-api.v2")
    }
}
