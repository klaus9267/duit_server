package duit.server.domain.profile.repository

import duit.server.domain.profile.entity.PublicProfile
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface PublicProfileRepository : JpaRepository<PublicProfile, Long> {

    /**
     * [userIds] 의 행을 번호 순서로 잠근다. 없으면 만든다. 순서가 같아 겹친 요청이 서로를 기다리지 않는다.
     * 회원 행도 함께 읽어 잠그므로(공유), 그사이 탈퇴하는 회원과도 한 줄로 선다. 탈퇴한 회원의 행은 만들지 않는다
     */
    @Modifying
    @Query(
        "INSERT INTO public_profiles (user_id) SELECT u.id FROM users u WHERE u.id IN (:userIds) ORDER BY u.id " +
            "ON DUPLICATE KEY UPDATE user_id = user_id",
        nativeQuery = true,
    )
    fun lockAll(@Param("userIds") userIds: Collection<Long>)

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
