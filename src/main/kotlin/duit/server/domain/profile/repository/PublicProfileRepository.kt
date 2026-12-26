package duit.server.domain.profile.repository

import duit.server.domain.profile.entity.PublicProfile
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface PublicProfileRepository : JpaRepository<PublicProfile, Long> {

    /**
     * [userId] 의 행을 잠근다. 없으면 만든다. 회원 행도 함께 읽어 잠그므로(공유), 그사이 탈퇴하는 회원과도 한 줄로 선다.
     * 탈퇴한 회원이면 아무것도 하지 않는다.
     *
     * 여러 사람도 한 사람씩 잠근다. `IN (…)` 으로 한꺼번에 찾으면 표가 작을 때 MySQL 이 통째로 읽으며 남의 행까지 잠근다
     */
    @Modifying
    @Query(
        "INSERT INTO public_profiles (user_id) SELECT u.id FROM users u WHERE u.id = :userId ON DUPLICATE KEY UPDATE user_id = user_id",
        nativeQuery = true,
    )
    fun lock(@Param("userId") userId: Long)

    @Query(
        "SELECT new duit.server.domain.profile.repository.PublicNameRow(u.id, COALESCE(p.name, u.nickname)) " +
            "FROM User u LEFT JOIN PublicProfile p ON p.userId = u.id WHERE u.id IN :userIds"
    )
    fun findNames(@Param("userIds") userIds: Collection<Long>): List<PublicNameRow>

    @Modifying
    @Query("UPDATE PublicProfile p SET p.name = :name WHERE p.userId = :userId")
    fun updateName(@Param("userId") userId: Long, @Param("name") name: String?)
}

/** 남에게 보이는 이름 */
data class PublicNameRow(val userId: Long, val name: String)
