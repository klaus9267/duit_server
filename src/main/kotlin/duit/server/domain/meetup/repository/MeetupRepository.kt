package duit.server.domain.meetup.repository

import duit.server.domain.meetup.entity.Meetup
import duit.server.domain.meetup.entity.MeetupAnswer
import duit.server.domain.meetup.entity.MeetupGuest
import duit.server.domain.meetup.entity.MeetupPlan
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface MeetupRepository : JpaRepository<Meetup, Long> {

    @Query("SELECT m FROM Meetup m WHERE m.user.id = :userId AND m.meetOn >= :from ORDER BY m.meetOn")
    fun findAllByHost(@Param("userId") userId: Long, @Param("from") from: LocalDate): List<Meetup>

    @Query("SELECT m FROM Meetup m WHERE m.user.id = :userId AND m.meetOn = :meetOn")
    fun findByHost(@Param("userId") userId: Long, @Param("meetOn") meetOn: LocalDate): Meetup?

    @Query("SELECT COUNT(m) FROM Meetup m WHERE m.user.id = :userId AND m.meetOn >= :from")
    fun countByHost(@Param("userId") userId: Long, @Param("from") from: LocalDate): Long

    @Modifying
    @Query("DELETE FROM Meetup m WHERE m.meetOn < :before")
    fun deletePast(@Param("before") before: LocalDate): Int
}

interface MeetupGuestRepository : JpaRepository<MeetupGuest, Long> {

    /** [userId] 가 부른 친구들. 친구를 끊은 사람은 없다 */
    @Query(
        """
        SELECT new duit.server.domain.meetup.repository.MeetupGuestRow(
            guest.id, meetup.id, friendship.id, friend.id, COALESCE(profile.name, friend.nickname), guest.answer)
        FROM MeetupGuest guest
            JOIN guest.meetup meetup
            JOIN guest.friendship friendship
            JOIN friendship.friend friend
            LEFT JOIN PublicProfile profile ON profile.userId = friend.id
        WHERE meetup.user.id = :userId AND meetup.meetOn BETWEEN :from AND :to
        ORDER BY guest.id
        """
    )
    fun findGuests(
        @Param("userId") userId: Long,
        @Param("from") from: LocalDate,
        @Param("to") to: LocalDate,
    ): List<MeetupGuestRow>

    /** 친구들이 [userId] 를 부른 약속. 부른 친구는 [userId] 의 친구 목록에 있는 번호로 준다 */
    @Query(
        """
        SELECT new duit.server.domain.meetup.repository.MeetupInvitationRow(
            guest.id, meetup.meetOn, meetup.plan, mine.id, COALESCE(profile.name, host.nickname), guest.answer)
        FROM Friendship theirs
            JOIN MeetupGuest guest ON guest.friendship.id = theirs.id
            JOIN guest.meetup meetup
            JOIN theirs.user host
            JOIN Friendship mine ON mine.user.id = theirs.friend.id AND mine.friend.id = host.id
            LEFT JOIN PublicProfile profile ON profile.userId = host.id
        WHERE theirs.friend.id = :userId AND meetup.meetOn >= :from
        ORDER BY meetup.meetOn, guest.id
        """
    )
    fun findInvitations(@Param("userId") userId: Long, @Param("from") from: LocalDate): List<MeetupInvitationRow>

    /** [userId] 를 부른 사람. 내가 불린 약속이 아니면 null */
    @Query("SELECT g.meetup.user.id FROM MeetupGuest g WHERE g.id = :guestId AND g.friendship.friend.id = :userId")
    fun findHostId(@Param("userId") userId: Long, @Param("guestId") guestId: Long): Long?

    @Query("SELECT g FROM MeetupGuest g JOIN FETCH g.meetup WHERE g.id = :guestId AND g.friendship.friend.id = :userId")
    fun findByGuest(@Param("userId") userId: Long, @Param("guestId") guestId: Long): MeetupGuest?
}

data class MeetupGuestRow(
    val id: Long,
    val meetupId: Long,
    val friendId: Long,
    val userId: Long,
    val name: String,
    val answer: MeetupAnswer?,
)

data class MeetupInvitationRow(
    val id: Long,
    val meetOn: LocalDate,
    val plan: MeetupPlan,
    val hostFriendId: Long,
    val hostName: String,
    val answer: MeetupAnswer?,
)
