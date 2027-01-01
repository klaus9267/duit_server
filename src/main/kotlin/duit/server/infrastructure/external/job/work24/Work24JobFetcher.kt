package duit.server.infrastructure.external.job.work24

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationContext
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.deser.std.StringDeserializer
import com.fasterxml.jackson.databind.module.SimpleModule
import com.fasterxml.jackson.dataformat.xml.XmlMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.SourceType
import duit.server.infrastructure.external.job.JobFetcher
import duit.server.infrastructure.external.job.dto.CompanyFetchResult
import duit.server.infrastructure.external.job.dto.JobFetchBatch
import duit.server.infrastructure.external.job.dto.JobFetchResult
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.util.HtmlUtils
import java.time.LocalDate
import java.time.LocalDateTime

@Component
class Work24JobFetcher(
    @Value("\${api.work24.auth-key:}") private val authKey: String,
    @Value("\${api.work24.list-page-limit:0}") private val listPageLimit: Int,
    @Value("\${api.work24.detail-limit:0}") private val detailLimit: Int,
    private val noticePage: Work24NoticePage,
) : JobFetcher {

    override val sourceType = SourceType.WORK24

    private val logger = LoggerFactory.getLogger(Work24JobFetcher::class.java)

    private val xmlMapper = XmlMapper().apply {
        registerKotlinModule()
        registerModule(SimpleModule().addDeserializer(String::class.java, UnescapedTextDeserializer))
        configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
    }

    private val restClient = RestClient.builder()
        .baseUrl("https://www.work24.go.kr")
        .build()

    companion object {
        private const val OCCUPATION_FILTER = "304000|304001|304002"
        private const val LIST_DISPLAY = 100
        private const val VETERINARY_INDUSTRY = "수의업"
        private const val NURSE = "간호사"
        private const val NURSING_ASSISTANT = "간호조무사"
        private const val MASS_CLOSED_COUNT = 20
        private const val MASS_CLOSED_RATIO = 0.3
    }

    /** 고용24는 글에 든 < > & 를 두 번 이스케이프해 보낸다. XML 을 읽은 뒤에도 "&lt;" 같은 글자가 남아 한 번 더 푼다 */
    private object UnescapedTextDeserializer : StringDeserializer() {
        private fun readResolve(): Any = UnescapedTextDeserializer

        override fun deserialize(parser: JsonParser, context: DeserializationContext): String? =
            super.deserialize(parser, context)?.let(HtmlUtils::htmlUnescape)
    }

    override fun fetchAll(): JobFetchBatch {
        if (authKey.isBlank()) {
            logger.warn("Work24 auth key is not configured. Skipping fetch.")
            return JobFetchBatch(emptyList(), emptySet(), isCompleteSnapshot = false)
        }

        val listSnapshot = fetchListAll()
        val listItems = listSnapshot.items
        if (listItems.isEmpty()) {
            return JobFetchBatch(
                postings = emptyList(),
                activeExternalIds = listSnapshot.activeExternalIds,
                isCompleteSnapshot = listSnapshot.isComplete,
            )
        }

        val targets = if (detailLimit > 0) listItems.take(detailLimit) else listItems
        logger.info("Work24 detail 조회 시작: {}/{}건", targets.size, listItems.size)

        val results = mutableListOf<JobFetchResult>()
        val confirmedNonTargetIds = mutableSetOf<String>()
        val closedIds = mutableSetOf<String>()
        var success = 0
        var skipped = 0

        targets.forEachIndexed { index, item ->
            val authNo = item.wantedAuthNo
            if (authNo.isNullOrBlank()) {
                skipped++
                return@forEachIndexed
            }
            if (noticePage.isClosed(authNo)) {
                closedIds += authNo
                skipped++
                return@forEachIndexed
            }

            val detail = runCatching { fetchDetail(authNo) }
                .onFailure { logger.warn("Work24 detail 에러 (건너뜀): wantedAuthNo={}", authNo, it) }
                .getOrNull()

            if (detail == null) {
                skipped++
            } else {
                val result = mergeListAndDetail(item, detail)
                if (isNurseTarget(result)) {
                    results.add(result)
                    success++
                } else {
                    confirmedNonTargetIds += authNo
                    skipped++
                }
            }

            val processed = index + 1
            if (processed % 50 == 0 || processed == targets.size) {
                logger.info("Work24 detail 진행 {}/{} (성공={}, 스킵={})", processed, targets.size, success, skipped)
            }
        }

        noticePage.forgetExcept(listSnapshot.activeExternalIds)
        logger.info(
            "Work24 수집 완료: list={}, 요청={}, 성공={}, 스킵={}, 비공개={}",
            listItems.size,
            targets.size,
            success,
            skipped,
            closedIds,
        )
        val withdrawnIds = if (isMassClosed(closedIds.size, targets.size)) emptySet() else closedIds
        return JobFetchBatch(
            postings = results,
            activeExternalIds = listSnapshot.activeExternalIds - confirmedNonTargetIds - withdrawnIds,
            isCompleteSnapshot = listSnapshot.isComplete,
        )
    }

    /** 많은 공고가 한꺼번에 비공개로 보이면 공고가 아니라 고용24 화면이 달라진 것이다. 내리지 않는다 */
    private fun isMassClosed(closed: Int, checked: Int): Boolean {
        if (closed <= MASS_CLOSED_COUNT || closed <= checked * MASS_CLOSED_RATIO) return false
        logger.warn("Work24 공고 {}건 중 {}건이 한꺼번에 비공개로 보여 내리지 않음. 공고 화면이 달라졌는지 확인 필요", checked, closed)
        return true
    }

    /** 회사가 직종을 간호사로 골랐어도 동물병원이거나 간호조무사만 찾는 공고는 간호사 공고가 아니다 */
    private fun isNurseTarget(result: JobFetchResult): Boolean =
        result.detail.jobsCd?.let(JobPosting.NURSE_TARGET_JOB_CODES::contains) == true &&
            result.company.indTpCdNm != VETERINARY_INDUSTRY &&
            !(namesOnlyAssistants(result.detail.certificate) && namesOnlyAssistants(result.detail.jobCont))

    private fun namesOnlyAssistants(text: String?): Boolean =
        text != null && NURSING_ASSISTANT in text && NURSE !in text

    private data class Work24ListSnapshot(
        val items: List<Work24ApiResponse.WantedItem>,
        val activeExternalIds: Set<String>,
        val isComplete: Boolean,
    )

    private fun fetchListAll(): Work24ListSnapshot {
        val results = mutableListOf<Work24ApiResponse.WantedItem>()
        val observedTotals = mutableSetOf<Long>()
        val pageCap = if (listPageLimit > 0) listPageLimit else Int.MAX_VALUE
        var startPage = 1
        var fetchFailed = false

        while (startPage <= pageCap) {
            val response = fetchPageWithRetry(startPage)
            if (response == null) {
                fetchFailed = true
                break
            }
            val items = response.wanted ?: emptyList()
            val total = response.total?.toLongOrNull()?.takeIf { it >= 0 }
            if (total == null) {
                logger.warn("Work24 list page {} total 값이 유효하지 않음: {}", startPage, response.total)
                fetchFailed = true
            } else {
                observedTotals += total
            }

            results.addAll(items)
            val fetched = results.size.toLong()
            logger.info("Work24 list page {}: 누적={}, total={}", startPage, fetched, total)

            if (total != null && fetched >= total) break
            if (items.isEmpty() || total == null) {
                fetchFailed = true
                break
            }
            startPage++
        }

        val activeExternalIds = results.mapNotNull { item ->
            item.wantedAuthNo?.takeIf(String::isNotBlank)
        }.toSet()
        val expectedTotal = observedTotals.singleOrNull()
        val isComplete = !fetchFailed &&
            expectedTotal != null &&
            activeExternalIds.size == results.size &&
            activeExternalIds.size.toLong() == expectedTotal

        if (!isComplete) {
            logger.warn(
                "Work24 active snapshot 불완전: fetched={}, uniqueIds={}, totals={}, pageCap={}, fetchFailed={}",
                results.size,
                activeExternalIds.size,
                observedTotals,
                pageCap,
                fetchFailed,
            )
        }

        return Work24ListSnapshot(results, activeExternalIds, isComplete)
    }

    private fun fetchPageWithRetry(startPage: Int): Work24ApiResponse? =
        fetchWithRetry("page $startPage fetch") { fetchListPage(startPage) }

    private fun fetchListPage(startPage: Int): Work24ApiResponse? {
        val body = restClient.get()
            .uri { builder ->
                builder.path("/cm/openApi/call/wk/callOpenApiSvcInfo210L01.do")
                    .queryParam("authKey", authKey)
                    .queryParam("callTp", "L")
                    .queryParam("returnType", "XML")
                    .queryParam("display", LIST_DISPLAY)
                    .queryParam("occupation", OCCUPATION_FILTER)
                    .queryParam("startPage", startPage)
                    .build()
            }
            .retrieve()
            .body(String::class.java) ?: return null

        return xmlMapper.readValue(stripNonXmlTags(body), Work24ApiResponse::class.java)
    }

    private fun fetchDetail(wantedAuthNo: String): Work24DetailResponse? =
        fetchWithRetry("상세 API (wantedAuthNo=$wantedAuthNo)") {
            val body = restClient.get()
                .uri { builder ->
                    builder.path("/cm/openApi/call/wk/callOpenApiSvcInfo210L01.do")
                        .queryParam("authKey", authKey)
                        .queryParam("callTp", "D")
                        .queryParam("returnType", "XML")
                        .queryParam("wantedAuthNo", wantedAuthNo)
                        .queryParam("infoSvc", "VALIDATION")
                        .build()
                }
                .retrieve()
                .body(String::class.java) ?: return@fetchWithRetry null

            val response = xmlMapper.readValue(stripNonXmlTags(body), Work24DetailResponse::class.java)
            if (response.wantedInfo == null && response.corpInfo == null) {
                logger.warn("Work24 detail 정보 없음: wantedAuthNo={}, message={}", wantedAuthNo, response.message)
                null
            } else {
                response
            }
        }

    private val xmlElementWhitelist = setOf(
        // 목록 API (callTp=L)
        "wantedRoot", "total", "startPage", "display", "wanted",
        "wantedAuthNo", "company", "busino", "indTpNm", "title", "salTpNm", "sal", "minSal", "maxSal",
        "region", "holidayTpNm", "minEdubg", "maxEdubg", "career",
        "regDt", "closeDt", "infoSvc", "wantedInfoUrl", "wantedMobileInfoUrl",
        "zipCd", "strtnmCd", "basicAddr", "detailAddr",
        "empTpCd", "jobsCd", "smodifyDtm",
        // 상세 API (callTp=D) — 루트/섹션
        "wantedDtl", "corpInfo", "wantedInfo", "empchargeInfo", "message", "messageCd",
        // 상세 corpInfo
        "corpNm", "reperNm", "totPsncnt", "capitalAmt", "yrSalesAmt", "indTpCdNm",
        "busiCont", "corpAddr", "homePg", "busiSize",
        // 상세 wantedInfo
        "jobsNm", "wantedTitle", "relJobsNm", "jobCont", "receiptCloseDt", "empTpNm",
        "collectPsncnt", "enterTpNm", "eduNm", "forLang", "major", "certificate",
        "mltsvcExcHope", "compAbl", "pfCond", "etcPfCond", "selMthd", "rcptMthd",
        "submitDoc", "etcHopeCont", "workRegion", "nearLine", "workdayWorkhrCont",
        "fourIns", "retirepay", "etcWelfare", "disableCvntl", "dtlRecrContUrl",
        "minEdubgIcd", "maxEdubgIcd", "regionCd", "enterTpCd", "salTpCd",
        "staAreaRegionCd", "lineCd", "staNmCd", "exitNoCd", "walkDistCd",
        // 상세 empchargeInfo
        "empChargerDpt", "contactTelno", "chargerFaxNo",
    )

    private val tagPattern = Regex("</?([a-zA-Z][a-zA-Z0-9]*)[^>]*>")

    private fun stripNonXmlTags(xml: String): String =
        tagPattern.replace(xml) { match ->
            if (match.groupValues[1] in xmlElementWhitelist) match.value else ""
        }

    private fun <T> fetchWithRetry(description: String, maxRetries: Int = 2, action: () -> T?): T? {
        repeat(maxRetries + 1) { attempt ->
            try {
                return action()
            } catch (e: Exception) {
                if (attempt == maxRetries) {
                    logger.warn("Work24 {} 실패", description, e)
                    return null
                }
                Thread.sleep(500L * (attempt + 1))
            }
        }
        return null
    }

    private fun mergeListAndDetail(
        listItem: Work24ApiResponse.WantedItem,
        detail: Work24DetailResponse,
    ): JobFetchResult {
        val info = detail.wantedInfo
        val corp = detail.corpInfo
        val charge = detail.empchargeInfo

        val receiptCloseDt = info?.receiptCloseDt ?: listItem.closeDt
        val isActive = determineIsActive(receiptCloseDt)
        val salaryDescription = info?.salTpNm ?: listItem.salTpNm
        val salaryAmount = Work24CodeMapper.parseSalary(listItem.minSal)
            ?: Work24CodeMapper.parseSalary(listItem.sal)
            ?: Work24CodeMapper.parseSalaryAmount(salaryDescription)

        val work24Detail = JobPostingWork24Detail(
            jobsNm = info?.jobsNm,
            wantedTitle = info?.wantedTitle ?: listItem.title,
            relJobsNm = info?.relJobsNm,
            jobCont = info?.jobCont,
            receiptCloseDt = receiptCloseDt,
            expiresAt = Work24CodeMapper.parseDate(receiptCloseDt),
            postedAt = Work24CodeMapper.parseDate(listItem.regDt),
            empTpNm = info?.empTpNm,
            collectPsncnt = info?.collectPsncnt,
            salTpNm = salaryDescription,
            salaryMin = Work24CodeMapper.annualizeSalary(salaryAmount, salaryDescription),
            enterTpNm = info?.enterTpNm,
            eduNm = info?.eduNm,
            forLang = info?.forLang,
            major = info?.major,
            certificate = info?.certificate,
            mltsvcExcHope = info?.mltsvcExcHope,
            compAbl = info?.compAbl,
            pfCond = info?.pfCond,
            etcPfCond = info?.etcPfCond,
            selMthd = info?.selMthd,
            rcptMthd = info?.rcptMthd,
            submitDoc = info?.submitDoc,
            etcHopeCont = info?.etcHopeCont,
            workRegion = info?.workRegion ?: listItem.region,
            nearLine = info?.nearLine,
            workdayWorkhrCont = info?.workdayWorkhrCont,
            fourIns = info?.fourIns,
            retirepay = info?.retirepay,
            etcWelfare = info?.etcWelfare,
            disableCvntl = info?.disableCvntl,
            // 상세 API 의 dtlRecrContUrl 은 모집 내용 글자만 나오는 주소라 지원할 수 있는 공고 화면 주소를 쓴다
            dtlRecrContUrl = Work24NoticePage.url(listItem.wantedAuthNo!!),
            jobsCd = info?.jobsCd ?: listItem.jobsCd,
            minEdubgIcd = info?.minEdubgIcd ?: listItem.minEdubg,
            maxEdubgIcd = info?.maxEdubgIcd ?: listItem.maxEdubg,
            regionCd = info?.regionCd,
            empTpCd = info?.empTpCd ?: listItem.empTpCd,
            enterTpCd = info?.enterTpCd,
            salTpCd = info?.salTpCd,
            staAreaRegionCd = info?.staAreaRegionCd,
            lineCd = info?.lineCd,
            staNmCd = info?.staNmCd,
            exitNoCd = info?.exitNoCd,
            walkDistCd = info?.walkDistCd,
            empChargerDpt = charge?.empChargerDpt,
            contactTelno = charge?.contactTelno,
            chargerFaxNo = charge?.chargerFaxNo,
        )

        val company = CompanyFetchResult(
            businessNumber = listItem.busino?.takeIf { it.isNotBlank() },
            corpNm = (corp?.corpNm ?: listItem.company)?.takeIf { it.isNotBlank() },
            reperNm = corp?.reperNm?.takeIf { it.isNotBlank() },
            totPsncnt = Work24CodeMapper.parseLongPrefix(corp?.totPsncnt),
            capitalAmt = Work24CodeMapper.parseLongPrefix(corp?.capitalAmt),
            yrSalesAmt = Work24CodeMapper.parseLongPrefix(corp?.yrSalesAmt),
            indTpCdNm = corp?.indTpCdNm?.takeIf { it.isNotBlank() },
            busiCont = corp?.busiCont?.takeIf { it.isNotBlank() },
            corpAddr = corp?.corpAddr?.takeIf { it.isNotBlank() },
            homePg = corp?.homePg?.takeIf { it.isNotBlank() },
            busiSize = corp?.busiSize?.takeIf { it.isNotBlank() },
        )

        return JobFetchResult(
            externalId = listItem.wantedAuthNo,
            isActive = isActive,
            detail = work24Detail,
            company = company,
        )
    }

    private fun determineIsActive(receiptCloseDt: String?): Boolean {
        val cleaned = receiptCloseDt?.trim().orEmpty()
        if (cleaned.isBlank()) return true
        if (cleaned.contains("채용시까지") || cleaned.contains("상시")) return true
        val parsed = Work24CodeMapper.parseDate(cleaned) ?: return true
        return !parsed.toLocalDate().isBefore(LocalDate.now())
    }
}
