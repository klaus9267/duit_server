package duit.server.domain.assistant.repository

import duit.server.domain.assistant.entity.AssistantMemory
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface AssistantMemoryRepository : JpaRepository<AssistantMemory, Long> {

    @Query("SELECT m FROM AssistantMemory m WHERE m.user.id = :userId ORDER BY m.id")
    fun findAllOwned(@Param("userId") userId: Long): List<AssistantMemory>

    @Query("SELECT m FROM AssistantMemory m WHERE m.user.id = :userId AND m.id = :memoryId")
    fun findOwned(@Param("userId") userId: Long, @Param("memoryId") memoryId: Long): AssistantMemory?

    @Query("SELECT COUNT(m) FROM AssistantMemory m WHERE m.user.id = :userId")
    fun countOwned(@Param("userId") userId: Long): Long

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM AssistantMemory m WHERE m.user.id = :userId AND m.id = :memoryId")
    fun deleteOwned(@Param("userId") userId: Long, @Param("memoryId") memoryId: Long): Int

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM AssistantMemory m WHERE m.user.id = :userId")
    fun deleteAllOwned(@Param("userId") userId: Long): Int
}
