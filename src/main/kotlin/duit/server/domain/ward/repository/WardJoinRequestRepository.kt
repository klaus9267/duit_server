package duit.server.domain.ward.repository

import duit.server.domain.ward.entity.WardJoinRequest
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

/** [since] 뒤에 보낸 요청만 살아 있다 */
interface WardJoinRequestRepository : JpaRepository<WardJoinRequest, Long> {

    /** 거두거나 거절된 것도 준다 (최근 것부터) */
    @Query("SELECT r FROM WardJoinRequest r JOIN FETCH r.ward WHERE r.user.id = :userId ORDER BY r.requestedAt DESC, r.id DESC")
    fun findAllByUser(@Param("userId") userId: Long): List<WardJoinRequest>

    /** 병동을 맡은 사람이 아직 답하지 않은 요청 (먼저 온 것부터) */
    @Query(
        "SELECT r FROM WardJoinRequest r WHERE r.ward.id = :wardId " +
            "AND r.status = duit.server.domain.ward.entity.WardJoinRequestStatus.WAITING AND r.requestedAt > :since " +
            "ORDER BY r.requestedAt, r.id"
    )
    fun findWaiting(@Param("wardId") wardId: Long, @Param("since") since: LocalDateTime): List<WardJoinRequest>

    @Query(
        "SELECT COUNT(r) FROM WardJoinRequest r WHERE r.ward.id = :wardId " +
            "AND r.status = duit.server.domain.ward.entity.WardJoinRequestStatus.WAITING AND r.requestedAt > :since"
    )
    fun countWaiting(@Param("wardId") wardId: Long, @Param("since") since: LocalDateTime): Long

    /** 다른 병동의 요청은 그 병동을 잠그지 않고 거둔다. 그사이 지워졌어도 실패하지 않게 바로 UPDATE 한다 */
    @Modifying
    @Query("UPDATE WardJoinRequest r SET r.status = duit.server.domain.ward.entity.WardJoinRequestStatus.CANCELLED WHERE r.id IN :ids")
    fun cancelAll(@Param("ids") ids: Collection<Long>)

    @Modifying
    @Query("DELETE FROM WardJoinRequest r WHERE r.requestedAt < :before")
    fun deleteExpired(@Param("before") before: LocalDateTime): Int
}
