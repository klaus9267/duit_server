package duit.server.domain.plus.repository

import duit.server.domain.plus.entity.PlusStore
import duit.server.domain.plus.entity.PlusSubscription
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface PlusSubscriptionRepository : JpaRepository<PlusSubscription, Long> {

    /** 지금 플러스를 쓰면 이번 기간에 약속한 하루 질문 수, 아니면 null */
    @Query("SELECT MAX(s.dailyQuestions) FROM PlusSubscription s WHERE s.user.id = :userId AND s.plusUntil > :now")
    fun findPromisedQuestions(@Param("userId") userId: Long, @Param("now") now: LocalDateTime): Int?

    @Query("SELECT s FROM PlusSubscription s WHERE s.user.id = :userId")
    fun findAllByUserId(@Param("userId") userId: Long): List<PlusSubscription>

    @Query("SELECT s.id FROM PlusSubscription s WHERE s.store = :store AND s.purchaseKey = :purchaseKey")
    fun findId(@Param("store") store: PlusStore, @Param("purchaseKey") purchaseKey: String): Long?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM PlusSubscription s WHERE s.id = :id")
    fun findForUpdate(@Param("id") id: Long): PlusSubscription?

    /** 답을 듣지 못하고 있는 것부터. 스토어가 멈춘 동안 묻던 것에 계속 물어야 얼마나 오래 멈췄는지 안다 */
    @Query(
        "SELECT new duit.server.domain.plus.repository.DuePurchase(s.id, s.store, s.purchaseKey, s.purchaseToken, s.sandbox) " +
            "FROM PlusSubscription s WHERE s.nextCheckAt <= :now ORDER BY s.checkFailures DESC, s.nextCheckAt"
    )
    fun findDue(@Param("now") now: LocalDateTime, limit: Limit): List<DuePurchase>

    @Modifying
    @Query("UPDATE PlusSubscription s SET s.nextCheckAt = :now WHERE s.store = :store AND s.purchaseKey = :purchaseKey")
    fun checkSoon(@Param("store") store: PlusStore, @Param("purchaseKey") purchaseKey: String, @Param("now") now: LocalDateTime): Int
}

/** 스토어에 다시 물을 때가 된 구독 */
data class DuePurchase(
    val id: Long,
    val store: PlusStore,
    val purchaseKey: String,
    val purchaseToken: String?,
    val sandbox: Boolean,
)
