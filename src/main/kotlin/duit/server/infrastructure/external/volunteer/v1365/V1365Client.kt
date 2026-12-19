package duit.server.infrastructure.external.volunteer.v1365

import duit.server.domain.common.quota.ExternalApi
import duit.server.domain.common.quota.ExternalApiQuota
import duit.server.domain.volunteer.dto.source.VolunteerDetail
import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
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
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 1365 자원봉사포털 봉사참여정보 API (공공데이터포털 15157582).
 *
 * - 목록 `getVltrSearchWordList`: 검색어 없이 부르면 지금 모집 중인 프로그램 전체(약 1만 건)를 1,000건씩 준다. 마감된 프로그램은 주지 않는다.
 * - 상세 `getVltrPartcptnItem`: 본문(1,000자에서 잘림), 좌표, 요일, 모집기관. 마감·삭제된 프로그램은 빈 응답이다.
 * - 동시에 부르면 HTTP 429 라 1초 간격으로 순서대로 부른다. 오퍼레이션마다 하루 1,000회 한도라 부르기 전에 [ExternalApiQuota] 에서 예약한다.
 * - 담당자 이름(nanmmbyNmAdmn)과 이메일은 읽지 않는다. 본문 속 이메일은 가린다.
 */
@Component
class V1365Client(
    @Value("\${api.volunteer.v1365-service-key:}") private val serviceKey: String,
    private val quota: ExternalApiQuota,
    private val restClient: RestClient = defaultRestClient(),
    private val pacer: ExternalCallPacer = ExternalCallPacer(CALL_INTERVAL_MILLIS),
    private val retryBackoffMillis: Long = RETRY_BACKOFF_MILLIS,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    val configured: Boolean get() = serviceKey.isNotBlank()

    /** 모집 중인 프로그램 전체. 한 쪽이라도 실패하면 complete=false (목록에 없는 공고를 마감하지 않는다) */
    fun fetchListings(today: LocalDate = LocalDate.now()): VolunteerListingBatch {
        if (!configured) return VolunteerListingBatch(VolunteerSource.V1365, emptyList(), complete = false)
        val rows = mutableListOf<Map<String, String>>()
        var total: Int? = null
        var complete = true
        for (pageNo in 1..MAX_PAGES) {
            val page = try {
                call(ExternalApi.V1365_LIST, LIST_PATH, mapOf("pageNo" to pageNo, "numOfRows" to PAGE_SIZE))
            } catch (e: Exception) {
                log.warn("1365 목록 {}쪽 실패: {}", pageNo, masked(e))
                complete = false
                break
            }
            if (total == null) total = page.totalCount
            rows += page.items
            if (page.items.size < PAGE_SIZE || (total != null && rows.size >= total)) break
            if (pageNo == MAX_PAGES) complete = false
        }
        val listings = rows.mapNotNull { toListing(it, today) }.distinctBy { it.sourceId }
        val consistent = total != null && listings.size >= total - TOTAL_COUNT_TOLERANCE
        if (complete && !consistent) log.warn("1365 목록 수가 맞지 않음: total={}, fetched={}", total, listings.size)
        return VolunteerListingBatch(VolunteerSource.V1365, listings, complete = complete && consistent)
    }

    fun fetchDetail(programId: String): VolunteerDetailResult {
        if (!configured) return VolunteerDetailResult.Missing
        val page = try {
            call(ExternalApi.V1365_DETAIL, DETAIL_PATH, mapOf("progrmRegistNo" to programId))
        } catch (_: QuotaExhausted) {
            return VolunteerDetailResult.QuotaExhausted
        }
        val item = page.items.firstOrNull()?.takeIf { it["progrmRegistNo"].orEmpty().isNotBlank() }
            ?: return VolunteerDetailResult.Missing
        return VolunteerDetailResult.Found(toDetail(item))
    }

    private fun call(api: ExternalApi, path: String, params: Map<String, Any>): DataGoKrXml.Page {
        repeat(MAX_ATTEMPTS) { attempt ->
            if (!quota.tryReserve(api)) throw QuotaExhausted()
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
                return DataGoKrXml.parse(requireNotNull(body) { "1365 응답 본문이 비어 있음" })
            } catch (e: QuotaExceededException) {
                quota.block(api)
                throw QuotaExhausted()
            } catch (e: HttpClientErrorException) {
                if (e.statusCode != HttpStatus.TOO_MANY_REQUESTS || attempt == MAX_ATTEMPTS - 1) throw e
                Thread.sleep(retryBackoffMillis * (attempt + 1))
            }
        }
        error("unreachable")
    }

    private fun toListing(row: Map<String, String>, today: LocalDate): VolunteerListing? {
        val id = row["progrmRegistNo"]?.takeIf(String::isNotBlank) ?: return null
        val title = row["progrmSj"]?.takeIf(String::isNotBlank) ?: return null
        val place = row["actPlace"].orNull()
        val registrant = row["nanmmbyNm"].orNull() ?: "1365"
        val status = row["progrmSttusSe"]
        return VolunteerListing(
            source = VolunteerSource.V1365,
            sourceId = id,
            title = VolunteerText.unescape(title),
            organizationName = registrant,
            registrantName = registrant,
            serviceField = row["srvcClCode"].orNull(),
            region = VolunteerRegions.ofSidoCode(row["sidoCd"]) ?: VolunteerRegions.ofText(place),
            districtCode = row["gugunCd"].orNull(),
            sigungu = VolunteerRegions.sigunguOf(place),
            place = place,
            recruitStartDate = date(row["noticeBgnde"]),
            recruitEndDate = date(row["noticeEndde"]),
            activityStartDate = date(row["progrmBgnde"]),
            activityEndDate = date(row["progrmEndde"]),
            activityStartTime = hour(row["actBeginTm"]),
            activityEndTime = hour(row["actEndTm"]),
            adultAllowed = flag(row["adultPosblAt"]),
            youthAllowed = flag(row["yngbgsPosblAt"]),
            // 1: 모집대기, 2: 모집중, 3: 모집완료 (정원이 차도 마감일까지 목록에 남는다)
            open = status == null || status in OPEN_STATUSES,
            sourceUrl = PROGRAM_URL + id,
        )
    }

    private fun toDetail(item: Map<String, String>): VolunteerDetail {
        val address = item["areaAddress1"].orNull() ?: item["postAdres"].orNull()
        val (latitude, longitude) = coordinates(item["areaLalo1"])
        return VolunteerDetail(
            organizationName = item["mnnstNm"].orNull(),
            serviceField = item["srvcClCode"].orNull(),
            region = VolunteerRegions.ofSidoCode(item["sidoCd"]) ?: VolunteerRegions.ofText(address),
            sigungu = VolunteerRegions.sigunguOf(address),
            place = item["actPlace"].orNull(),
            address = address,
            latitude = latitude,
            longitude = longitude,
            recruitStartDate = date(item["noticeBgnde"]),
            recruitEndDate = date(item["noticeEndde"]),
            activityStartDate = date(item["progrmBgnde"]),
            activityEndDate = date(item["progrmEndde"]),
            activityStartTime = hour(item["actBeginTm"]),
            activityEndTime = hour(item["actEndTm"]),
            weekdays = item["actWkdy"].orNull(),
            recruitCount = item["rcritNmpr"]?.toIntOrNull()?.takeIf { it > 0 },
            adultAllowed = flag(item["adultPosblAt"]),
            youthAllowed = flag(item["yngbgsPosblAt"]),
            groupAllowed = flag(item["grpPosblAt"]),
            familyAllowed = flag(item["familyPosblAt"]),
            content = VolunteerText.plain(item["progrmCn"])?.let(VolunteerText::maskEmails),
            contentTruncated = (item["progrmCn"]?.length ?: 0) >= CONTENT_LIMIT,
            phone = item["telno"].orNull(),
        )
    }

    private fun masked(e: Exception): String = e.toString().let { if (serviceKey.isBlank()) it else it.replace(serviceKey, "****") }

    private class QuotaExhausted : RuntimeException()

    companion object {
        const val BASE_URL = "https://apis.data.go.kr/1741000/volunteerPartcptnService"
        const val PROGRAM_URL = "https://www.1365.go.kr/vols/P9210/partcptn/timeCptn.do?type=show&progrmRegistNo="
        private const val LIST_PATH = "/getVltrSearchWordList"
        private const val DETAIL_PATH = "/getVltrPartcptnItem"
        private const val PAGE_SIZE = 1_000
        private const val MAX_PAGES = 30
        private const val MAX_ATTEMPTS = 3
        private const val CALL_INTERVAL_MILLIS = 1_000L
        private const val RETRY_BACKOFF_MILLIS = 3_000L
        private const val CONTENT_LIMIT = 1_000

        /** 목록을 받는 동안 새로 올라오거나 마감된 프로그램만큼 총수가 어긋날 수 있다 */
        private const val TOTAL_COUNT_TOLERANCE = 50
        private val OPEN_STATUSES = setOf("1", "2")
        private val DATE = DateTimeFormatter.BASIC_ISO_DATE

        private fun defaultRestClient(): RestClient = RestClient.builder()
            .baseUrl(BASE_URL)
            .requestFactory(
                JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build())
                    .apply { setReadTimeout(Duration.ofSeconds(60)) }
            )
            .build()

        private fun String?.orNull(): String? = this?.trim()?.takeIf(String::isNotEmpty)

        private fun date(value: String?): LocalDate? =
            value?.trim()?.takeIf { it.length == 8 }?.let { runCatching { LocalDate.parse(it, DATE) }.getOrNull() }

        private fun hour(value: String?): LocalTime? =
            value?.trim()?.toIntOrNull()?.takeIf { it in 0..24 }?.let { if (it == 24) LocalTime.MAX.withNano(0) else LocalTime.of(it, 0) }

        private fun flag(value: String?): Boolean? = when (value?.trim()?.uppercase()) {
            "Y" -> true
            "N" -> false
            else -> null
        }

        private fun coordinates(value: String?): Pair<Double?, Double?> {
            val parts = value?.split(',')?.mapNotNull { it.trim().toDoubleOrNull() }
            if (parts == null || parts.size != 2) return null to null
            val (latitude, longitude) = parts
            return if (latitude in 33.0..39.0 && longitude in 124.0..132.0) latitude to longitude else null to null
        }
    }
}
