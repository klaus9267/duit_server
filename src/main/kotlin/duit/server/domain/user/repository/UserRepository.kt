package duit.server.domain.user.repository

import duit.server.domain.user.entity.User
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.stereotype.Repository

@Repository
interface UserRepository : JpaRepository<User, Long> {
    fun existsByNickname(nickname: String): Boolean
    fun findByProviderId(providerId: String): User?

    // 같은 회원의 탈퇴 요청이 겹치면 뒤의 요청은 앞의 탈퇴가 끝나기를 기다렸다가 null 을 받는다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findForUpdateById(id: Long): User?
}
