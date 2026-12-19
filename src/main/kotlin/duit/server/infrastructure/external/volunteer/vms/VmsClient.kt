package duit.server.infrastructure.external.volunteer.vms

import duit.server.domain.common.quota.ExternalApi
import duit.server.domain.common.quota.ExternalApiQuota
import duit.server.domain.volunteer.dto.source.VolunteerListing
import duit.server.domain.volunteer.dto.source.VolunteerListingBatch
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.service.classify.VolunteerRegions
import duit.server.domain.volunteer.service.classify.VolunteerText
import duit.server.infrastructure.external.volunteer.DataGoKrXml
import duit.server.infrastructure.external.volunteer.ExternalCallPacer
import duit.server.infrastructure.external.volunteer.QuotaExceededException
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * VMS 사회복지자원봉사인증관리 API (공공데이터포털 15077681).
 *
 * - 모집 목록 `getVollcolectionList`: 등록일 구간 + 지역 코드가 있어야 한다. 지역마다 불러 합친다.
 *   status=1 모집중, status=2 모집완료 (마감 이력도 준다). 날짜·본문·링크는 없다 → 모집글 페이지([VmsRecruitPageClient])에서 읽는다.
 * - 센터 목록 `getCenterList`: 센터 종류·주소. 문서의 센터 종류 코드는 실제와 달라 쓰지 않는다.
 * - 오퍼레이션마다 하루 10,000회 한도.
 */
@Component
class VmsClient(
    @Value("\${api.volunteer.vms-service-key:}") private val serviceKey: String,
    private val quota: ExternalApiQuota,
    private val restClient: RestClient = defaultRestClient(),
    private val pacer: ExternalCallPacer = ExternalCallPacer(CALL_INTERVAL_MILLIS),
    private val retryBackoffMillis: Long = RETRY_BACKOFF_MILLIS,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    val configured: Boolean get() = serviceKey.isNotBlank()

    /** 모집 중 공고. 등록한 지 [OPEN_LOOKBACK_YEARS] 년이 넘은 공고는 받지 않는다 (2010년 공고도 "모집중" 으로 남아 있다) */
    fun fetchOpen(today: LocalDate = LocalDate.now()): VolunteerListingBatch =
        fetchRecruitments(STATUS_OPEN, today.minusYears(OPEN_LOOKBACK_YEARS), today.plusYears(1))

    /** [since] 이후 등록된 모집완료 공고 (기관별 모집 이력, 마감 뒤 최종 신청 인원) */
    fun fetchClosed(since: LocalDate, today: LocalDate = LocalDate.now()): VolunteerListingBatch =
        fetchRecruitments(STATUS_CLOSED, since, today.plusDays(1))

    fun fetchCenters(): VmsCenterBatch {
        if (!configured) return VmsCenterBatch(emptyList(), complete = false)
        val rows = mutableListOf<Map<String, String>>()
        var complete = true
        for (pageNo in 1..MAX_CENTER_PAGES) {
            val page = try {
                call(ExternalApi.VMS_CENTERS, CENTER_PATH, mapOf("pageNo" to pageNo, "numOfRows" to PAGE_SIZE))
            } catch (e: Exception) {
                log.warn("VMS 센터 {}쪽 실패: {}", pageNo, masked(e))
                complete = false
                break
            }
            rows += page.items
            if (page.items.size < PAGE_SIZE || (page.totalCount != null && rows.size >= page.totalCount)) break
            if (pageNo == MAX_CENTER_PAGES) complete = false
        }
        val centers = rows.mapNotNull { row ->
            val code = row["centCode"]?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            VmsCenter(
                code = code,
                name = VolunteerText.unescape(row["centName"].orEmpty()).ifBlank { code },
                typeName = row["centTypeName"]?.takeIf(String::isNotBlank),
                areaName = row["areaName"]?.takeIf(String::isNotBlank),
                address = listOfNotNull(row["addr"]?.takeIf(String::isNotBlank), row["addrDetail"]?.takeIf(String::isNotBlank))
                    .joinToString(" ").takeIf(String::isNotBlank),
                phone = row["telNum"]?.takeIf(String::isNotBlank),
            )
        }.distinctBy { it.code }
        return VmsCenterBatch(centers, complete)
    }

    private fun fetchRecruitments(status: String, from: LocalDate, to: LocalDate): VolunteerListingBatch {
        if (!configured) return VolunteerListingBatch(VolunteerSource.VMS, emptyList(), complete = false)
        val rows = mutableListOf<Map<String, String>>()
        var complete = true
        AREA_CODES.forEach { areaCode ->
            for (pageNo in 1..MAX_PAGES_PER_AREA) {
                val page = try {
                    call(
                        ExternalApi.VMS_LIST, RECRUIT_PATH,
                        mapOf(
                            "strDate" to from.format(DATE), "endDate" to to.format(DATE), "areaCode" to areaCode,
                            "status" to status, "numOfRows" to PAGE_SIZE, "pageNo" to pageNo,
                        ),
                    )
                } catch (e: Exception) {
                    log.warn("VMS 목록 지역 {} {}쪽 실패: {}", areaCode, pageNo, masked(e))
                    complete = false
                    return@forEach
                }
                rows += page.items
                if (page.items.size < PAGE_SIZE || (page.totalCount != null && pageNo * PAGE_SIZE >= page.totalCount)) break
                if (pageNo == MAX_PAGES_PER_AREA) complete = false
            }
        }
        val listings = rows.mapNotNull(::toListing).distinctBy { it.sourceId }
        return VolunteerListingBatch(VolunteerSource.VMS, listings, complete)
    }

    private fun call(api: ExternalApi, path: String, params: Map<String, Any>): DataGoKrXml.Page {
        repeat(MAX_ATTEMPTS) { attempt ->
            check(quota.tryReserve(api)) { "${api.displayName} 일일 예산을 다 썼습니다" }
            pacer.await()
            try {
                val body = restClient.get()
                    .uri { builder ->
                        builder.path(path).queryParam("serviceKey", "{serviceKey}")
                        params.forEach { (name, value) -> builder.queryParam(name, value) }
                        builder.build(serviceKey)
                    }
                    .retrieve()
                    .body(ByteArray::class.java)
                return DataGoKrXml.parse(requireNotNull(body) { "VMS 응답 본문이 비어 있음" })
            } catch (e: QuotaExceededException) {
                quota.block(api)
                throw e
            } catch (e: HttpClientErrorException) {
                if (e.statusCode != HttpStatus.TOO_MANY_REQUESTS || attempt == MAX_ATTEMPTS - 1) throw e
                Thread.sleep(retryBackoffMillis * (attempt + 1))
            }
        }
        error("unreachable")
    }

    private fun toListing(row: Map<String, String>): VolunteerListing? {
        val seq = row["seq"]?.takeIf(String::isNotBlank) ?: return null
        val title = row["title"]?.let(VolunteerText::unescape)?.takeIf(String::isNotBlank) ?: return null
        val center = row["centName"]?.let(VolunteerText::unescape)?.takeIf(String::isNotBlank)
        return VolunteerListing(
            source = VolunteerSource.VMS,
            sourceId = seq,
            title = title,
            organizationName = center ?: row["reqName"]?.let(VolunteerText::unescape) ?: "VMS",
            registrantName = center,
            registrantCode = row["centCode"]?.takeIf(String::isNotBlank),
            serviceField = row["actTypeName"]?.takeIf(String::isNotBlank),
            region = VolunteerRegions.ofText(row["areaName"]),
            place = row["place"]?.let(VolunteerText::unescape)?.takeIf(String::isNotBlank),
            recruitStartDate = row["regDate"]?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() },
            recurring = when (row["termType"]) {
                "1" -> true
                "2" -> false
                else -> null
            },
            recruitCount = row["reqCnt"]?.toIntOrNull()?.takeIf { it > 0 },
            appliedCount = row["partCnt"]?.toIntOrNull()?.takeIf { it >= 0 },
            youthAllowed = when (row["teenager"]) {
                "Y" -> true
                "N" -> false
                else -> null
            },
            open = row["status"] == STATUS_OPEN,
            sourceUrl = RECRUIT_URL + seq,
            requestCode = row["reqCode"]?.takeIf(String::isNotBlank),
        )
    }

    private fun masked(e: Exception): String = e.toString().let { if (serviceKey.isBlank()) it else it.replace(serviceKey, "****") }

    companion object {
        const val BASE_URL = "https://apis.data.go.kr/B460014/vmsdataview"
        const val RECRUIT_URL = "https://www.vms.or.kr/partspace/recruitView.do?seq="
        private const val RECRUIT_PATH = "/getVollcolectionList"
        private const val CENTER_PATH = "/getCenterList"
        private const val STATUS_OPEN = "1"
        private const val STATUS_CLOSED = "2"
        private const val PAGE_SIZE = 1_000
        private const val MAX_PAGES_PER_AREA = 30
        private const val MAX_CENTER_PAGES = 40
        private const val MAX_ATTEMPTS = 3
        private const val CALL_INTERVAL_MILLIS = 500L
        private const val RETRY_BACKOFF_MILLIS = 3_000L
        private const val OPEN_LOOKBACK_YEARS = 2L
        private val DATE = DateTimeFormatter.BASIC_ISO_DATE

        /**
         * 지역 코드. 0105(광주)와 0113(전남)은 2026년 통합 뒤 비어 있고, 통합 지역 전남광주는 0118 이다.
         * 센터 목록에 모르는 지역 이름이 나오면 수집이 알린다 (VolunteerSyncService).
         */
        val AREA_CODES = listOf(
            "0101", "0102", "0103", "0104", "0106", "0107", "0108", "0109", "0110", "0111", "0112",
            "0114", "0115", "0116", "0117", "0118",
        )

        /** [AREA_CODES] 가 다루는 지역 이름 (센터 목록의 areaName). "중앙" 은 지역이 없는 중앙 센터다 */
        val KNOWN_AREA_NAMES = setOf(
            "서울", "부산", "대구", "인천", "대전", "울산", "세종", "경기", "강원", "충북", "충남",
            "전북", "경북", "경남", "제주", "전남광주", "중앙",
        )

        private fun defaultRestClient(): RestClient = RestClient.builder()
            .baseUrl(BASE_URL)
            .requestFactory(
                JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build())
                    .apply { setReadTimeout(Duration.ofSeconds(60)) }
            )
            .build()
    }
}

data class VmsCenter(
    val code: String,
    val name: String,
    val typeName: String?,
    val areaName: String?,
    val address: String?,
    val phone: String?,
)

data class VmsCenterBatch(val centers: List<VmsCenter>, val complete: Boolean)
