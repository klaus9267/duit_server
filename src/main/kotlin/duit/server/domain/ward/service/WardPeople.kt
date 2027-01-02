package duit.server.domain.ward.service

import duit.server.domain.ward.entity.WardMember
import duit.server.domain.ward.entity.WardOptOut
import duit.server.domain.ward.entity.WardPerson
import duit.server.domain.ward.entity.WardRosterRow
import duit.server.domain.ward.repository.WardOptOutRepository
import duit.server.domain.ward.repository.WardPersonRepository
import duit.server.domain.ward.repository.WardRosterRowRepository
import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.TreeSet

/** 근무표에 적힌 사람과 들어온 회원을 이름으로 잇는다. 바꾸는 일은 [WardTransaction] 안에서만 부른다 */
@Component
class WardPeople(
    private val wardPersonRepository: WardPersonRepository,
    private val wardRosterRowRepository: WardRosterRowRepository,
    private val wardOptOutRepository: WardOptOutRepository,
    private val wardRosterFiller: WardRosterFiller,
    private val wardNames: WardNames,
) {

    /** 근무표에서 그 이름을 찾는다. 올라온 근무표가 없거나 없는 이름이면 null */
    fun find(wardId: Long, name: String): WardPerson? =
        if (wardNames.available) wardPersonRepository.findAllByNames(wardId, listOf(wardNames.hash(wardId, name))).firstOrNull() else null

    /** 근무표에 있는 이름들만 고른다 */
    fun namesInRosters(wardId: Long, names: Collection<String>): Set<String> {
        if (names.isEmpty() || !wardNames.available) return emptySet()
        val hashes = names.associateWith { wardNames.hash(wardId, it) }
        val known = wardPersonRepository.findAllByNames(wardId, hashes.values).mapTo(HashSet()) { it.nameHash }
        return hashes.filterValues { it in known }.keys
    }

    /**
     * [member] 를 근무표의 [person] 으로 잇고, 올라와 있는 달을 모두 달력에 채우게 한다.
     * 앞서 다른 사람으로 이어져 있었으면 그 이름으로 채운 근무는 달력에서 빠진다
     *
     * @return 근무표에 적힌 그 사람의 근무 수
     */
    fun link(member: WardMember, person: WardPerson, now: LocalDateTime): Int {
        val rows = wardRosterRowRepository.findAllByPerson(person.id!!)
        if (person.member?.id == member.id) return rows.sumOf { it.dutyCount }

        check(person.member == null) { "근무표의 그 이름으로 이미 들어온 사람이 있습니다" }
        // 한 회원은 근무표의 한 사람이라 앞서 이어 둔 것을 먼저 푼다
        val previousRows = release(member)
        person.member = member
        refill(member, rows + previousRows, now)
        return rows.sumOf { it.dutyCount }
    }

    /** [member] 를 근무표의 이름에서 푼다. 그 이름으로 채운 근무는 달력에서 빠진다 */
    fun unlink(member: WardMember, now: LocalDateTime) = refill(member, release(member), now)

    /** 이름마다 근무표의 사람을 찾고, 처음 보는 이름이면 만든다. 근무표보다 먼저 들어온 회원도 이름이 같으면 잇는다 */
    fun resolve(locked: LockedWard, names: List<String>): List<WardPerson> {
        val wardId = locked.ward.id!!
        val hashes = names.map { wardNames.hash(wardId, it) }
        val known = wardPersonRepository.findAllByNames(wardId, hashes).associateBy { it.nameHash }
        val people = names.zip(hashes) { name, hash ->
            known[hash] ?: wardPersonRepository.save(WardPerson(ward = locked.ward, maskedName = WardNames.mask(name), nameHash = hash))
        }

        val linkedIds = wardPersonRepository.findLinkedMemberIds(wardId).toSet()
        val unlinked = locked.members.filter { it.id !in linkedIds }.asReversed().associateBy { wardNames.hash(wardId, it.name) }
        people.filter { it.member == null }.forEach { it.member = unlinked[it.nameHash] }
        return people
    }

    /** [names] 가운데 근무표에서 빼 달라고 한 이름. 그 이름으로 들어온 회원이 있으면 스스로 들어온 것이라 빼지 않는다 */
    fun optedOut(locked: LockedWard, names: List<String>): Set<String> {
        val wardId = locked.ward.id!!
        val hashes = wardOptOutRepository.findNameHashes(wardId)
        if (hashes.isEmpty()) return emptySet()
        val joined = locked.members.mapTo(HashSet()) { wardNames.hash(wardId, it.name) }
        return names.filterTo(HashSet()) { name -> wardNames.hash(wardId, name).let { it in hashes && it !in joined } }
    }

    /** 근무표에서 [name] 을 빼고 앞으로도 저장하지 않는다. @return 줄을 지운 달 */
    fun optOut(locked: LockedWard, name: String, now: LocalDateTime): List<YearMonth> {
        val wardId = locked.ward.id!!
        val nameHash = wardNames.hash(wardId, name)
        check(locked.members.none { wardNames.hash(wardId, it.name) == nameHash }) { "그 이름으로 들어온 회원이 있습니다. 앱에서 병동을 나가면 근무표에서 빠집니다" }

        if (nameHash !in wardOptOutRepository.findNameHashes(wardId)) {
            wardOptOutRepository.save(WardOptOut(ward = locked.ward, nameHash = nameHash, createdAt = now))
        }
        val person = find(wardId, name) ?: return emptyList()
        val months = wardRosterRowRepository.findAllByPerson(person.id!!).map { YearMonth.from(it.roster.monthStart) }
        wardPersonRepository.deleteAllByIdInBatch(listOf(person.id))
        return months
    }

    /** 잘못 뺀 것을 되돌린다. 지운 줄은 근무표를 다시 올려야 생긴다 */
    fun cancelOptOut(locked: LockedWard, name: String) {
        val wardId = locked.ward.id!!
        wardOptOutRepository.deleteByName(wardId, wardNames.hash(wardId, name))
    }

    /** [member] 가 떠난 자리를 들어오지 않은 사람의 줄로 되돌린다. @return 풀린 사람의 근무표 줄 */
    fun release(member: WardMember): List<WardRosterRow> {
        val person = wardPersonRepository.findByMember(member.id!!) ?: return emptyList()
        val rows = wardRosterRowRepository.findAllByPerson(person.id!!)
        person.member = null
        rows.forEach(WardRosterRow::forgetReasons)
        wardPersonRepository.flush()
        if (person.nameHash in wardOptOutRepository.findNameHashes(person.ward.id!!)) wardPersonRepository.deleteAllByIdInBatch(listOf(person.id))
        return rows
    }

    private fun refill(member: WardMember, rows: List<WardRosterRow>, now: LocalDateTime) =
        wardRosterFiller.request(listOf(member.user.id!!), rows.mapTo(TreeSet()) { it.roster.monthStart }, now)
}
