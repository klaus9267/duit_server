package duit.server.domain.ward.service

import duit.server.domain.duty.dto.SharedDutyResponse
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.duty.repository.DutyDayRepository
import duit.server.domain.duty.service.DutyAccess
import duit.server.domain.duty.service.SharedDutyReader
import duit.server.domain.ward.dto.WardRosterDifferenceResponse
import duit.server.domain.ward.dto.WardRosterPersonResponse
import duit.server.domain.ward.dto.WardRosterResponse
import duit.server.domain.ward.entity.WardRoster
import duit.server.domain.ward.entity.WardRosterRow
import duit.server.domain.ward.repository.WardMemberRepository
import duit.server.domain.ward.repository.WardRosterRepository
import duit.server.domain.ward.repository.WardRosterRowRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.YearMonth

/**
 * 병동의 한 달 근무. 들어온 사람은 자기 달력의 근무가, 아직 들어오지 않은 사람은 근무표의 근무가 보인다.
 *
 * 병동 사람에게는 이름과 근무만 보인다. 휴가가 병가인지 연차인지 같은 것은 [SharedDutyReader] 가 뺀다
 */
@Component
@Transactional(readOnly = true)
class WardRosterReader(
    private val wardMemberRepository: WardMemberRepository,
    private val wardRosterRepository: WardRosterRepository,
    private val wardRosterRowRepository: WardRosterRowRepository,
    private val dutyDayRepository: DutyDayRepository,
    private val sharedDutyReader: SharedDutyReader,
) {

    fun read(userId: Long, month: YearMonth, today: LocalDate): WardRosterResponse {
        val me = wardMemberRepository.findByUser(userId) ?: throw WardTransaction.noWard()
        val wardId = me.ward.id!!
        val from = month.atDay(1)
        val to = month.atEndOfMonth()
        val roster = wardRosterRepository.findByMonth(wardId, from)
        val rows = roster?.let { wardRosterRowRepository.findAllByRoster(it.id!!) }.orEmpty()

        val lineByMember = rows.withIndex().mapNotNull { (line, row) -> row.person.member?.let { it.id to line } }.toMap()
        val members = wardMemberRepository.findAllByWard(wardId)
            .sortedWith(compareBy({ it.id != me.id }, { lineByMember[it.id] ?: Int.MAX_VALUE }))
        // 나에게는 내 근무가 언제나 모두 보인다
        val accesses = members.map { DutyAccess(it.user.id!!, SHARES, if (it.id == me.id) from else it.visibleFrom(today)) }
        val duties = sharedDutyReader.read(accesses, from, to)

        val joined = members.map {
            WardRosterPersonResponse(it.id, it.name, it.id in lineByMember, SharedDutyResponse.listOf(duties.getValue(it.user.id!!)))
        }
        val waiting = rows.filter { it.person.member == null }.map {
            val shared = sharedDutyReader.share(it.dutiesByDate(roster!!), SHARES, from, to)
            WardRosterPersonResponse(memberId = null, it.person.maskedName, inRoster = true, SharedDutyResponse.listOf(shared))
        }
        return WardRosterResponse(
            month = month,
            uploadedAt = roster?.uploadedAt,
            uploaderName = roster?.uploader?.let { uploader -> members.find { it.user.id == uploader.id }?.name },
            people = joined + waiting,
            differences = if (me.id !in lineByMember) emptyList() else
                dutyDayRepository.findRosterDifferences(userId, from, to).map { WardRosterDifferenceResponse(it.date, it.typeId) },
        )
    }

    private fun WardRosterRow.dutiesByDate(roster: WardRoster): Map<LocalDate, DutyTypeDetail> =
        duties.withIndex().mapNotNull { (index, typeId) ->
            typeId?.let(roster::typeOf)?.let { roster.monthStart.plusDays(index.toLong()) to it }
        }.toMap()

    companion object {
        /** 병동에 보이는 것: 근무와 쉬는 날. 자는 시간과 지금 상태는 보이지 않는다 */
        private val SHARES = DutySharing(duty = true, daysOff = true, sleep = false, status = false)
    }
}
