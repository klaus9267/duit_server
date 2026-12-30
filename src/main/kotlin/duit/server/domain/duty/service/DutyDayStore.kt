package duit.server.domain.duty.service

import duit.server.domain.duty.entity.DutyDay
import duit.server.domain.duty.entity.DutyDayDetail
import duit.server.domain.duty.entity.DutyDayId
import duit.server.domain.duty.repository.DutyDayRepository
import duit.server.domain.sync.service.SyncKeys
import duit.server.domain.sync.service.SyncStore
import duit.server.domain.user.entity.User
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Component
import java.time.LocalDate

@Component
class DutyDayStore(
    private val dutyDayRepository: DutyDayRepository,
) : SyncStore<DutyDayDetail, DutyDay> {

    override val collections: Set<String> = setOf(DutyDay.COLLECTION)

    override fun valueType(collection: String): Class<DutyDayDetail> = DutyDayDetail::class.java

    override fun requireValidKey(collection: String, key: String) =
        require(SyncKeys.isDate(key)) { "key 는 2000~2099년의 날짜여야 합니다" }

    // 바뀐 날은 대개 한 달 안에 모여 있다. 날짜 수마다 다른 IN 쿼리를 만들지 않고 처음과 끝 사이를 읽는다
    override fun find(userId: Long, collection: String, keys: Collection<String>): List<DutyDay> =
        dutyDayRepository.findAllByPeriod(userId, from = LocalDate.parse(keys.min()), to = LocalDate.parse(keys.max()))

    override fun findChanged(userId: Long, after: Long, upTo: Long, limit: Limit): List<DutyDay> =
        dutyDayRepository.findChanged(userId, after, upTo, limit)

    override fun create(user: User, collection: String, key: String): DutyDay =
        dutyDayRepository.save(DutyDay(DutyDayId(user.id!!, LocalDate.parse(key)), user))

    override fun read(row: DutyDay): DutyDayDetail = row.detail

    override fun write(row: DutyDay, value: DutyDayDetail?) {
        row.detail = value ?: DutyDayDetail()
    }
}
