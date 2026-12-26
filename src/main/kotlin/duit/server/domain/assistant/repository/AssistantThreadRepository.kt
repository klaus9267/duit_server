package duit.server.domain.assistant.repository

import duit.server.domain.assistant.entity.AssistantThread
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface AssistantThreadRepository : JpaRepository<AssistantThread, Long> {

    @Query("SELECT t FROM AssistantThread t WHERE t.user.id = :userId")
    fun findByUserId(@Param("userId") userId: Long): AssistantThread?

    /**
     * 차례 잠금을 잡는다. 잡은 차례가 없거나, 잡은 지 [staleBefore] 보다 오래돼(서버가 죽었다) 버려진 잠금이면 가져온다.
     * @return 잡았으면 1
     */
    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantThread t SET t.activeRunToken = :token, t.activeRunStartedAt = :now " +
            "WHERE t.user.id = :userId AND (t.activeRunToken IS NULL OR t.activeRunStartedAt < :staleBefore)"
    )
    fun acquireRun(
        @Param("userId") userId: Long,
        @Param("token") token: String,
        @Param("now") now: LocalDateTime,
        @Param("staleBefore") staleBefore: LocalDateTime,
    ): Int

    /** 긴 차례가 버려진 잠금으로 보이지 않게 잡은 시각을 늦춘다 */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE AssistantThread t SET t.activeRunStartedAt = :now WHERE t.user.id = :userId AND t.activeRunToken = :token")
    fun renewRun(@Param("userId") userId: Long, @Param("token") token: String, @Param("now") now: LocalDateTime): Int

    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantThread t SET t.activeRunToken = NULL, t.activeRunStartedAt = NULL " +
            "WHERE t.user.id = :userId AND t.activeRunToken = :token"
    )
    fun releaseRun(@Param("userId") userId: Long, @Param("token") token: String): Int

    /**
     * 요약을 바꾼다. 그 사이 다른 압축이 먼저 접었으면([expectedThroughTurnId] 가 다르면) 바꾸지 않는다.
     * @return 바꿨으면 1
     */
    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantThread t SET t.summary = :summary, t.summaryTokens = :summaryTokens, " +
            "t.summaryThroughTurnId = :throughTurnId, t.compactionCount = t.compactionCount + 1, t.updatedAt = :now " +
            "WHERE t.user.id = :userId AND COALESCE(t.summaryThroughTurnId, 0) = :expectedThroughTurnId " +
            "AND :throughTurnId > COALESCE(t.summaryThroughTurnId, 0)"
    )
    fun foldSummary(
        @Param("userId") userId: Long,
        @Param("expectedThroughTurnId") expectedThroughTurnId: Long,
        @Param("summary") summary: String,
        @Param("summaryTokens") summaryTokens: Int,
        @Param("throughTurnId") throughTurnId: Long,
        @Param("now") now: LocalDateTime,
    ): Int

    /** 지난 대화를 모두 잊는다. 돌고 있던 압축이 지운 대화를 요약해 되돌려 놓지 못하게, 접은 자리를 [throughTurnId] 로 옮긴다 */
    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantThread t SET t.summary = NULL, t.summaryTokens = 0, t.summaryThroughTurnId = :throughTurnId, t.updatedAt = :now " +
            "WHERE t.user.id = :userId"
    )
    fun forget(@Param("userId") userId: Long, @Param("throughTurnId") throughTurnId: Long, @Param("now") now: LocalDateTime): Int

    @Query("SELECT t.dutyAccess FROM AssistantThread t WHERE t.user.id = :userId")
    fun findDutyAccess(@Param("userId") userId: Long): Boolean?

    @Modifying(clearAutomatically = true)
    @Query("UPDATE AssistantThread t SET t.dutyAccess = :allowed, t.updatedAt = :now WHERE t.user.id = :userId")
    fun updateDutyAccess(@Param("userId") userId: Long, @Param("allowed") allowed: Boolean, @Param("now") now: LocalDateTime): Int

    @Modifying(clearAutomatically = true)
    @Query("UPDATE AssistantThread t SET t.memoryEnabled = :enabled, t.updatedAt = :now WHERE t.user.id = :userId")
    fun updateMemoryEnabled(@Param("userId") userId: Long, @Param("enabled") enabled: Boolean, @Param("now") now: LocalDateTime): Int
}
