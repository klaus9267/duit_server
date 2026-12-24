package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.ui.EntityKind
import duit.server.domain.assistant.ui.EntityRef
import duit.server.domain.common.dto.pagination.CursorPageResponse
import duit.server.domain.event.dto.EventCursorPaginationParam
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.service.EventService
import duit.server.domain.eventtype.service.EventTypeCatalog
import duit.server.domain.common.dto.pagination.PaginationField
import duit.server.domain.job.dto.CompanySearchParam
import duit.server.domain.job.dto.JobPostingCursorPaginationParam
import duit.server.domain.job.dto.JobPostingSortField
import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.EducationLevel
import duit.server.domain.job.entity.EmploymentType
import duit.server.domain.job.entity.FacilityType
import duit.server.domain.job.entity.JobCareer
import duit.server.domain.job.entity.JobShiftTime
import duit.server.domain.job.entity.SalaryType
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.job.service.CompanyService
import duit.server.domain.job.service.JobPostingService
import duit.server.domain.volunteer.dto.VolunteerFeedParam
import duit.server.domain.volunteer.dto.VolunteerSort
import duit.server.domain.volunteer.entity.TimeSlot
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerEligibility
import duit.server.domain.volunteer.service.VolunteerQueryService
import org.springframework.stereotype.Component
import java.time.DayOfWeek

private val json = JsonNodeFactory.instance

private const val DEFAULT_LIMIT = 8
private const val MAX_LIMIT = 20
private const val KEYWORD_MAX = 50

private fun <T> page(page: CursorPageResponse<T>, view: (T) -> ObjectNode): Pair<ObjectNode, Set<EntityRef>> {
    val items = page.content.map(view)
    val node = json.objectNode().apply {
        put("count", items.size)
        set<ObjectNode>("items", AssistantViews.list(items))
        page.pageInfo.nextCursor?.takeIf { page.pageInfo.hasNext }?.let { put("nextCursor", it) }
        if (items.isEmpty()) put("hint", "결과가 없습니다. 조건을 줄이거나 다른 검색어를 써 보세요")
    }
    return node to items.mapNotNull { EntityRef.parse(it.path("ref").asText()) }.toSet()
}

private fun limitParam() = "limit" to JsonSchema.integer("가져올 개수 (기본 $DEFAULT_LIMIT)", 1, MAX_LIMIT.toLong())
private fun cursorParam() = "cursor" to JsonSchema.string("이전 결과의 nextCursor (다음 페이지)", 300)

@Component
class SearchEventsTool(private val eventService: EventService) : AssistantTool {
    override val name = "search_events"
    override val description = "간호 행사(학술대회·세미나·교육·박람회·공모전 등)를 찾는다. 기본은 모집 예정·모집 중·진행 예정인 행사"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj(
        "keyword" to JsonSchema.string("제목 검색어", KEYWORD_MAX),
        "typeCodes" to JsonSchema.array(JsonSchema.string("행사 유형 코드"), "행사 유형 코드 (list_event_types)", 10),
        "status" to JsonSchema.string(
            "상태 하나만 고를 때",
            enum = listOf(EventStatus.RECRUITMENT_WAITING, EventStatus.RECRUITING, EventStatus.EVENT_WAITING, EventStatus.ACTIVE, EventStatus.FINISHED).map { it.name },
        ),
        "past" to JsonSchema.boolean("true 면 끝난 행사만"),
        "eventDateFrom" to JsonSchema.string("행사 기간이 이 날짜(YYYY-MM-DD) 이후와 겹치는 행사"),
        "eventDateTo" to JsonSchema.string("행사 기간이 이 날짜(YYYY-MM-DD) 이전과 겹치는 행사"),
        "recruitmentDateFrom" to JsonSchema.string("모집 기간이 이 날짜 이후와 겹치는 행사"),
        "recruitmentDateTo" to JsonSchema.string("모집 기간이 이 날짜 이전과 겹치는 행사"),
        "sort" to JsonSchema.string("정렬 (기본 latest)", enum = listOf("latest", "start_date", "deadline", "popular")),
        "hostId" to JsonSchema.integer("주최 ID", 1),
        "bookmarkedOnly" to JsonSchema.boolean("내가 북마크한 행사만"),
        limitParam(),
        cursorParam(),
    )

    override fun status(args: ToolArgs) = "행사를 찾고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val status = args.enum<EventStatus>("status")?.also { if (it == EventStatus.PENDING) throw ToolFailure("승인 대기 행사는 볼 수 없습니다") }
        val param = EventCursorPaginationParam(
            cursor = args.string("cursor", 300),
            size = args.int("limit", DEFAULT_LIMIT, 1..MAX_LIMIT),
            field = when (args.string("sort", 20)) {
                null, "latest" -> PaginationField.CREATED_AT
                "start_date" -> PaginationField.START_DATE
                "deadline" -> PaginationField.RECRUITMENT_DEADLINE
                "popular" -> PaginationField.VIEW_COUNT
                else -> throw ToolFailure("sort 는 latest, start_date, deadline, popular 중 하나입니다")
            },
            typeCodes = args.strings("typeCodes", 10, 40).takeIf { it.isNotEmpty() },
            status = status,
            statusGroup = if (status == null && args.bool("past") == true) EventStatusGroup.FINISHED else null,
            bookmarked = args.bool("bookmarkedOnly") ?: false,
            searchKeyword = args.string("keyword", KEYWORD_MAX),
            hostId = args.long("hostId"),
            eventDateFrom = args.date("eventDateFrom"),
            eventDateTo = args.date("eventDateTo"),
            recruitmentDateFrom = args.date("recruitmentDateFrom"),
            recruitmentDateTo = args.date("recruitmentDateTo"),
        )
        val today = context.now.toLocalDate()
        val (data, refs) = page(eventService.getEvents(param)) { AssistantViews.event(it, today) }
        return ToolOutput(data, refs)
    }
}

@Component
class GetEventTool(private val eventService: EventService) : AssistantTool {
    override val name = "get_event"
    override val description = "행사 하나의 자세한 정보 (원문 링크 포함)"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj("id" to JsonSchema.integer("행사 ID (event:ID 의 숫자)", 1), required = listOf("id"))

    override fun status(args: ToolArgs) = "행사 정보를 보고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val event = eventService.getEventDetail(args.requiredLong("id"))
        return ToolOutput(AssistantViews.eventDetail(event, context.now.toLocalDate()), setOf(EntityRef(EntityKind.EVENT, event.id)))
    }
}

@Component
class ListEventTypesTool(private val eventTypeCatalog: EventTypeCatalog) : AssistantTool {
    override val name = "list_event_types"
    override val description = "행사 유형 코드와 이름 목록 (search_events 의 typeCodes, 유형 구독에 쓴다)"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj()

    override fun status(args: ToolArgs) = "행사 유형을 확인하고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput = ToolOutput(
        AssistantViews.list(
            eventTypeCatalog.snapshot().types.map { type ->
                json.objectNode().put("code", type.code).put("name", type.name).put("description", type.description.take(80))
            }
        )
    )
}

@Component
class SearchJobsTool(private val jobPostingService: JobPostingService) : AssistantTool {
    override val name = "search_jobs"
    override val description = "간호사 채용 공고를 찾는다 (고용24·잡알리오·병원 채용 페이지에서 모은 공고)"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj(
        "keyword" to JsonSchema.string("제목·병원 이름 검색어", KEYWORD_MAX),
        "regions" to JsonSchema.enumArray(JsonSchema.enumNames<WorkRegion>(), "근무 지역 (시·도)", 17),
        "employmentTypes" to JsonSchema.enumArray(JsonSchema.enumNames<EmploymentType>(), "고용 형태", 6),
        "closeTypes" to JsonSchema.enumArray(JsonSchema.enumNames<CloseType>(), "마감 방식 (FIXED 마감일, ON_HIRE 채용시, ONGOING 상시)", 3),
        "facilityTypes" to JsonSchema.enumArray(
            JsonSchema.enumNames<FacilityType>(),
            "기관 종류 (${FacilityType.entries.joinToString { "${it.name} ${it.displayName}" }})",
            4,
        ),
        "careers" to JsonSchema.enumArray(
            JsonSchema.enumNames<JobCareer>(),
            "지원할 수 있는 사람. 하나라도 맞으면 나온다 (${JobCareer.entries.joinToString { "${it.name} ${it.displayName}" }})",
            6,
        ),
        "shifts" to JsonSchema.enumArray(
            JsonSchema.enumNames<JobShiftTime>(),
            "이 근무만 하는 자리가 있는 공고. 나이트 없는 공고는 DAY 와 EVENING, 상근·데이만은 DAY, 나이트 전담은 NIGHT. 근무를 적지 않은 공고는 빠진다",
            3,
        ),
        "education" to JsonSchema.string("학력 조건", enum = JsonSchema.enumNames<EducationLevel>()),
        "salaryType" to JsonSchema.string("급여 형태", enum = JsonSchema.enumNames<SalaryType>()),
        "sort" to JsonSchema.string("정렬 (기본 latest)", enum = listOf("latest", "deadline", "salary")),
        "companyId" to JsonSchema.integer("병원(회사) ID", 1),
        "bookmarkedOnly" to JsonSchema.boolean("내가 북마크한 공고만"),
        limitParam(),
        cursorParam(),
    )

    override fun status(args: ToolArgs) = "채용 공고를 찾고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val param = JobPostingCursorPaginationParam(
            cursor = args.string("cursor", 300),
            size = args.int("limit", DEFAULT_LIMIT, 1..MAX_LIMIT),
            field = when (args.string("sort", 20)) {
                null, "latest" -> JobPostingSortField.CREATED_AT
                "deadline" -> JobPostingSortField.EXPIRES_AT
                "salary" -> JobPostingSortField.SALARY
                else -> throw ToolFailure("sort 는 latest, deadline, salary 중 하나입니다")
            },
            workRegions = args.enums<WorkRegion>("regions").takeIf { it.isNotEmpty() },
            employmentTypes = args.enums<EmploymentType>("employmentTypes").takeIf { it.isNotEmpty() },
            educationLevel = args.enum<EducationLevel>("education"),
            salaryType = args.enum<SalaryType>("salaryType"),
            closeTypes = args.enums<CloseType>("closeTypes").takeIf { it.isNotEmpty() },
            facilityTypes = args.enums<FacilityType>("facilityTypes").takeIf { it.isNotEmpty() },
            careers = args.enums<JobCareer>("careers").takeIf { it.isNotEmpty() },
            shifts = args.enums<JobShiftTime>("shifts").takeIf { it.isNotEmpty() },
            searchKeyword = args.string("keyword", KEYWORD_MAX),
            companyId = args.long("companyId"),
            bookmarked = args.bool("bookmarkedOnly") ?: false,
        )
        val today = context.now.toLocalDate()
        val (data, refs) = page(jobPostingService.getJobPostings(param)) { AssistantViews.job(it, today) }
        return ToolOutput(data, refs)
    }
}

@Component
class GetJobTool(private val jobPostingService: JobPostingService) : AssistantTool {
    override val name = "get_job"
    override val description = "채용 공고 하나의 자세한 정보 (업무, 자격, 근무 시간, 복리후생, 전형, 원문 링크, 병원 정보)"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj("id" to JsonSchema.integer("채용 공고 ID (job:ID 의 숫자)", 1), required = listOf("id"))

    override fun status(args: ToolArgs) = "공고를 자세히 보고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val job = jobPostingService.getJobPostingDetail(args.requiredLong("id"))
        val refs = setOfNotNull(EntityRef(EntityKind.JOB, job.id), job.company?.let { EntityRef(EntityKind.COMPANY, it.id) })
        return ToolOutput(AssistantViews.jobDetail(job, context.now.toLocalDate()), refs)
    }
}

@Component
class SearchCompaniesTool(private val companyService: CompanyService) : AssistantTool {
    override val name = "search_companies"
    override val description = "병원·기관(채용하는 회사)을 이름으로 찾는다"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj(
        "keyword" to JsonSchema.string("병원·기관 이름", KEYWORD_MAX),
        limitParam(),
        required = listOf("keyword"),
    )

    override fun status(args: ToolArgs) = "병원을 찾고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val result = companyService.searchCompanies(
            CompanySearchParam(keyword = args.requiredString("keyword", KEYWORD_MAX), page = 0, size = args.int("limit", DEFAULT_LIMIT, 1..MAX_LIMIT))
        )
        val items = result.content.map(AssistantViews::companySummary)
        return ToolOutput(
            json.objectNode().put("count", items.size).set<ObjectNode>("items", AssistantViews.list(items)),
            result.content.map { EntityRef(EntityKind.COMPANY, it.id) }.toSet(),
        )
    }
}

@Component
class GetCompanyTool(
    private val companyService: CompanyService,
    private val jobPostingService: JobPostingService,
) : AssistantTool {
    override val name = "get_company"
    override val description = "병원·기관 하나의 정보와 지금 모집 중인 공고"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj(
        "id" to JsonSchema.integer("병원(회사) ID (company:ID 의 숫자)", 1),
        "jobsLimit" to JsonSchema.integer("함께 볼 모집 공고 수 (기본 5, 0 이면 안 봄)", 0, MAX_LIMIT.toLong()),
        required = listOf("id"),
    )

    override fun status(args: ToolArgs) = "병원 정보를 보고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val company = companyService.getCompanyDetail(args.requiredLong("id"))
        val jobsLimit = args.int("jobsLimit", 5, 0..MAX_LIMIT)
        val today = context.now.toLocalDate()
        val jobs = if (jobsLimit == 0) emptyList() else jobPostingService.getJobPostings(
            JobPostingCursorPaginationParam(size = jobsLimit, field = JobPostingSortField.EXPIRES_AT, companyId = company.id)
        ).content
        val data = AssistantViews.companyDetail(company).apply {
            if (jobsLimit > 0) set<ObjectNode>("openJobs", AssistantViews.list(jobs.map { AssistantViews.job(it, today) }))
        }
        return ToolOutput(data, setOf(EntityRef(EntityKind.COMPANY, company.id)) + jobs.map { EntityRef(EntityKind.JOB, it.id) })
    }
}

@Component
class SearchVolunteersTool(private val volunteerQueryService: VolunteerQueryService) : AssistantTool {
    override val name = "search_volunteers"
    override val description = "간호·의료 봉사활동을 찾는다 (듀잇 행사, 1365 자원봉사포털, VMS 공고)"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj(
        "keyword" to JsonSchema.string("제목·기관 검색어 (2자 이상)", KEYWORD_MAX),
        "regions" to JsonSchema.enumArray(JsonSchema.enumNames<WorkRegion>(), "지역 (시·도)", 17),
        "sigungu" to JsonSchema.string("시·군·구 (regions 를 하나만 골랐을 때)", 40),
        "categories" to JsonSchema.enumArray(JsonSchema.enumNames<VolunteerCategory>(), "분야 (기본: 간호·의료 현장·건강 캠페인)", 5),
        "eligibility" to JsonSchema.string("지원 자격 (NURSING_STUDENT 간호학생 가능, NURSE 간호사 가능)", enum = JsonSchema.enumNames<VolunteerEligibility>()),
        "online" to JsonSchema.boolean("true 면 비대면만, false 면 대면만"),
        "weekdays" to JsonSchema.enumArray(JsonSchema.enumNames<DayOfWeek>(), "활동 요일", 7),
        "timeSlots" to JsonSchema.enumArray(JsonSchema.enumNames<TimeSlot>(), "활동 시간대", 3),
        "sort" to JsonSchema.string("정렬 (기본 deadline)", enum = listOf("deadline", "latest")),
        "includeUpcoming" to JsonSchema.boolean("모집 예정도 포함 (기본 true)"),
        "organizationId" to JsonSchema.integer("봉사 기관 ID", 1),
        limitParam(),
        cursorParam(),
    )

    override fun status(args: ToolArgs) = "봉사활동을 찾고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val param = VolunteerFeedParam(
            cursor = args.string("cursor", 300),
            size = args.int("limit", DEFAULT_LIMIT, 1..MAX_LIMIT),
            sort = when (args.string("sort", 20)) {
                null, "deadline" -> VolunteerSort.DEADLINE
                "latest" -> VolunteerSort.LATEST
                else -> throw ToolFailure("sort 는 deadline, latest 중 하나입니다")
            },
            categories = args.enums<VolunteerCategory>("categories").takeIf { it.isNotEmpty() },
            eligibility = args.enum<VolunteerEligibility>("eligibility") ?: VolunteerEligibility.ALL,
            regions = args.enums<WorkRegion>("regions").takeIf { it.isNotEmpty() },
            sigungu = args.string("sigungu", 40),
            weekdays = args.enums<DayOfWeek>("weekdays").takeIf { it.isNotEmpty() },
            timeSlots = args.enums<TimeSlot>("timeSlots").takeIf { it.isNotEmpty() },
            online = args.bool("online"),
            keyword = args.string("keyword", KEYWORD_MAX),
            organizationId = args.long("organizationId"),
            includeUpcoming = args.bool("includeUpcoming") ?: true,
        )
        val today = context.now.toLocalDate()
        val (data, refs) = page(volunteerQueryService.getFeed(param)) { AssistantViews.volunteer(it, today) }
        return ToolOutput(data, refs)
    }
}

@Component
class GetVolunteerTool(private val volunteerQueryService: VolunteerQueryService) : AssistantTool {
    override val name = "get_volunteer"
    override val description = "봉사활동 하나의 자세한 정보 (내용, 자격, 회차별 일정과 신청 링크)"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj("id" to JsonSchema.integer("봉사 ID (volunteer:ID 의 숫자)", 1), required = listOf("id"))

    override fun status(args: ToolArgs) = "봉사활동을 자세히 보고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val detail = volunteerQueryService.getDetail(args.requiredLong("id"))
        return ToolOutput(
            AssistantViews.volunteerDetail(detail, context.now.toLocalDate()),
            setOf(EntityRef(EntityKind.VOLUNTEER, detail.summary.id)),
        )
    }
}
