package duit.server.domain.ward.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.application.security.SecurityUtil
import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.ward.dto.WardRosterRequest
import duit.server.domain.ward.dto.WardRosterResponse
import duit.server.domain.ward.entity.WardMember
import duit.server.domain.ward.entity.WardRoster
import duit.server.domain.ward.entity.WardRosterRow
import duit.server.domain.ward.repository.WardRosterRepository
import duit.server.domain.ward.repository.WardRosterRowRepository
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/** 병동 근무표를 올리고 보고 지운다. 근무표가 바뀌면 거기 적힌 사람들의 달력도 [WardRosterFiller] 가 맞춘다 */
@Service
class WardRosterService(
    private val wardRosterRepository: WardRosterRepository,
    private val wardRosterRowRepository: WardRosterRowRepository,
    private val wardPeople: WardPeople,
    private val wardRosterFiller: WardRosterFiller,
    private val wardRosterReader: WardRosterReader,
    private val wardNames: WardNames,
    private val wardNotices: WardNotices,
    private val wardTransaction: WardTransaction,
    private val securityUtil: SecurityUtil,
) {

    fun get(month: YearMonth, now: LocalDateTime = LocalDateTime.now()): WardRosterResponse {
        requireKept(month, now)
        return wardRosterReader.read(securityUtil.getCurrentUserId(), month, now.toLocalDate())
    }

    /** 한 달 근무표를 올린다. 이미 있으면 통째로 바꾼다. 내 달력은 바로, 다른 사람의 달력은 곧이어 맞춘다 */
    fun upload(month: YearMonth, request: WardRosterRequest, now: LocalDateTime = LocalDateTime.now()): WardRosterResponse {
        requireKept(month, now)
        request.requireValid(month)
        if (!wardNames.available) throw ApiException(ErrorCode.FEATURE_NOT_READY)

        wardTransaction.runMine { locked, me ->
            locked.requireUploader(me)
            replace(locked, me, month.atDay(1), request, now)
        }
        wardRosterFiller.fill(securityUtil.getCurrentUserId())
        return get(month, now)
    }

    /** 잘못 올린 근무표를 지운다. 사람들의 달력에서도 근무표를 따르던 날이 비고, 따로 고친 날은 그대로 남는다. 이미 없으면 그대로 끝낸다 */
    fun delete(month: YearMonth, now: LocalDateTime = LocalDateTime.now()) {
        wardTransaction.runMine { locked, me ->
            val roster = wardRosterRepository.findByMonth(locked.ward.id!!, month.atDay(1)) ?: return@runMine
            if (me !== locked.owner && roster.uploader?.id != me.user.id) {
                throw AccessDeniedException("근무표는 올린 사람과 병동을 맡은 사람만 지울 수 있습니다")
            }
            val userIds = shiftsByUser(roster, wardRosterRowRepository.findAllByRoster(roster.id!!)).keys
            wardRosterRepository.deleteAllByIdInBatch(listOf(roster.id))
            followRoster(userIds, me, roster.monthStart, now)
        }
        wardRosterFiller.fill(securityUtil.getCurrentUserId())
    }

    private fun replace(locked: LockedWard, me: WardMember, monthStart: LocalDate, request: WardRosterRequest, now: LocalDateTime) {
        val previous = wardRosterRepository.findByMonth(locked.ward.id!!, monthStart)
        val previousRows = previous?.let { wardRosterRowRepository.findAllByRoster(it.id!!) }.orEmpty()
        val shiftsBefore = previous?.let { shiftsByUser(it, previousRows) }

        val types = request.types.associate { it.id to it.toDetail() }
        val roster = previous?.apply {
            this.types = types
            uploader = me.user
            uploadedAt = now
        } ?: wardRosterRepository.save(WardRoster(null, locked.ward, monthStart, types, me.user, now))
        // 근무표에 적힌 순서로 보여 주려고 줄을 모두 새로 넣는다
        if (previousRows.isNotEmpty()) wardRosterRowRepository.deleteAllByIdInBatch(previousRows.map { it.id!! })
        val named = request.rows.map { WardNames.tidy(it.name) to it.duties }
        val optedOut = wardPeople.optedOut(locked, named.map { it.first })
        val kept = named.filter { (name) -> name !in optedOut }
        val people = wardPeople.resolve(locked, kept.map { it.first })
        val rows = wardRosterRowRepository.saveAll(people.zip(kept) { person, (_, duties) -> WardRosterRow(null, roster, person, duties) })

        val shifts = shiftsByUser(roster, rows)
        // 새 근무표에서 빠진 사람은 전 근무표를 따르던 날을 비운다
        followRoster(shifts.keys + shiftsBefore?.keys.orEmpty(), me, monthStart, now)
        notifyMembers(locked, me, YearMonth.from(monthStart), shiftsBefore, shifts)
    }

    /** 내 달력은 요청 안에서 맞추고, 나머지는 커밋된 뒤에 맞춘다 */
    private fun followRoster(userIds: Set<Long>, me: WardMember, monthStart: LocalDate, now: LocalDateTime) {
        wardRosterFiller.request(userIds, listOf(monthStart), now)
        wardRosterFiller.startAfterCommit(userIds - me.user.id!!)
    }

    /** 처음 올라온 근무표는 모두에게, 바뀐 근무표는 자기 근무가 달라진 사람에게만 알린다. 올린 사람과 알림을 끈 사람은 뺀다 */
    private fun notifyMembers(
        locked: LockedWard,
        me: WardMember,
        month: YearMonth,
        before: Map<Long, List<Shift?>>?,
        after: Map<Long, List<Shift?>>,
    ) {
        val listeners = locked.members.filter { it !== me && it.rosterAlarm }.map { it.user.id!! }
        if (before == null) {
            wardNotices.rosterUploaded(locked.ward, month, listeners.associateWith { after[it].orEmpty().count { shift -> shift != null } })
        } else {
            val changedDays = listeners.associateWith { countChanged(before[it].orEmpty(), after[it] ?: return@associateWith 0) }
            wardNotices.rosterChanged(month, changedDays.filterValues { it > 0 })
        }
    }

    private fun countChanged(before: List<Shift?>, after: List<Shift?>): Int =
        (0 until maxOf(before.size, after.size)).count { before.getOrNull(it) != after.getOrNull(it) }

    /** 들어온 사람마다 1일부터의 근무. 올린 사람에 따라 종류의 ID 가 다를 수 있어 글자와 뜻으로 견준다 */
    private fun shiftsByUser(roster: WardRoster, rows: List<WardRosterRow>): Map<Long, List<Shift?>> =
        rows.mapNotNull { row ->
            row.person.member?.let { member ->
                member.user.id!! to row.duties.map { typeId -> typeId?.let(roster::typeOf)?.let { Shift(it.letter, it.kind) } }
            }
        }.toMap()

    private fun requireKept(month: YearMonth, now: LocalDateTime) {
        val thisMonth = YearMonth.from(now)
        require(month in thisMonth.minusMonths(KEPT_MONTHS)..thisMonth.plusMonths(AHEAD_MONTHS)) { "지난 1년부터 앞으로 1년까지의 근무표만 볼 수 있습니다" }
    }

    private data class Shift(val letter: String, val kind: DutyKind)

    companion object {
        /** 이보다 오래된 근무표는 지운다. 사람들의 달력에 옮긴 근무는 그대로 남는다 */
        const val KEPT_MONTHS = 12L
        private const val AHEAD_MONTHS = 12L
    }
}
