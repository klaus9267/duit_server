package duit.server.domain.ward.repository

import duit.server.domain.ward.entity.WardMember
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface WardMemberRepository : JpaRepository<WardMember, Long> {

    /** [userId] 가 들어가 있는 병동 모두 (들어간 순서) */
    @Query("SELECT m FROM WardMember m JOIN FETCH m.ward WHERE m.user.id = :userId ORDER BY m.joinedAt, m.id")
    fun findAllByUser(@Param("userId") userId: Long): List<WardMember>

    /** 들어온 순서대로 */
    @Query("SELECT m FROM WardMember m WHERE m.ward.id = :wardId ORDER BY m.joinedAt, m.id")
    fun findAllByWard(@Param("wardId") wardId: Long): List<WardMember>

    @Query("SELECT COUNT(m) FROM WardMember m WHERE m.ward.id = :wardId")
    fun countByWard(@Param("wardId") wardId: Long): Long

    /** [userId] 와 같은 병동에 있는 [memberId] 의 회원 번호. 같은 병동 사람이 아니면 null */
    @Query(
        "SELECT m.user.id FROM WardMember m WHERE m.id = :memberId " +
            "AND m.ward.id IN (SELECT mine.ward.id FROM WardMember mine WHERE mine.user.id = :userId)"
    )
    fun findColleagueId(@Param("userId") userId: Long, @Param("memberId") memberId: Long): Long?

    /** [others] 가운데 [userId] 와 같은 병동에 있는 사람. 두 병동에 함께 있으면 두 번 나오고, 먼저 들어온 쪽이 뒤다 */
    @Query(
        "SELECT new duit.server.domain.ward.repository.ColleagueRow(m.user.id, m.id, m.name, m.ward.name) FROM WardMember m " +
            "WHERE m.user.id IN :others AND m.ward.id IN (SELECT mine.ward.id FROM WardMember mine WHERE mine.user.id = :userId) ORDER BY m.id DESC"
    )
    fun findColleagues(@Param("userId") userId: Long, @Param("others") others: Collection<Long>): List<ColleagueRow>
}

/** 내 병동 가운데 내가 [memberId] 인 곳. 고르지 않으면 가장 먼저 들어간 곳이다. 2027-01-02 전에 나간 앱은 고르지 않는다 */
fun WardMemberRepository.findMine(userId: Long, memberId: Long?): WardMember? =
    findAllByUser(userId).firstOrNull { memberId == null || it.id == memberId }

/** [name] 은 병동에서 보이는 이름 */
data class ColleagueRow(val userId: Long, val memberId: Long, val name: String, val wardName: String)
