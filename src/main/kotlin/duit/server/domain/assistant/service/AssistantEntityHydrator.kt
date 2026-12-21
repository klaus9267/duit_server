package duit.server.domain.assistant.service

import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.tool.AssistantViews
import duit.server.domain.assistant.ui.EntityKind
import duit.server.domain.assistant.ui.EntityRef
import duit.server.domain.assistant.ui.WidgetEntityHydrator
import duit.server.domain.event.service.EventService
import duit.server.domain.job.service.CompanyService
import duit.server.domain.job.service.JobPostingService
import duit.server.domain.volunteer.service.VolunteerQueryService
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Component

/**
 * 위젯에 쓴 항목을 서버의 최신 정보로 채운다. 모델이 적은 제목·마감일을 믿지 않고 이 값을 화면에 쓴다 (환각 방지).
 * [AssistantUserScope.run] 안에서 불려 북마크 여부가 그 사용자의 것이다. 찾을 수 없거나 볼 수 없는 항목은 결과에서 빠진다.
 */
@Component
class AssistantEntityHydrator(
    private val eventService: EventService,
    private val jobPostingService: JobPostingService,
    private val companyService: CompanyService,
    private val volunteerQueryService: VolunteerQueryService,
    private val properties: AssistantProperties,
) : WidgetEntityHydrator {
    private val log = LoggerFactory.getLogger(javaClass)
    private val json = JsonNodeFactory.instance
    private val base get() = properties.links.webBaseUrl.trimEnd('/')

    override fun hydrate(refs: Set<EntityRef>): Map<EntityRef, ObjectNode> = refs.mapNotNull { ref ->
        try {
            ref to when (ref.kind) {
                EntityKind.EVENT -> event(ref.id)
                EntityKind.JOB -> job(ref.id)
                EntityKind.COMPANY -> company(ref.id)
                EntityKind.VOLUNTEER -> volunteer(ref.id)
            }
        } catch (_: EntityNotFoundException) {
            null
        } catch (_: AccessDeniedException) {
            null
        } catch (e: IllegalArgumentException) {
            log.debug("위젯 항목을 채우지 못함: {}", ref.key, e)
            null
        }
    }.toMap()

    private fun event(id: Long): ObjectNode {
        val event = eventService.getEventDetail(id)
        return json.objectNode().apply {
            put("kind", EntityKind.EVENT.code)
            put("id", event.id)
            put("title", event.title)
            put("typeCode", event.eventTypeCode)
            put("typeName", event.eventTypeName)
            put("status", event.eventStatus.name)
            put("statusLabel", event.eventStatus.description)
            event.startAt?.let { put("startAt", it.toString()) }
            event.endAt?.let { put("endAt", it.toString()) }
            event.recruitmentStartAt?.let { put("recruitmentStartAt", it.toString()) }
            event.recruitmentEndAt?.let { put("recruitmentEndAt", it.toString()) }
            put("host", event.hosts.joinToString { it.name }.ifBlank { event.host.name })
            event.thumbnail?.takeIf(String::isNotBlank)?.let { put("imageUrl", it) }
            put("isBookmarked", event.isBookmarked)
            put("webUrl", "$base/events/${event.id}")
            put("sourceUrl", event.uri)
        }
    }

    private fun job(id: Long): ObjectNode {
        val job = jobPostingService.getJobPostingDetail(id)
        return json.objectNode().apply {
            put("kind", EntityKind.JOB.code)
            put("id", job.id)
            put("title", job.wantedTitle ?: job.jobsNm ?: "채용 공고")
            job.company?.let { company ->
                put("companyId", company.id)
                company.corpNm?.let { put("companyName", it) }
            }
            job.workRegion?.let { put("region", it.take(80)) }
            job.empTpNm?.let { put("employmentType", it) }
            job.enterTpNm?.let { put("career", it) }
            AssistantViews.salary(job.salTpNm, job.salaryMin)?.let { put("salary", it) }
            job.expiresAt?.let { put("deadline", it.toString()) }
            job.receiptCloseDt?.takeIf(String::isNotBlank)?.let { put("deadlineText", it.take(40)) }
            put("sourceType", job.sourceType.name)
            put("sourceLabel", job.sourceType.displayName)
            put("isActive", job.isActive)
            put("isBookmarked", job.isBookmarked)
            put("webUrl", "$base/jobs/${job.id}")
            job.dtlRecrContUrl?.takeIf(String::isNotBlank)?.let { put("sourceUrl", it) }
        }
    }

    private fun company(id: Long): ObjectNode {
        val company = companyService.getCompanyDetail(id)
        return json.objectNode().apply {
            put("kind", EntityKind.COMPANY.code)
            put("id", company.id)
            put("name", company.corpNm ?: "병원")
            company.indTpCdNm?.let { put("industry", it) }
            company.busiSize?.let { put("size", it) }
            company.totPsncnt?.let { put("employees", it) }
            company.corpAddr?.let { put("address", it.take(160)) }
            put("activeJobPostingCount", company.activeJobPostingCount)
            put("isBookmarked", company.isBookmarked)
            company.homePg?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let { put("homepage", it) }
        }
    }

    private fun volunteer(id: Long): ObjectNode {
        val detail = volunteerQueryService.getDetail(id)
        val program = detail.summary
        return json.objectNode().apply {
            put("kind", EntityKind.VOLUNTEER.code)
            put("id", program.id)
            put("title", program.title)
            put("organizationName", program.organization.name)
            put("category", program.category.name)
            put("categoryLabel", program.category.displayName)
            put("status", program.status.name)
            put("statusLabel", program.status.displayName)
            program.region?.let { put("region", it.displayName) }
            program.sigungu?.let { put("sigungu", it) }
            program.place?.let { put("place", it.take(120)) }
            program.recruitEndDate?.let { put("recruitEndDate", it.toString()) }
            program.activityStartDate?.let { put("activityStartDate", it.toString()) }
            program.activityEndDate?.let { put("activityEndDate", it.toString()) }
            program.summary?.let { put("summary", it.take(200)) }
            program.thumbnail?.takeIf(String::isNotBlank)?.let { put("imageUrl", it) }
            put("eligibleFor", program.eligibleFor.joinToString { it.displayName })
            put("isBookmarked", program.isBookmarked)
            program.eventId?.let { put("eventId", it) }
            detail.sessions.firstOrNull { it.applyUrl.isNotBlank() }?.let { put("sourceUrl", it.applyUrl) }
        }
    }
}
