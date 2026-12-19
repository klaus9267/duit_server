package duit.server.domain.volunteer.repository

import com.querydsl.core.BooleanBuilder
import com.querydsl.core.types.Predicate
import com.querydsl.core.types.dsl.BooleanExpression
import com.querydsl.core.types.dsl.Expressions
import com.querydsl.core.types.dsl.StringPath
import com.querydsl.jpa.impl.JPAQueryFactory
import duit.server.domain.volunteer.dto.VolunteerCursor
import duit.server.domain.volunteer.dto.VolunteerFeedCondition
import duit.server.domain.volunteer.dto.VolunteerOrigin
import duit.server.domain.volunteer.dto.VolunteerSort
import duit.server.domain.volunteer.entity.QVolunteerOrganization
import duit.server.domain.volunteer.entity.QVolunteerProgram
import duit.server.domain.volunteer.entity.TimeSlot
import duit.server.domain.volunteer.entity.VolunteerEligibility
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerStatus
import java.time.LocalDate
import kotlin.math.cos

class VolunteerProgramRepositoryImpl(
    private val queryFactory: JPAQueryFactory,
) : VolunteerProgramRepositoryCustom {

    private val program = QVolunteerProgram.volunteerProgram
    private val organization = QVolunteerOrganization.volunteerOrganization

    override fun findFeed(
        condition: VolunteerFeedCondition,
        sort: VolunteerSort,
        cursor: VolunteerCursor?,
        limit: Int,
    ): List<VolunteerProgram> {
        require(sort != VolunteerSort.DISTANCE) { "거리순은 findLocated 로 조회한다" }
        val orders = when (sort) {
            VolunteerSort.DEADLINE -> arrayOf(program.recruitEndDate.asc(), program.id.asc())
            else -> arrayOf(program.lastPostedAt.desc(), program.id.desc())
        }
        return queryFactory.selectFrom(program)
            .join(program.organization(), organization).fetchJoin()
            .where(feedPredicate(condition), cursor?.let(::after))
            .orderBy(*orders)
            .limit(limit.toLong())
            .fetch()
    }

    override fun findLocated(condition: VolunteerFeedCondition, origin: VolunteerOrigin): List<LocatedProgram> {
        val latitudeDelta = origin.radiusKm / KM_PER_LATITUDE_DEGREE
        val longitudeDelta = origin.radiusKm / (KM_PER_LATITUDE_DEGREE * cos(Math.toRadians(origin.latitude)).coerceAtLeast(0.1))
        return queryFactory.select(program.id, program.latitude, program.longitude)
            .from(program)
            .join(program.organization(), organization)
            .where(
                feedPredicate(condition),
                program.latitude.between(origin.latitude - latitudeDelta, origin.latitude + latitudeDelta),
                program.longitude.between(origin.longitude - longitudeDelta, origin.longitude + longitudeDelta),
            )
            .fetch()
            .map { LocatedProgram(it.get(program.id)!!, it.get(program.latitude)!!, it.get(program.longitude)!!) }
    }

    override fun findByOrganization(organizationId: Long, limit: Int): List<VolunteerProgram> =
        queryFactory.selectFrom(program)
            .join(program.organization(), organization).fetchJoin()
            .where(program.organization().id.eq(organizationId), program.hidden.isFalse)
            .orderBy(program.listed.desc(), program.activityStartDate.desc().nullsLast(), program.id.desc())
            .limit(limit.toLong())
            .fetch()

    private fun feedPredicate(condition: VolunteerFeedCondition): Predicate = BooleanBuilder()
        .and(program.listed.isTrue)
        .and(if (condition.includeUpcoming) null else program.status.eq(VolunteerStatus.OPEN))
        .and(program.category.`in`(condition.categories))
        .and(eligibility(condition.eligibility))
        .and(condition.regions.takeIf { it.isNotEmpty() }?.let { program.region.`in`(it) })
        .and(condition.sigungu?.let { program.sigungu.eq(it) })
        .and(availableOn(condition.dates))
        .and(anyOf(program.weekdays, condition.weekdays.map { it.ordinal + 1 }))
        .and(anyOf(program.timeSlots, condition.timeSlots.map { TimeSlot.entries.indexOf(it) + 1 }))
        .and(condition.online?.let { program.online.eq(it) })
        .and(condition.keyword?.let { program.title.contains(it).or(organization.name.contains(it)) })
        .and(condition.organizationId?.let { program.organization().id.eq(it) })

    private fun eligibility(eligibility: VolunteerEligibility): BooleanExpression? = when (eligibility) {
        VolunteerEligibility.ALL -> null
        VolunteerEligibility.NURSING_STUDENT -> program.traits().licenseRequired.isFalse
        VolunteerEligibility.NURSE -> program.traits().studentOnly.isFalse
    }

    /**
     * 고른 날짜 중 하루라도 활동할 수 있다: 활동 기간 안이고, 요일을 알면 그 요일에 활동한다.
     * 활동 기간을 모르는 카드는 뺀다 (된다고 약속할 수 없다).
     */
    private fun availableOn(dates: List<LocalDate>): BooleanExpression? = dates
        .map { date ->
            program.activityStartDate.loe(date)
                .and(program.activityEndDate.goe(date).or(program.activityEndDate.isNull.and(program.activityStartDate.goe(date))))
                .and(program.weekdays.isNull.or(flagAt(program.weekdays, date.dayOfWeek.ordinal + 1)))
        }
        .reduceOrNull(BooleanExpression::or)

    /** "1"/"0" 문자열의 [positions] 중 하나라도 켜졌다. 값을 모르면(null) 뺀다 */
    private fun anyOf(flags: StringPath, positions: List<Int>): BooleanExpression? = positions
        .map { flagAt(flags, it) }
        .reduceOrNull(BooleanExpression::or)
        ?.let { flags.isNotNull.and(it) }

    private fun flagAt(flags: StringPath, position: Int): BooleanExpression =
        Expressions.stringTemplate("substring({0}, {1}, 1)", flags, position).eq("1")

    private fun after(cursor: VolunteerCursor): BooleanExpression = when (cursor) {
        is VolunteerCursor.Deadline -> program.recruitEndDate.gt(cursor.recruitEndDate)
            .or(program.recruitEndDate.eq(cursor.recruitEndDate).and(program.id.gt(cursor.id)))
        is VolunteerCursor.Latest -> program.lastPostedAt.lt(cursor.lastPostedAt)
            .or(program.lastPostedAt.eq(cursor.lastPostedAt).and(program.id.lt(cursor.id)))
        is VolunteerCursor.Distance -> throw IllegalArgumentException("거리순 커서는 피드 조회에 쓸 수 없습니다")
    }

    companion object {
        private const val KM_PER_LATITUDE_DEGREE = 111.32
    }
}
