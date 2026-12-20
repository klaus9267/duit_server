package duit.server.domain.eventtype.repository

import duit.server.domain.eventtype.entity.EventType
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query

interface EventTypeRepository : JpaRepository<EventType, String> {

    @Query("SELECT t FROM EventType t ORDER BY t.displayOrder, t.code")
    fun findAllOrdered(): List<EventType>

    /** 유형 목록을 바꾸는 요청(추가·수정·순서·삭제)을 한 줄로 세운다. 순서와 이름 중복을 목록 전체로 판단하기 때문이다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM EventType t ORDER BY t.displayOrder, t.code")
    fun findAllOrderedForUpdate(): List<EventType>
}
