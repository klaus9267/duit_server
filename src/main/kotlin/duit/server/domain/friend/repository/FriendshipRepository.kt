package duit.server.domain.friend.repository

import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.friend.entity.Friendship
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate
import java.time.LocalDateTime

interface FriendshipRepository : JpaRepository<Friendship, Long> {

    /** 내 친구 모두 (친구가 된 순서). 친구가 나에게 보여 주는 것은 상대 쪽 행에서 읽는다 */
    @Query(
        """
        SELECT new duit.server.domain.friend.repository.FriendRow(
            mine.id, friend.id, COALESCE(profile.name, friend.nickname), mine.favorite, mine.shares, theirs.shares, mine.createdAt)
        FROM Friendship mine
            JOIN mine.friend friend
            JOIN Friendship theirs ON theirs.user.id = mine.friend.id AND theirs.friend.id = mine.user.id
            LEFT JOIN PublicProfile profile ON profile.userId = friend.id
        WHERE mine.user.id = :userId
        ORDER BY mine.id
        """
    )
    fun findFriends(@Param("userId") userId: Long): List<FriendRow>

    /** 내 친구 목록의 [friendId] 가 가리키는 회원. 내 친구가 아니면 null */
    @Query("SELECT f.friend.id FROM Friendship f WHERE f.id = :friendId AND f.user.id = :userId")
    fun findFriendUserId(@Param("userId") userId: Long, @Param("friendId") friendId: Long): Long?

    /** [userId] 의 친구 목록에서 [otherId] 를 가리키는 번호. 친구가 아니면 null */
    @Query("SELECT f.id FROM Friendship f WHERE f.user.id = :userId AND f.friend.id = :otherId")
    fun findFriendId(@Param("userId") userId: Long, @Param("otherId") otherId: Long): Long?

    @Query("SELECT f.id FROM Friendship f WHERE f.user.id = :userId AND f.id IN :friendIds")
    fun findExistingIds(@Param("userId") userId: Long, @Param("friendIds") friendIds: Collection<Long>): List<Long>

    /** [userIds] 끼리 친구인 것 모두. 한 쌍이 두 행이다 */
    @Query(
        "SELECT new duit.server.domain.friend.repository.FriendshipRow(f.id, f.user.id, f.friend.id) FROM Friendship f " +
            "WHERE f.user.id IN :userIds AND f.friend.id IN :userIds"
    )
    fun findAllAmong(@Param("userIds") userIds: Collection<Long>): List<FriendshipRow>

    /** [userId] 의 친구 목록에서 [otherIds] 를 가리키는 것 */
    @Query(
        "SELECT new duit.server.domain.friend.repository.FriendshipRow(f.id, f.user.id, f.friend.id) FROM Friendship f " +
            "WHERE f.user.id = :userId AND f.friend.id IN :otherIds"
    )
    fun findAllTo(@Param("userId") userId: Long, @Param("otherIds") otherIds: Collection<Long>): List<FriendshipRow>

    /**
     * [userIds] 를 모두 서로 친구로 잇는다. [skipped] 는 잇지 않을 짝 (`나-상대` 로 적은 회원 번호, 양쪽 방향).
     * 한 짝씩 넣으면 50명일 때 2,450번이라 한 문장으로 넣는다
     */
    @Modifying
    @Query(
        """
        INSERT INTO friendships (user_id, friend_id, shows_duty, shows_days_off, shows_sleep, shows_status, favorite, created_at)
        SELECT a.id, b.id, :#{#shares.duty}, :#{#shares.daysOff}, :#{#shares.sleep}, :#{#shares.status}, FALSE, :now
        FROM users a JOIN users b ON b.id <> a.id
        WHERE a.id IN (:userIds) AND b.id IN (:userIds) AND CONCAT(a.id, '-', b.id) NOT IN (:skipped)
        ORDER BY a.id, b.id
        """,
        nativeQuery = true,
    )
    fun connectAll(
        @Param("userIds") userIds: Collection<Long>,
        @Param("skipped") skipped: Collection<String>,
        @Param("shares") shares: DutySharing,
        @Param("now") now: LocalDateTime,
    )

    @Query("SELECT COUNT(f) FROM Friendship f WHERE f.user.id = :userId")
    fun countFriends(@Param("userId") userId: Long): Long

    /** [userIds] 가운데 친구가 [max] 명을 넘은 사람이 있는지 */
    @Query("SELECT COUNT(f) FROM Friendship f WHERE f.user.id IN :userIds GROUP BY f.user.id HAVING COUNT(f) > :max")
    fun findCountsOver(@Param("userIds") userIds: Collection<Long>, @Param("max") max: Int): List<Long>

    /** null 인 것은 그대로 둔다 */
    @Modifying
    @Query(
        """
        UPDATE Friendship f SET
            f.favorite = COALESCE(:favorite, f.favorite),
            f.shares.duty = COALESCE(:duty, f.shares.duty),
            f.shares.daysOff = COALESCE(:daysOff, f.shares.daysOff),
            f.shares.sleep = COALESCE(:sleep, f.shares.sleep),
            f.shares.status = COALESCE(:status, f.shares.status)
        WHERE f.user.id = :userId AND f.id IN :friendIds
        """
    )
    fun update(
        @Param("userId") userId: Long,
        @Param("friendIds") friendIds: Collection<Long>,
        @Param("favorite") favorite: Boolean?,
        @Param("duty") duty: Boolean?,
        @Param("daysOff") daysOff: Boolean?,
        @Param("sleep") sleep: Boolean?,
        @Param("status") status: Boolean?,
    )

    /** 두 사람을 잇는 두 행. 친구가 아니면 비어 있다 */
    @Query(
        "SELECT f.id FROM Friendship f WHERE (f.user.id = :userId AND f.friend.id = :otherId) " +
            "OR (f.user.id = :otherId AND f.friend.id = :userId)"
    )
    fun findPairIds(@Param("userId") userId: Long, @Param("otherId") otherId: Long): List<Long>
}

data class FriendshipRow(val friendId: Long, val userId: Long, val otherId: Long)

data class FriendRow(
    val friendId: Long,
    val userId: Long,
    val name: String,
    val favorite: Boolean,
    /** 내가 친구에게 보여 주는 것 */
    val shares: DutySharing,
    /** 친구가 나에게 보여 주는 것 */
    val sharesWithMe: DutySharing,
    val createdAt: LocalDateTime,
) {
    /** 친구가 된 달부터 서로의 근무가 보인다. 그 전의 근무는 보여 주기로 한 적이 없다 */
    val visibleFrom: LocalDate = createdAt.toLocalDate().withDayOfMonth(1)
}
