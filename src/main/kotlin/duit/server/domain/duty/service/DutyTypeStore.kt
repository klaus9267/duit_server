package duit.server.domain.duty.service

import duit.server.domain.duty.entity.DutyType
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.entity.DutyTypeId
import duit.server.domain.duty.repository.DutyTypeRepository
import duit.server.domain.sync.service.SyncFullException
import duit.server.domain.sync.service.SyncStore
import duit.server.domain.user.entity.User
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Component

@Component
class DutyTypeStore(
    private val dutyTypeRepository: DutyTypeRepository,
) : SyncStore<DutyTypeDetail, DutyType> {

    override val collections: Set<String> = setOf(DutyType.COLLECTION)

    override fun valueType(collection: String): Class<DutyTypeDetail> = DutyTypeDetail::class.java

    override fun requireValidKey(collection: String, key: String) = DutyType.requireValidId(key)

    // 한 사람의 종류는 많아야 [MAX_TYPES] 개라 통째로 읽는다
    override fun find(userId: Long, collection: String, keys: Collection<String>): List<DutyType> =
        dutyTypeRepository.findAllByUserId(userId)

    override fun findChanged(userId: Long, after: Long, upTo: Long, limit: Limit): List<DutyType> =
        dutyTypeRepository.findChanged(userId, after, upTo, limit)

    override fun create(user: User, collection: String, key: String): DutyType {
        if (dutyTypeRepository.countByUserId(user.id!!) >= MAX_TYPES) throw SyncFullException("근무 종류는 ${MAX_TYPES}개까지 만들 수 있습니다")
        return dutyTypeRepository.save(DutyType(DutyTypeId(user.id!!, key), user))
    }

    override fun read(row: DutyType): DutyTypeDetail = row.detail

    // 지운 종류를 가리키던 지난 근무표가 이름과 시간을 잃지 않게 내용은 남긴다
    override fun write(row: DutyType, value: DutyTypeDetail?) {
        row.detail = value ?: row.detail
    }

    companion object {
        /** 지운 것까지 센다 */
        const val MAX_TYPES = 200
    }
}
