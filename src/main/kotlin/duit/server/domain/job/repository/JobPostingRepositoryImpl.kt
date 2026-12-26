package duit.server.domain.job.repository

import com.querydsl.core.types.dsl.BooleanExpression
import com.querydsl.core.types.dsl.Expressions
import com.querydsl.core.types.dsl.NumberExpression
import com.querydsl.core.types.dsl.NumberPath
import com.querydsl.core.types.dsl.StringPath
import com.querydsl.jpa.JPAExpressions
import com.querydsl.jpa.impl.JPAQuery
import com.querydsl.jpa.impl.JPAQueryFactory
import duit.server.domain.job.dto.JobPostingCalendarResponse
import duit.server.domain.job.dto.JobPostingCursor
import duit.server.domain.job.dto.JobPostingCursorPaginationParam
import duit.server.domain.job.dto.JobPostingDuplicateCandidate
import duit.server.domain.job.dto.JobPostingFilterParam
import duit.server.domain.job.dto.JobPostingLocationQuery
import duit.server.domain.job.dto.JobPostingSortField
import duit.server.domain.job.dto.LocationPrecision
import duit.server.domain.job.entity.AddressLocationStatus
import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.EmploymentType
import duit.server.domain.job.entity.JobCareer
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobShiftTime
import duit.server.domain.job.entity.QAddressLocation
import duit.server.domain.job.entity.QCompany
import duit.server.domain.job.entity.QJobBookmark
import duit.server.domain.job.entity.QJobPosting
import duit.server.domain.job.entity.QJobPostingLocation
import duit.server.domain.job.entity.SourceType
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.job.service.UtmkPoint
import org.springframework.stereotype.Repository
import java.time.LocalDateTime
import java.time.YearMonth

@Repository
class JobPostingRepositoryImpl(
    private val queryFactory: JPAQueryFactory,
) : JobPostingRepositoryCustom {

    private val jobPosting = QJobPosting.jobPosting
    private val jobBookmark = QJobBookmark.jobBookmark
    private val jobCompany = QCompany.company
    private val jobPostingCompany = Expressions.path(Company::class.java, jobPosting, "company")
    private val jobPostingCompanyId = Expressions.numberPath(Long::class.javaObjectType, jobPostingCompany, "id")
    private val jobPostingLocation = QJobPostingLocation.jobPostingLocation
    private val addressLocation = QAddressLocation.addressLocation

    override fun findJobPostings(
        param: JobPostingCursorPaginationParam,
        currentUserId: Long?,
        cursor: JobPostingCursor?,
    ): List<JobPosting> {
        val location = param.locationQuery()

        return queryFactory.selectFrom(jobPosting)
            .matching(param, currentUserId)
            .apply { buildCursorCondition(cursor, location)?.let { where(it) } }
            .orderBy(
                *when (param.field) {
                    JobPostingSortField.CREATED_AT -> arrayOf(jobPosting.postedAt.desc(), jobPosting.id.desc())
                    JobPostingSortField.EXPIRES_AT -> arrayOf(
                        jobPosting.expiresAt.asc().nullsLast(),
                        jobPosting.id.desc(),
                    )
                    JobPostingSortField.SALARY -> arrayOf(
                        jobPosting.salaryMin.desc().nullsLast(),
                        jobPosting.id.desc(),
                    )
                    JobPostingSortField.DISTANCE -> arrayOf(
                        distanceBucket(requireNotNull(location) { "거리순 정렬에는 기준 위치가 필요합니다" }.origin).asc(),
                        jobPosting.id.desc(),
                    )
                }
            )
            .limit(param.size.toLong() + 1)
            .fetch()
    }

    override fun countJobPostings(filter: JobPostingFilterParam, currentUserId: Long?): Long =
        queryFactory.select(jobPosting.count()).from(jobPosting)
            .matching(filter, currentUserId)
            .fetchOne() ?: 0L

    // 목록과 개수가 함께 쓰는 노출 조건·필터. 조인은 모두 공고 하나에 한 행이라 개수가 부풀지 않는다
    private fun <T> JPAQuery<T>.matching(filter: JobPostingFilterParam, currentUserId: Long?): JPAQuery<T> {
        val bookmarkedOnly = filter.bookmarked && currentUserId != null
        val location = filter.locationQuery()
        if (bookmarkedOnly) {
            join(jobPosting.bookmarks, jobBookmark).on(jobBookmark.user().id.eq(currentUserId))
        }
        if (location != null) {
            join(jobPostingLocation).on(jobPostingLocation.jobPostingId.eq(jobPosting.id))
            join(jobPostingLocation.addressLocation(), addressLocation)
        }

        val conditions = mutableListOf<BooleanExpression?>()
        conditions += listedConditions(bookmarkedOnly)
        conditions += JobPostingListing.notExpired(jobPosting)

        filter.companyId?.let { conditions += jobPostingCompanyId.eq(it) }

        if (!filter.workRegions.isNullOrEmpty()) {
            conditions += buildWorkRegionCondition(filter.workRegions)
        }

        if (!filter.employmentTypes.isNullOrEmpty()) {
            conditions += buildEmploymentTypeCondition(filter.employmentTypes)
        }

        filter.educationLevel?.let {
            conditions += jobPosting.eduNm.containsIgnoreCase(it.displayName)
        }

        filter.salaryType?.let {
            conditions += jobPosting.salTpNm.containsIgnoreCase(it.displayName)
        }

        if (!filter.closeTypes.isNullOrEmpty()) {
            conditions += filter.closeTypes.map {
                when (it) {
                    CloseType.FIXED -> jobPosting.receiptCloseDt.isNotNull
                        .and(jobPosting.receiptCloseDt.containsIgnoreCase(CloseType.ON_HIRE_TEXT).not())
                        .and(jobPosting.receiptCloseDt.containsIgnoreCase(CloseType.ONGOING_TEXT).not())
                    CloseType.ON_HIRE -> jobPosting.receiptCloseDt.containsIgnoreCase(CloseType.ON_HIRE_TEXT)
                    CloseType.ONGOING -> jobPosting.receiptCloseDt.containsIgnoreCase(CloseType.ONGOING_TEXT)
                }
            }.reduceOrNull(BooleanExpression::or)
        }

        if (!filter.facilityTypes.isNullOrEmpty()) {
            conditions += jobPosting.facilityType.`in`(filter.facilityTypes)
        }

        if (!filter.careers.isNullOrEmpty()) {
            conditions += hasAnyBit(jobPosting.careerBits, JobCareer.bitsOf(filter.careers))
        }

        if (!filter.shifts.isNullOrEmpty()) {
            conditions += hasAnyBit(jobPosting.shiftBits, JobShiftTime.choiceBit(filter.shifts))
        }

        filter.searchKeyword?.let { keyword ->
            conditions += jobPosting.wantedTitle.containsIgnoreCase(keyword)
                .or(jobPosting.jobsNm.containsIgnoreCase(keyword))
                .or(jobPosting.jobCont.containsIgnoreCase(keyword))
                .or(
                    JPAExpressions
                        .selectOne()
                        .from(jobCompany)
                        .where(
                            jobCompany.id.eq(jobPostingCompanyId),
                            jobCompany.corpNm.containsIgnoreCase(keyword),
                        )
                        .exists()
                )
        }

        conditions += buildLocationCondition(location)

        return where(*conditions.filterNotNull().toTypedArray())
    }

    // H2 는 bitand 의 인자가 바인딩 파라미터면 타입을 정하지 못한다. 서버가 만든 정수라 식에 바로 적는다
    private fun hasAnyBit(column: NumberPath<Int>, bits: Int): BooleanExpression =
        Expressions.numberTemplate(Int::class.javaObjectType, "bitand({0}, $bits)", column).ne(0)

    // 목록과 노출 조건이 같다. 다만 달력은 지난 날짜도 그리므로 마감이 지난 공고를 빼지 않는다
    override fun findCalendarJobPostings(month: YearMonth, bookmarkedBy: Long?): List<JobPostingCalendarResponse> {
        val from = month.atDay(1).atStartOfDay()
        val until = month.plusMonths(1).atDay(1).atStartOfDay()

        return queryFactory
            .select(
                jobPosting.id,
                jobPosting.wantedTitle,
                jobCompany.corpNm,
                jobPosting.sourceType,
                jobPosting.receiptCloseDt,
                jobPosting.postedAt,
                jobPosting.expiresAt,
            )
            .from(jobPosting)
            .leftJoin(jobPosting.company(), jobCompany)
            .apply { bookmarkedBy?.let { join(jobPosting.bookmarks, jobBookmark).on(jobBookmark.user().id.eq(it)) } }
            .where(
                *listedConditions(bookmarkedOnly = bookmarkedBy != null).toTypedArray(),
                jobPosting.postedAt.goe(from).and(jobPosting.postedAt.lt(until))
                    .or(jobPosting.expiresAt.goe(from).and(jobPosting.expiresAt.lt(until))),
            )
            .orderBy(jobPosting.postedAt.asc(), jobPosting.id.asc())
            .fetch()
            .map { row ->
                JobPostingCalendarResponse(
                    id = row.get(jobPosting.id)!!,
                    wantedTitle = row.get(jobPosting.wantedTitle),
                    corpNm = row.get(jobCompany.corpNm),
                    sourceType = row.get(jobPosting.sourceType)!!,
                    receiptCloseDt = row.get(jobPosting.receiptCloseDt),
                    postedAt = row.get(jobPosting.postedAt)!!,
                    expiresAt = row.get(jobPosting.expiresAt),
                )
            }
    }

    // 목록·달력 공통 노출 조건 (회사의 진행 중 공고 수도 같은 기준 — JobPostingListing)
    private fun listedConditions(bookmarkedOnly: Boolean): List<BooleanExpression> =
        JobPostingListing.conditions(jobPosting, bookmarkedOnly)

    override fun findActiveDuplicateCandidates(sourceType: SourceType): List<JobPostingDuplicateCandidate> =
        fetchDuplicateCandidates(jobPosting.isActive.isTrue, jobPosting.sourceType.eq(sourceType))

    override fun findActiveDuplicateTargets(
        sourceTypes: Collection<SourceType>,
        expiresAts: Set<LocalDateTime>,
        postedFrom: LocalDateTime,
        postedTo: LocalDateTime,
        ids: Set<Long>,
    ): List<JobPostingDuplicateCandidate> {
        val openEnded = jobPosting.expiresAt.isNull.and(jobPosting.postedAt.between(postedFrom, postedTo))
        val deadlineMatched = expiresAts.takeIf { it.isNotEmpty() }
            ?.let { jobPosting.expiresAt.`in`(it).or(openEnded) }
            ?: openEnded
        val period = ids.takeIf { it.isNotEmpty() }
            ?.let { deadlineMatched.or(jobPosting.id.`in`(it)) }
            ?: deadlineMatched

        return fetchDuplicateCandidates(
            jobPosting.isActive.isTrue,
            jobPosting.sourceType.`in`(sourceTypes),
            // 목록에 없는 공고(간호사 직종이 아닌 고용24 공고)와 겹친다고 숨기면 공고가 앱에서 아예 사라진다
            JobPostingListing.nurseTarget(jobPosting),
            period,
        )
    }

    // 본문 TEXT 컬럼을 읽지 않도록 판정에 쓰는 컬럼만 고른다 (근무예정지는 짧은 주소라 함께 읽는다)
    private fun fetchDuplicateCandidates(vararg conditions: BooleanExpression): List<JobPostingDuplicateCandidate> =
        queryFactory
            .select(
                jobPosting.id,
                jobPosting.wantedTitle,
                jobCompany.corpNm,
                jobPosting.postedAt,
                jobPosting.expiresAt,
                jobPosting.duplicateOfId,
                jobPosting.duplicateHintIds,
                jobPosting.workRegion,
            )
            .from(jobPosting)
            .leftJoin(jobPosting.company(), jobCompany)
            .where(*conditions)
            .fetch()
            .map { row ->
                JobPostingDuplicateCandidate(
                    id = row.get(jobPosting.id)!!,
                    title = row.get(jobPosting.wantedTitle),
                    companyName = row.get(jobCompany.corpNm),
                    postedAt = row.get(jobPosting.postedAt)!!,
                    expiresAt = row.get(jobPosting.expiresAt),
                    duplicateOfId = row.get(jobPosting.duplicateOfId),
                    duplicateHintIds = row.get(jobPosting.duplicateHintIds).orEmpty(),
                    workRegion = row.get(jobPosting.workRegion),
                )
            }

    private fun buildWorkRegionCondition(workRegions: List<WorkRegion>): BooleanExpression? =
        workRegions.flatMap { region ->
            val codeConditions = workRegionCodePrefixes[region].orEmpty()
                .map { jobPosting.regionCd.startsWith(it) }
            val missingCodeCondition = jobPosting.regionCd.isNull.or(jobPosting.regionCd.eq(""))
            val textConditions = workRegionAliases[region].orEmpty()
                .map { missingCodeCondition.and(buildWorkRegionTextCondition(it)) }

            codeConditions + textConditions + listOfNotNull(
                buildMergedGwangjuJeonnamCondition(region),
                buildAlioCodeCondition(jobPosting.regionCd, alioWorkRegionCodes[region]),
            )
        }.reduceOrNull(BooleanExpression::or)

    // 고용24는 전남광주통합특별시 공고에 12로 시작하는 시군구 코드를 보낸다. 옛 광주 자치구만 광주, 나머지는 전남이다
    private fun buildMergedGwangjuJeonnamCondition(region: WorkRegion): BooleanExpression? = when (region) {
        WorkRegion.GWANGJU -> jobPosting.regionCd.`in`(mergedGwangjuDistrictCodes)
        WorkRegion.JEONNAM -> jobPosting.regionCd.startsWith(MERGED_GWANGJU_JEONNAM_PREFIX)
            .and(jobPosting.regionCd.notIn(mergedGwangjuDistrictCodes))
        else -> null
    }

    private fun buildEmploymentTypeCondition(employmentTypes: List<EmploymentType>): BooleanExpression? =
        employmentTypes.flatMap { employmentType ->
            val codeConditions = employmentTypeCodeValues[employmentType].orEmpty()
                .plus(employmentType.name)
                .map { jobPosting.empTpCd.equalsIgnoreCase(it) }
            val missingCodeCondition = jobPosting.empTpCd.isNull.or(jobPosting.empTpCd.eq(""))
            val textConditions = employmentTypeAliases[employmentType].orEmpty()
                .map { missingCodeCondition.and(jobPosting.empTpNm.containsIgnoreCase(it)) }

            codeConditions + textConditions +
                listOfNotNull(buildAlioCodeCondition(jobPosting.empTpCd, alioEmploymentTypeCodes[employmentType]))
        }.reduceOrNull(BooleanExpression::or)

    // 잡알리오 공고는 regionCd·empTpCd 에 잡알리오 코드 목록(쉼표 구분, 예: R3010,R3014)을 그대로 저장한다
    private fun buildAlioCodeCondition(column: StringPath, codes: List<String>?): BooleanExpression? =
        codes?.map(column::contains)
            ?.reduceOrNull(BooleanExpression::or)
            ?.let { jobPosting.sourceType.eq(SourceType.ALIO).and(it) }

    private fun buildWorkRegionTextCondition(alias: String): BooleanExpression =
        listOf(
            jobPosting.workRegion.startsWith(alias),
            jobPosting.workRegion.like("(_____)$alias%"),
            jobPosting.workRegion.like("(_____) $alias%"),
            jobPosting.workRegion.like("(_____)  $alias%"),
            jobPosting.workRegion.like("_____$alias%"),
            jobPosting.workRegion.like("_____ $alias%"),
            jobPosting.workRegion.like("_____  $alias%"),
        ).reduce(BooleanExpression::or)

    // 좌표를 찾은 공고만. 반경은 인덱스로 사각형을 먼저 좁히고 100m 구간으로 판정한다
    private fun buildLocationCondition(location: JobPostingLocationQuery?): BooleanExpression? {
        if (location == null) return null

        val resolved = addressLocation.status.eq(AddressLocationStatus.RESOLVED)
        val origin = location.origin
        val radius = location.radiusMeters ?: return resolved
        return resolved
            .and(addressLocation.utmkX.between((origin.x - radius).toInt(), (origin.x + radius).toInt()))
            .and(addressLocation.utmkY.between((origin.y - radius).toInt(), (origin.y + radius).toInt()))
            .and(distanceBucket(origin).lt((radius / LocationPrecision.METERS).toDouble()))
    }

    // LocationPrecision.bucketOf 와 같은 계산: floor(sqrt(정수 제곱합) / 100)
    private fun distanceBucket(origin: UtmkPoint): NumberExpression<Double> {
        val squaredDistance = Expressions.numberTemplate(
            Long::class.javaObjectType,
            "({0} - {1}) * ({0} - {1}) + ({2} - {3}) * ({2} - {3})",
            addressLocation.utmkX, origin.x, addressLocation.utmkY, origin.y,
        )
        return Expressions.numberTemplate(
            Double::class.javaObjectType,
            "floor(sqrt({0}) / {1})",
            squaredDistance, LocationPrecision.METERS.toDouble(),
        )
    }

    private fun buildCursorCondition(cursor: JobPostingCursor?, location: JobPostingLocationQuery?): BooleanExpression? {
        if (cursor == null) return null

        return when (cursor) {
            is JobPostingCursor.CreatedAtCursor -> {
                val postedAt = requireNotNull(cursor.postedAt) { "CREATED_AT 커서에 postedAt이 필요합니다" }
                jobPosting.postedAt.lt(postedAt)
                    .or(jobPosting.postedAt.eq(postedAt).and(jobPosting.id.lt(cursor.id)))
            }
            is JobPostingCursor.ExpiresAtCursor -> cursor.expiresAt?.let { expiresAt ->
                jobPosting.expiresAt.gt(expiresAt)
                    .or(jobPosting.expiresAt.eq(expiresAt).and(jobPosting.id.lt(cursor.id)))
                    .or(jobPosting.expiresAt.isNull)
            } ?: jobPosting.expiresAt.isNull.and(jobPosting.id.lt(cursor.id))
            is JobPostingCursor.SalaryCursor -> cursor.salaryMin?.let { salaryMin ->
                jobPosting.salaryMin.lt(salaryMin)
                    .or(jobPosting.salaryMin.eq(salaryMin).and(jobPosting.id.lt(cursor.id)))
                    .or(jobPosting.salaryMin.isNull)
            } ?: jobPosting.salaryMin.isNull.and(jobPosting.id.lt(cursor.id))
            is JobPostingCursor.DistanceCursor -> {
                val bucket = distanceBucket(requireNotNull(location) { "DISTANCE 커서에는 기준 위치가 필요합니다" }.origin)
                bucket.gt(cursor.bucket.toDouble())
                    .or(bucket.eq(cursor.bucket.toDouble()).and(jobPosting.id.lt(cursor.id)))
            }
        }
    }
}

private val workRegionCodePrefixes = mapOf(
    WorkRegion.SEOUL to listOf("11"),
    WorkRegion.BUSAN to listOf("26"),
    WorkRegion.DAEGU to listOf("27"),
    WorkRegion.INCHEON to listOf("28"),
    WorkRegion.GWANGJU to listOf("29"),
    WorkRegion.DAEJEON to listOf("30"),
    WorkRegion.ULSAN to listOf("31"),
    WorkRegion.SEJONG to listOf("36"),
    WorkRegion.GYEONGGI to listOf("41"),
    WorkRegion.GANGWON to listOf("42", "51"),
    WorkRegion.CHUNGBUK to listOf("43"),
    WorkRegion.CHUNGNAM to listOf("44"),
    WorkRegion.JEONBUK to listOf("45", "52"),
    WorkRegion.JEONNAM to listOf("46"),
    WorkRegion.GYEONGBUK to listOf("47"),
    WorkRegion.GYEONGNAM to listOf("48"),
    WorkRegion.JEJU to listOf("50"),
)

private const val MERGED_GWANGJU_JEONNAM_PREFIX = "12"

// 동구, 서구, 남구, 북구, 광산구 (2026-12-22 운영 공고에서 확인)
private val mergedGwangjuDistrictCodes = listOf("12210", "12240", "12270", "12300", "12330")

private val workRegionAliases = mapOf(
    WorkRegion.SEOUL to listOf("서울", "서울특별시"),
    WorkRegion.BUSAN to listOf("부산", "부산광역시"),
    WorkRegion.DAEGU to listOf("대구", "대구광역시"),
    WorkRegion.INCHEON to listOf("인천", "인천광역시"),
    WorkRegion.GWANGJU to listOf("광주", "광주광역시"),
    WorkRegion.DAEJEON to listOf("대전", "대전광역시"),
    WorkRegion.ULSAN to listOf("울산", "울산광역시"),
    WorkRegion.SEJONG to listOf("세종", "세종특별자치시"),
    WorkRegion.GYEONGGI to listOf("경기", "경기도"),
    WorkRegion.GANGWON to listOf("강원", "강원도", "강원특별자치도"),
    WorkRegion.CHUNGBUK to listOf("충북", "충청북도"),
    WorkRegion.CHUNGNAM to listOf("충남", "충청남도"),
    WorkRegion.JEONBUK to listOf("전북", "전라북도", "전북특별자치도"),
    WorkRegion.JEONNAM to listOf("전남", "전라남도"),
    WorkRegion.GYEONGBUK to listOf("경북", "경상북도"),
    WorkRegion.GYEONGNAM to listOf("경남", "경상남도"),
    WorkRegion.JEJU to listOf("제주", "제주도", "제주특별자치도"),
    WorkRegion.ETC to listOf("기타"),
)

// 고용24 11·21 은 기간의 정함이 없는·있는 근로계약의 시간(선택)제다. 정규직·계약직이면서 파트타임이기도 하다
private val employmentTypeCodeValues = mapOf(
    EmploymentType.FULL_TIME to listOf("10", "11"),
    EmploymentType.CONTRACT to listOf("20", "21"),
    EmploymentType.PART_TIME to listOf("11", "21"),
    EmploymentType.DISPATCH to listOf("4"),
)

private val employmentTypeAliases = mapOf(
    EmploymentType.FULL_TIME to listOf("정규직", "기간의 정함이 없는 근로계약"),
    EmploymentType.CONTRACT to listOf("계약직", "기간의 정함이 있는 근로계약", "임시직"),
    EmploymentType.PART_TIME to listOf("파트타임", "시간제", "아르바이트"),
    EmploymentType.DISPATCH to listOf("파견직"),
    EmploymentType.INTERN to listOf("인턴"),
    EmploymentType.ETC to listOf("기타"),
)

// 잡알리오 코드표 (공공데이터포털 15125273 코드 정의서). R3027 전남광주는 광주와 전남 양쪽에 포함한다
private val alioWorkRegionCodes = mapOf(
    WorkRegion.SEOUL to listOf("R3010"),
    WorkRegion.INCHEON to listOf("R3011"),
    WorkRegion.DAEJEON to listOf("R3012"),
    WorkRegion.DAEGU to listOf("R3013"),
    WorkRegion.BUSAN to listOf("R3014"),
    WorkRegion.GWANGJU to listOf("R3015", "R3027"),
    WorkRegion.ULSAN to listOf("R3016"),
    WorkRegion.GYEONGGI to listOf("R3017"),
    WorkRegion.GANGWON to listOf("R3018"),
    WorkRegion.CHUNGNAM to listOf("R3019"),
    WorkRegion.CHUNGBUK to listOf("R3020"),
    WorkRegion.GYEONGBUK to listOf("R3021"),
    WorkRegion.GYEONGNAM to listOf("R3022"),
    WorkRegion.JEONNAM to listOf("R3023", "R3027"),
    WorkRegion.JEONBUK to listOf("R3024"),
    WorkRegion.JEJU to listOf("R3025"),
    WorkRegion.SEJONG to listOf("R3026"),
    WorkRegion.ETC to listOf("R3030"),
)

// 무기계약직은 고용24의 "기간의 정함이 없는 근로계약"(10)과 같아 정규직으로 본다
private val alioEmploymentTypeCodes = mapOf(
    EmploymentType.FULL_TIME to listOf("R1010", "R1030"),
    EmploymentType.CONTRACT to listOf("R1040"),
    EmploymentType.INTERN to listOf("R1060", "R1070"),
)
