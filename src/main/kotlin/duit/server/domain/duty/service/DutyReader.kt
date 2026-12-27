package duit.server.domain.duty.service

import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.repository.DutyDayRepository
import duit.server.domain.duty.repository.DutyTypeRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

/** 근무표를 읽는 곳. 지운 날, 희망 오프만 낸 날, 서버가 종류를 모르는 날은 주지 않는다 */
@Component
@Transactional(readOnly = true)
class DutyReader(
    private val dutyDayRepository: DutyDayRepository,
    private val dutyTypeRepository: DutyTypeRepository,
) {

    /** 근무를 하루라도 넣었는지 */
    fun hasDuties(userId: Long): Boolean = dutyDayRepository.countDutyDays(userId) > 0

    /** @return 회원마다 날짜별 근무. 근무가 하나도 없는 회원은 빠진다 */
    fun read(userIds: Collection<Long>, from: LocalDate, to: LocalDate): Map<Long, Map<LocalDate, DutyTypeDetail>> {
        if (userIds.isEmpty()) return emptyMap()
        val days = dutyDayRepository.findDutyDays(userIds, from, to)
        if (days.isEmpty()) return emptyMap()

        val types = dutyTypeRepository.findDetails(days.mapTo(HashSet()) { it.userId })
            .associateBy({ it.userId to it.typeId }, { it.detail })
        return days.groupBy { it.userId }.mapValues { (userId, daysOfUser) ->
            daysOfUser.mapNotNull { day ->
                (types[userId to day.typeId] ?: DefaultDutyTypes[day.typeId])?.let { day.date to it }
            }.toMap()
        }
    }
}
