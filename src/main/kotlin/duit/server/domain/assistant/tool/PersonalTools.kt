package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.entity.AssistantMemoryCategory
import duit.server.domain.assistant.entity.AssistantMemorySource
import duit.server.domain.assistant.service.AssistantBookmarks
import duit.server.domain.assistant.service.AssistantMemoryService
import duit.server.domain.assistant.ui.EntityKind
import duit.server.domain.assistant.ui.EntityRef
import duit.server.domain.assistant.ui.ServerActionSpec
import duit.server.domain.assistant.ui.ServerActionType
import duit.server.domain.event.dto.Event4CalendarRequest
import duit.server.domain.event.dto.EventCursorPaginationParam
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.service.EventService
import duit.server.domain.job.dto.JobPostingCalendarRequest
import duit.server.domain.job.dto.JobPostingCursorPaginationParam
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.job.service.CompanyService
import duit.server.domain.job.service.JobPostingService
import duit.server.domain.subscription.dto.SubscriptionCreateRequest
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.service.SubscriptionService
import duit.server.domain.volunteer.entity.VolunteerEligibility
import duit.server.domain.volunteer.service.VolunteerBookmarkService
import org.springframework.stereotype.Component

private val json = JsonNodeFactory.instance

@Component
class GetMyBookmarksTool(
    private val eventService: EventService,
    private val jobPostingService: JobPostingService,
    private val companyService: CompanyService,
    private val volunteerBookmarkService: VolunteerBookmarkService,
) : AssistantTool {
    override val name = "get_my_bookmarks"
    override val description = "내가 북마크한 행사·채용 공고·병원·봉사활동"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj(
        "kinds" to JsonSchema.enumArray(EntityKind.entries.map { it.code }, "볼 종류 (기본: 전부)", 4),
        "limit" to JsonSchema.integer("종류마다 가져올 개수 (기본 10)", 1, 30),
        "includePastEvents" to JsonSchema.boolean("끝난 행사도 포함"),
    )

    override fun status(args: ToolArgs) = "북마크를 확인하고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val kinds = args.strings("kinds", 4, 20).map { raw ->
            EntityKind.fromCode(raw.lowercase()) ?: throw ToolFailure("kinds 는 ${EntityKind.entries.joinToString { it.code }} 중에서 고릅니다")
        }.ifEmpty { EntityKind.entries }
        val limit = args.int("limit", 10, 1..30)
        val today = context.now.toLocalDate()
        val refs = mutableSetOf<EntityRef>()
        val data = json.objectNode()
        kinds.forEach { kind ->
            val items: List<ObjectNode> = when (kind) {
                EntityKind.EVENT -> {
                    val groups = listOfNotNull(EventStatusGroup.ACTIVE, EventStatusGroup.FINISHED.takeIf { args.bool("includePastEvents") == true })
                    groups.flatMap { group ->
                        eventService.getEvents(EventCursorPaginationParam(size = limit, bookmarked = true, statusGroup = group)).content
                    }.map { AssistantViews.event(it, today) }
                }
                EntityKind.JOB -> jobPostingService.getJobPostings(JobPostingCursorPaginationParam(size = limit, bookmarked = true))
                    .content.map { AssistantViews.job(it, today) }
                EntityKind.COMPANY -> companyService.getBookmarkedCompanies().take(limit).map(AssistantViews::companySummary)
                EntityKind.VOLUNTEER -> volunteerBookmarkService.getBookmarks(null, limit).content.map { AssistantViews.volunteer(it, today) }
            }
            data.set<ObjectNode>(kind.code + "s", AssistantViews.list(items))
            items.mapNotNullTo(refs) { EntityRef.parse(it.path("ref").asText()) }
        }
        return ToolOutput(data, refs)
    }
}

@Component
class UpdateBookmarksTool(private val bookmarks: AssistantBookmarks) : AssistantTool {
    override val name = "update_bookmarks"
    override val description = "북마크 추가는 바로 한다. 해제는 사용자가 화면의 확인 버튼을 눌러야 끝나므로, 해제를 요청했다고만 말한다"
    override val readOnly = false
    override val parameters: ObjectNode = JsonSchema.obj(
        "add" to JsonSchema.array(JsonSchema.string("항목 (예: job:123)"), "북마크할 항목", MAX_REFS),
        "remove" to JsonSchema.array(JsonSchema.string("항목 (예: event:45)"), "북마크 해제를 요청할 항목", MAX_REFS),
    )

    override fun status(args: ToolArgs) = "북마크를 정리하고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val add = args.refs("add", MAX_REFS)
        val remove = args.refs("remove", MAX_REFS) - add.toSet()
        if (add.isEmpty() && remove.isEmpty()) throw ToolFailure("add 또는 remove 에 항목을 넣어 주세요")

        val added = mutableListOf<String>()
        val already = mutableListOf<String>()
        val failed = json.arrayNode()
        add.forEach { ref ->
            runCatching { bookmarks.set(context.scope, ref, true) }
                .onSuccess { changed -> (if (changed) added else already) += ref.key }
                .onFailure { failed.addObject().put("ref", ref.key).put("reason", it.message?.take(120) ?: "실패") }
        }
        val toRemove = remove.filter { runCatching { bookmarks.isBookmarked(context.scope, it) }.getOrDefault(false) }
        val notBookmarked = remove - toRemove.toSet()
        if (toRemove.isNotEmpty()) {
            val actionId = context.output.mintAction(
                ServerActionSpec(
                    type = ServerActionType.BOOKMARK_REMOVE,
                    params = mapOf("refs" to toRemove.map { it.key }),
                    label = "북마크 ${toRemove.size}개 해제",
                )
            )
            context.output.emitConfirmation("북마크 ${toRemove.size}개를 해제할까요?", listOf(ConfirmAction("해제하기", actionId)))
        }
        val data = json.objectNode().apply {
            putArray("added").apply { added.forEach(::add) }
            if (already.isNotEmpty()) putArray("alreadyBookmarked").apply { already.forEach(::add) }
            if (!failed.isEmpty) set<ObjectNode>("failed", failed)
            if (toRemove.isNotEmpty()) {
                putArray("removalAwaitingUserConfirmation").apply { toRemove.forEach { add(it.key) } }
                put("note", "해제 확인 버튼을 화면에 띄웠다. 사용자가 누르기 전까지 해제되지 않았다")
            }
            if (notBookmarked.isNotEmpty()) putArray("notBookmarked").apply { notBookmarked.forEach { add(it.key) } }
        }
        return ToolOutput(data, (add + remove).toSet())
    }

    companion object {
        private const val MAX_REFS = 10
    }
}

@Component
class GetMySubscriptionsTool(
    private val subscriptionService: SubscriptionService,
    private val objectMapper: ObjectMapper,
) : AssistantTool {
    override val name = "get_my_subscriptions"
    override val description = "내 알림 구독 (키워드·주최·행사 유형·병원·봉사 기관·봉사 지역). 새 공고·행사가 올라오면 푸시가 온다"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj()

    override fun status(args: ToolArgs) = "알림 구독을 확인하고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput = ToolOutput(
        AssistantViews.list(
            subscriptionService.getSubscriptions(type = null, includeVolunteer = true).map { subscription ->
                (objectMapper.valueToTree<ObjectNode>(subscription)).apply { remove("createdAt") }
            }
        )
    )
}

@Component
class SubscribeTool(private val subscriptionService: SubscriptionService) : AssistantTool {
    override val name = "subscribe"
    override val description = "새 행사·채용·봉사가 올라오면 푸시를 받도록 알림을 구독한다 (바로 적용). " +
        "EVENT_KEYWORD·JOB_KEYWORD·VOLUNTEER_KEYWORD 는 keyword, EVENT_HOST 는 hostId, EVENT_TYPE 은 eventTypeCode, " +
        "JOB_COMPANY 는 companyId, VOLUNTEER_ORGANIZATION 은 volunteerOrganizationId, VOLUNTEER_REGION 은 region(+sigungu). " +
        "봉사 구독은 eligibility 가 필요하다"
    override val readOnly = false
    override val parameters: ObjectNode = JsonSchema.obj(
        "type" to JsonSchema.string("구독 종류", enum = JsonSchema.enumNames<SubscriptionType>()),
        "keyword" to JsonSchema.string("키워드", 30),
        "hostId" to JsonSchema.integer("행사 주최 ID", 1),
        "eventTypeCode" to JsonSchema.string("행사 유형 코드", 40),
        "companyId" to JsonSchema.integer("병원(회사) ID", 1),
        "volunteerOrganizationId" to JsonSchema.integer("봉사 기관 ID", 1),
        "region" to JsonSchema.string("봉사 지역", enum = JsonSchema.enumNames<WorkRegion>()),
        "sigungu" to JsonSchema.string("봉사 시·군·구", 40),
        "eligibility" to JsonSchema.string("봉사 지원 자격", enum = JsonSchema.enumNames<VolunteerEligibility>()),
        required = listOf("type"),
    )

    override fun status(args: ToolArgs) = "알림을 설정하고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val request = SubscriptionCreateRequest(
            type = args.enum<SubscriptionType>("type") ?: throw ToolFailure("type 이 필요합니다"),
            keyword = args.string("keyword", 30),
            hostId = args.long("hostId"),
            eventTypeCode = args.string("eventTypeCode", 40),
            companyId = args.long("companyId"),
            volunteerOrganizationId = args.long("volunteerOrganizationId"),
            region = args.enum<WorkRegion>("region"),
            sigungu = args.string("sigungu", 40),
            eligibility = args.enum<VolunteerEligibility>("eligibility"),
        )
        val created = subscriptionService.createSubscription(request)
        return ToolOutput(json.objectNode().put("subscribed", true).put("subscriptionId", created.id).put("type", created.type.name))
    }
}

@Component
class UnsubscribeTool(private val subscriptionService: SubscriptionService) : AssistantTool {
    override val name = "unsubscribe"
    override val description = "알림 구독 해지를 요청한다. 사용자가 화면의 확인 버튼을 눌러야 해지되므로, 해지했다고 말하지 않는다"
    override val readOnly = false
    override val parameters: ObjectNode = JsonSchema.obj(
        "subscriptionIds" to JsonSchema.array(JsonSchema.integer("구독 ID", 1), "해지할 구독 ID (get_my_subscriptions)", 10),
        required = listOf("subscriptionIds"),
    )

    override fun status(args: ToolArgs) = "알림 해지를 준비하고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val requested = args.strings("subscriptionIds", 10, 20).map { it.toLongOrNull() ?: throw ToolFailure("subscriptionIds 는 숫자 ID 입니다") }
        val owned = subscriptionService.getSubscriptions(type = null, includeVolunteer = true).map { it.id }.toSet()
        val ids = requested.filter { it in owned }
        val missing = requested - ids.toSet()
        if (ids.isNotEmpty()) {
            val actionId = context.output.mintAction(
                ServerActionSpec(ServerActionType.UNSUBSCRIBE, params = mapOf("subscriptionIds" to ids), label = "알림 ${ids.size}개 해지")
            )
            context.output.emitConfirmation("알림 구독 ${ids.size}개를 해지할까요?", listOf(ConfirmAction("해지하기", actionId)))
        }
        return ToolOutput(json.objectNode().apply {
            putArray("awaitingUserConfirmation").apply { ids.forEach(::add) }
            if (missing.isNotEmpty()) putArray("notFound").apply { missing.forEach(::add) }
            if (ids.isNotEmpty()) put("note", "해지 확인 버튼을 화면에 띄웠다. 사용자가 누르기 전까지 해지되지 않았다")
        })
    }
}

@Component
class GetMyCalendarTool(
    private val eventService: EventService,
    private val jobPostingService: JobPostingService,
) : AssistantTool {
    override val name = "get_my_calendar"
    override val description = "한 달 동안의 내 일정: 북마크한 행사 일정과 북마크한 채용 공고 마감"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj(
        "year" to JsonSchema.integer("연도", 2020, 2100),
        "month" to JsonSchema.integer("월", 1, 12),
        required = listOf("year", "month"),
    )

    override fun status(args: ToolArgs) = "일정을 확인하고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val year = args.int("year", context.now.year, 2020..2100)
        val month = args.int("month", context.now.monthValue, 1..12)
        val today = context.now.toLocalDate()
        val events = eventService.getEvents4Calendar(Event4CalendarRequest(month = month, year = year, bookmarked = true))
            .map { AssistantViews.event(it, today) }
        val jobs = jobPostingService.getCalendarJobPostings(JobPostingCalendarRequest(year = year, month = month, bookmarked = true))
            .map { AssistantViews.calendarJob(it, today) }
        val refs = (events + jobs).mapNotNull { EntityRef.parse(it.path("ref").asText()) }.toSet()
        return ToolOutput(
            json.objectNode().apply {
                put("month", "%04d-%02d".format(year, month))
                set<ObjectNode>("events", AssistantViews.list(events))
                set<ObjectNode>("jobDeadlines", AssistantViews.list(jobs))
            },
            refs,
        )
    }
}

@Component
class RememberTool(private val memoryService: AssistantMemoryService) : AssistantTool {
    override val name = "remember"
    override val description = "사용자에 대해 오래 기억할 사실을 저장하거나(replaceId 로) 고친다. 다음 대화부터 기억 목록에 보인다. " +
        "사용자가 기억해 달라고 했거나, 추천에 계속 쓸 사실(신분·경력, 선호 지역·분야, 목표, 진행 중인 지원)일 때만. " +
        "건강·종교·정치 같은 민감한 정보, 연락처·주민번호·계좌 같은 식별 정보, 근무표에서 읽은 것, 한 번 쓰고 말 정보는 저장하지 않는다"
    override val readOnly = false
    override val parameters: ObjectNode = JsonSchema.obj(
        "category" to JsonSchema.string("분류", enum = JsonSchema.enumNames<AssistantMemoryCategory>()),
        "content" to JsonSchema.string("한 문장으로 짧게 (예: 간호학과 4학년, 2027년 2월 국시 응시 예정)", 300),
        "replaceId" to JsonSchema.integer("고칠 기억 ID", 1),
        "userAsked" to JsonSchema.boolean("사용자가 직접 기억해 달라고 했는지"),
        required = listOf("category", "content"),
    )

    override fun status(args: ToolArgs) = "기억해 두고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        if (context.afterDuties) throw ToolFailure("근무표를 본 답에서는 기억을 저장하지 않습니다. 근무는 물을 때마다 근무표에서 다시 읽습니다")
        val memory = memoryService.save(
            userId = context.scope.userId,
            category = args.enum<AssistantMemoryCategory>("category") ?: throw ToolFailure("category 가 필요합니다"),
            content = args.requiredString("content", 300),
            source = if (args.bool("userAsked") == true) AssistantMemorySource.USER else AssistantMemorySource.AGENT,
            replaceId = args.long("replaceId"),
        )
        return ToolOutput(json.objectNode().put("saved", true).put("memoryId", memory.id!!))
    }
}

@Component
class ForgetTool(private val memoryService: AssistantMemoryService) : AssistantTool {
    override val name = "forget"
    override val description = "기억을 지운다 (사용자가 잊어 달라고 했거나 더는 맞지 않는 기억)"
    override val readOnly = false
    override val parameters: ObjectNode = JsonSchema.obj(
        "memoryIds" to JsonSchema.array(JsonSchema.integer("기억 ID", 1), "지울 기억 ID", 20),
        required = listOf("memoryIds"),
    )

    override fun status(args: ToolArgs) = "기억을 지우고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val ids = args.strings("memoryIds", 20, 20).map { it.toLongOrNull() ?: throw ToolFailure("memoryIds 는 숫자 ID 입니다") }
        return ToolOutput(json.objectNode().put("deleted", memoryService.delete(context.scope.userId, ids)))
    }
}
