package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.ui.EntityKind
import duit.server.domain.assistant.ui.EntityRef
import duit.server.domain.event.dto.EventResponseV2
import duit.server.domain.job.dto.CompanyDetailResponse
import duit.server.domain.job.dto.CompanySummaryResponse
import duit.server.domain.job.dto.JobPostingCalendarResponse
import duit.server.domain.job.dto.JobPostingResponse
import duit.server.domain.volunteer.dto.VolunteerDetailResponse
import duit.server.domain.volunteer.dto.VolunteerSummaryResponse
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 도구 결과로 모델에게 보여 줄 짧은 모양. 토큰을 아끼려고 화면용 DTO 를 그대로 넘기지 않고 판단에 필요한 값만 남긴다.
 * 날짜에는 남은 날(D-3)을 붙여 모델이 날짜 계산을 틀리지 않게 한다.
 */
object AssistantViews {
    private val factory = JsonNodeFactory.instance
    private val DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val DATE = DateTimeFormatter.ISO_LOCAL_DATE
    private const val LONG_TEXT = 1_200
    private const val MEDIUM_TEXT = 400

    fun event(event: EventResponseV2, today: LocalDate): ObjectNode = factory.objectNode().apply {
        put("ref", EntityRef(EntityKind.EVENT, event.id).key)
        put("title", event.title)
        put("type", event.eventTypeName)
        put("status", event.eventStatus.description)
        period(event.startAt, event.endAt)?.let { put("eventDate", it) }
        recruitment(event.recruitmentStartAt, event.recruitmentEndAt, today)?.let { put("recruitment", it) }
        put("host", event.hosts.joinToString { it.name }.ifBlank { event.host.name })
        put("bookmarked", event.isBookmarked)
        put("views", event.viewCount)
    }

    fun eventDetail(event: EventResponseV2, today: LocalDate): ObjectNode = event(event, today).apply {
        put("typeCode", event.eventTypeCode)
        put("sourceUrl", event.uri)
        put("hostIds", event.hosts.joinToString { "${it.id}" })
    }

    fun job(job: JobPostingResponse, today: LocalDate): ObjectNode = factory.objectNode().apply {
        put("ref", EntityRef(EntityKind.JOB, job.id).key)
        put("title", job.wantedTitle ?: job.jobsNm ?: "(제목 없음)")
        job.company?.let { company ->
            put("company", company.corpNm)
            put("companyRef", EntityRef(EntityKind.COMPANY, company.id).key)
        }
        job.facilityType?.let { put("facility", it.displayName) }
        job.workRegion?.let { put("region", it.take(80)) }
        job.empTpNm?.let { put("employment", it) }
        salary(job.salTpNm, job.salaryMin)?.let { put("salary", it) }
        put("deadline", jobDeadline(job.expiresAt, job.receiptCloseDt, today))
        job.enterTpNm?.let { put("career", it) }
        put("source", job.sourceType.displayName)
        put("active", job.isActive)
        put("bookmarked", job.isBookmarked)
        job.distanceKm?.let { put("distanceKm", it) }
    }

    fun jobDetail(job: JobPostingResponse, today: LocalDate): ObjectNode = job(job, today).apply {
        put("postedAt", job.postedAt.format(DATE))
        if (job.postedAtEstimated) put("postedAtEstimated", true)
        text("duties", job.jobCont, LONG_TEXT)
        text("relatedJobs", job.relJobsNm, MEDIUM_TEXT)
        text("education", job.eduNm, MEDIUM_TEXT)
        text("major", job.major, MEDIUM_TEXT)
        text("certificate", job.certificate, MEDIUM_TEXT)
        text("preferences", listOfNotNull(job.pfCond, job.etcPfCond).joinToString(" / ").ifBlank { null }, MEDIUM_TEXT)
        text("headcount", job.collectPsncnt, 60)
        text("workHours", job.workdayWorkhrCont, MEDIUM_TEXT)
        text("insurance", job.fourIns, MEDIUM_TEXT)
        text("retirementPay", job.retirepay, 120)
        text("welfare", job.etcWelfare, MEDIUM_TEXT)
        text("selection", job.selMthd, MEDIUM_TEXT)
        text("application", job.rcptMthd, MEDIUM_TEXT)
        text("documents", job.submitDoc, MEDIUM_TEXT)
        text("etc", job.etcHopeCont, MEDIUM_TEXT)
        text("nearStation", job.nearLine, 120)
        text("department", job.empChargerDpt, 80)
        if (job.keywordList.isNotEmpty()) put("keywords", job.keywordList.take(15).joinToString())
        job.dtlRecrContUrl?.let { put("sourceUrl", it) }
        job.company?.let { company ->
            putObject("companyInfo").apply {
                text("industry", company.indTpCdNm, 80)
                text("size", company.busiSize, 40)
                company.totPsncnt?.let { put("employees", it) }
                text("address", company.corpAddr, 160)
                text("business", company.busiCont, MEDIUM_TEXT)
                text("homepage", company.homePg, 200)
            }
        }
    }

    fun companySummary(company: CompanySummaryResponse): ObjectNode = factory.objectNode().apply {
        put("ref", EntityRef(EntityKind.COMPANY, company.id).key)
        put("name", company.corpNm ?: "(이름 없음)")
        text("industry", company.indTpCdNm, 80)
        text("size", company.busiSize, 40)
        text("address", company.corpAddr, 160)
        put("activeJobs", company.activeJobPostingCount)
        put("bookmarked", company.isBookmarked)
    }

    fun companyDetail(company: CompanyDetailResponse): ObjectNode = factory.objectNode().apply {
        put("ref", EntityRef(EntityKind.COMPANY, company.id).key)
        put("name", company.corpNm ?: "(이름 없음)")
        text("industry", company.indTpCdNm, 80)
        text("size", company.busiSize, 40)
        company.totPsncnt?.let { put("employees", it) }
        text("representative", company.reperNm, 40)
        text("address", company.corpAddr, 160)
        text("business", company.busiCont, MEDIUM_TEXT)
        text("homepage", company.homePg, 200)
        put("activeJobs", company.activeJobPostingCount)
        put("bookmarkCount", company.bookmarkCount)
        put("bookmarked", company.isBookmarked)
        put("subscribed", company.subscriptionId != null)
        company.subscriptionId?.let { put("subscriptionId", it) }
    }

    fun volunteer(program: VolunteerSummaryResponse, today: LocalDate): ObjectNode = factory.objectNode().apply {
        put("ref", EntityRef(EntityKind.VOLUNTEER, program.id).key)
        put("title", program.title)
        put("organization", program.organization.name)
        put("category", program.category.displayName)
        put("status", program.status.displayName)
        listOfNotNull(program.region?.displayName, program.sigungu).joinToString(" ").ifBlank { null }?.let { put("region", it) }
        text("place", program.place, 120)
        program.recruitEndDate?.let { put("recruitUntil", "${it.format(DATE)}${dday(it, today)}") }
        dateRange(program.activityStartDate, program.activityEndDate)?.let { put("activity", it) }
        program.weekdays?.takeIf { it.isNotEmpty() }?.let { days -> put("weekdays", days.joinToString("") { KOREAN_WEEKDAYS[it.value - 1] }) }
        program.timeSlots?.takeIf { it.isNotEmpty() }?.let { slots -> put("timeSlots", slots.joinToString { it.displayName }) }
        if (program.tags.isNotEmpty()) put("tags", program.tags.joinToString { it.displayName })
        put("eligibleFor", program.eligibleFor.joinToString { it.displayName })
        program.recruitCount?.let { put("recruitCount", it) }
        program.appliedCount?.let { put("appliedCount", it) }
        text("summary", program.summary, 200)
        put("bookmarked", program.isBookmarked)
    }

    fun volunteerDetail(detail: VolunteerDetailResponse, today: LocalDate): ObjectNode = volunteer(detail.summary, today).apply {
        text("address", detail.address, 160)
        text("content", detail.content, LONG_TEXT)
        text("requirements", detail.requirements, MEDIUM_TEXT)
        text("targetGroup", detail.targetGroup, 200)
        text("preTraining", detail.preTraining, 200)
        if (detail.minAge != null || detail.maxAge != null) put("age", "${detail.minAge ?: ""}~${detail.maxAge ?: ""}")
        detail.ai?.let { ai ->
            text("aiSummary", ai.summary, 300)
            text("aiDetails", ai.details, 800)
        }
        if (detail.sessions.isNotEmpty()) {
            putArray("sessions").apply {
                detail.sessions.take(MAX_SESSIONS).forEach { session ->
                    addObject().apply {
                        put("title", session.title.take(100))
                        put("status", session.status.displayName)
                        session.recruitEndDate?.let { put("recruitUntil", "${it.format(DATE)}${dday(it, today)}") }
                        dateRange(session.activityStartDate, session.activityEndDate)?.let { put("activity", it) }
                        if (session.activityStartTime != null) put("time", "${session.activityStartTime}~${session.activityEndTime ?: ""}")
                        text("schedule", session.scheduleText, 120)
                        put("applyUrl", session.applyUrl)
                    }
                }
            }
            if (detail.sessions.size > MAX_SESSIONS) put("moreSessions", detail.sessions.size - MAX_SESSIONS)
        }
    }

    fun calendarJob(job: JobPostingCalendarResponse, today: LocalDate): ObjectNode = factory.objectNode().apply {
        put("ref", EntityRef(EntityKind.JOB, job.id).key)
        put("title", job.wantedTitle ?: "(제목 없음)")
        job.corpNm?.let { put("company", it) }
        put("deadline", jobDeadline(job.expiresAt, job.receiptCloseDt, today))
        put("bookmarked", job.isBookmarked)
    }

    fun list(items: List<ObjectNode>): ArrayNode = factory.arrayNode().apply { items.forEach(::add) }

    fun dday(date: LocalDate, today: LocalDate): String = when (val days = ChronoUnit.DAYS.between(today, date)) {
        0L -> " (오늘)"
        in 1..Long.MAX_VALUE -> " (D-$days)"
        else -> " (${-days}일 지남)"
    }

    private fun jobDeadline(expiresAt: LocalDateTime?, receiptCloseDt: String?, today: LocalDate): String =
        expiresAt?.let { "${it.toLocalDate().format(DATE)}${dday(it.toLocalDate(), today)}" }
            ?: receiptCloseDt?.takeIf(String::isNotBlank)?.take(40)
            ?: "정해지지 않음"

    private fun recruitment(start: LocalDateTime?, end: LocalDateTime?, today: LocalDate): String? = when {
        start == null && end == null -> null
        end == null -> "${start!!.format(DATE_TIME)} ~"
        else -> "${start?.format(DATE_TIME) ?: ""} ~ ${end.format(DATE_TIME)}${dday(end.toLocalDate(), today)}".trim()
    }

    private fun period(start: LocalDateTime?, end: LocalDateTime?): String? = when {
        start == null -> null
        end == null || end == start -> start.format(DATE_TIME)
        else -> "${start.format(DATE_TIME)} ~ ${end.format(DATE_TIME)}"
    }

    private fun dateRange(start: LocalDate?, end: LocalDate?): String? = when {
        start == null && end == null -> null
        end == null || end == start -> start!!.format(DATE)
        start == null -> "~ ${end.format(DATE)}"
        else -> "${start.format(DATE)} ~ ${end.format(DATE)}"
    }

    fun salary(type: String?, minimum: Long?): String? {
        if (minimum == null || minimum <= 0) return type?.takeIf(String::isNotBlank)?.let { "$it (금액 미공개)" }
        val amount = if (minimum >= 1_000_000) "${grouped(minimum / 10_000)}만원" else "${grouped(minimum)}원"
        return listOfNotNull(type?.takeIf(String::isNotBlank), "$amount 이상").joinToString(" ")
    }

    private fun ObjectNode.text(field: String, value: String?, max: Int) {
        value?.trim()?.takeIf(String::isNotEmpty)?.let { put(field, if (it.length > max) it.take(max) + "…" else it) }
    }

    private fun grouped(value: Long): String = String.format(Locale.KOREA, "%,d", value)

    private val KOREAN_WEEKDAYS = listOf("월", "화", "수", "목", "금", "토", "일")
    private const val MAX_SESSIONS = 5
}
