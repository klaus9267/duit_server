package duit.server.domain.duty.service

import duit.server.domain.common.link.RandomTokens
import duit.server.domain.duty.entity.DutyDay
import duit.server.domain.duty.entity.DutyDayDetail
import duit.server.domain.duty.entity.DutyDayId
import duit.server.domain.duty.entity.DutyType
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.entity.DutyTypeId
import duit.server.domain.duty.repository.DutyDayRepository
import duit.server.domain.duty.repository.DutyTypeRepository
import duit.server.domain.sync.service.SyncEdit
import org.springframework.stereotype.Component
import java.time.YearMonth

/**
 * 병동 근무표에 적힌 내 근무를 내 달력에 옮긴다.
 *
 * - 비어 있던 날과 지난 근무표 그대로인 날만 바꾼다. 내가 따로 고친 날은 그대로 두고, 근무표에 무엇이 적혀 있는지만 남긴다
 * - 근무표가 비어 있는 날은 들어가 있는 병동이 채운 것만 비운다. 전 병동이 채운 날을 새 병동 근무표의 빈칸이 지우면 안 된다
 * - 근무표를 올린 사람의 근무 종류를 내가 쓰는 종류로 바꿔 적는다. 나에게 없는 종류는 더해 준다
 */
@Component
class RosterCalendar(
    private val dutyDayRepository: DutyDayRepository,
    private val dutyTypeRepository: DutyTypeRepository,
) {

    /**
     * @param roster 그 달 1일부터의 근무. 근무표가 비어 있는 날은 null
     * @param wardIds 들어가 있는 병동
     */
    fun follow(edit: SyncEdit, month: YearMonth, roster: List<RosterDuty?>, wardIds: Set<Long>) {
        val userId = edit.user.id!!
        val days = dutyDayRepository.findAllByPeriod(userId, month.atDay(1), month.atEndOfMonth()).associateBy(DutyDay::date)
        val types = MyTypes(edit, dutyTypeRepository.findAllByUserId(userId))

        for (dayOfMonth in 1..month.lengthOfMonth()) {
            val date = month.atDay(dayOfMonth)
            val duty = roster.getOrNull(dayOfMonth - 1)
            val typeId = if (duty == null) null else types.idOf(duty) ?: continue
            val day = days[date] ?: if (typeId == null) continue else dutyDayRepository.save(DutyDay(DutyDayId(userId, date), edit.user))
            if (duty == null && day.rosterWardId != null && day.rosterWardId !in wardIds) continue
            if (day.followRoster(typeId, duty?.wardId)) edit.mark(day, deleted = day.detail == DutyDayDetail())
        }
    }

    /** 내가 쓰는 근무 종류. 고치지 않은 기본 종류는 행이 없다 */
    private inner class MyTypes(private val edit: SyncEdit, rows: List<DutyType>) {
        private val rows = rows.associateByTo(LinkedHashMap()) { it.key }
        private val idByRosterId = HashMap<String, String?>()

        /** @return 내 달력에 적을 종류. 종류가 너무 많아 더할 수 없으면 null */
        fun idOf(duty: RosterDuty): String? = idByRosterId.getOrPut(duty.typeId) { find(duty) ?: add(duty) }

        private fun find(duty: RosterDuty): String? {
            // 기본 종류는 글자를 바꿔 써도 같은 근무다. 직접 만든 종류의 ID 는 사람마다 따로 붙이므로 글자까지 같아야 한다
            if (duty.typeId in DefaultDutyTypes.ids && detailOf(duty.typeId)?.kind == duty.detail.kind) return duty.typeId
            return (listOf(duty.typeId) + DefaultDutyTypes.ids + rows.keys).firstOrNull { typeId ->
                detailOf(typeId)?.let { !it.archived && it.kind == duty.detail.kind && it.letter == duty.detail.letter } ?: false
            }
        }

        private fun add(duty: RosterDuty): String? {
            if (rows.size >= DutyTypeStore.MAX_TYPES) return null
            val typeId = duty.typeId.takeIf { it !in rows && DefaultDutyTypes[it] == null } ?: RandomTokens.code(NEW_ID_LENGTH, ID_ALPHABET)
            val detail = duty.detail.copy(sortOrder = (rows.values.maxOfOrNull { it.detail.sortOrder } ?: 0) + 1)
            rows[typeId] = dutyTypeRepository.save(DutyType(DutyTypeId(edit.user.id!!, typeId), edit.user, detail)).also(edit::mark)
            return typeId
        }

        private fun detailOf(typeId: String): DutyTypeDetail? =
            rows[typeId]?.let { row -> row.detail.takeUnless { row.stamp.deleted } } ?: DefaultDutyTypes[typeId].takeIf { typeId !in rows }
    }

    companion object {
        private const val NEW_ID_LENGTH = 12
        private const val ID_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789"
    }
}

/** 병동 근무표에 적힌 하루의 근무. [typeId] 는 근무표를 올린 사람이 쓰는 종류의 ID 다 */
data class RosterDuty(val typeId: String, val detail: DutyTypeDetail, val wardId: Long)
