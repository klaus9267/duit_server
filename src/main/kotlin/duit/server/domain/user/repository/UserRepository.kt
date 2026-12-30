package duit.server.domain.user.repository

import duit.server.domain.user.entity.User
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface UserRepository : JpaRepository<User, Long> {
    fun existsByNickname(nickname: String): Boolean
    fun findByProviderId(providerId: String): User?

    // 같은 회원의 탈퇴 요청이 겹치면 뒤의 요청은 앞의 탈퇴가 끝나기를 기다렸다가 null 을 받는다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findForUpdateById(id: Long): User?

    /** 푸시를 켰는지만 한 번에. 회원 엔티티로 읽으면 관리자 정보를 회원마다 따로 조회한다 */
    @Query(
        "SELECT new duit.server.domain.user.repository.UserPushRow(u.id, u.alarmSettings.push) " +
            "FROM User u WHERE u.id IN :userIds"
    )
    fun findPushSettings(@Param("userIds") userIds: Collection<Long>): List<UserPushRow>
}

/** [push] 가 null 이면 알림 설정이 없는 예전 회원이다 (꺼짐) */
data class UserPushRow(val userId: Long, val push: Boolean?)
