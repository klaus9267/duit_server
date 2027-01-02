package duit.server.domain.assistant.service

import duit.server.domain.assistant.entity.AssistantMemory
import duit.server.domain.assistant.entity.AssistantMemoryCategory
import duit.server.domain.assistant.entity.AssistantMemorySource
import duit.server.domain.assistant.guard.AssistantInputSanitizer
import duit.server.domain.assistant.repository.AssistantMemoryRepository
import duit.server.domain.assistant.repository.AssistantThreadRepository
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * 사용자별 기억. 매 차례 프롬프트에 전부 들어가므로 개수와 길이를 제한하고, 같은 내용은 두 번 두지 않는다.
 */
@Service
@Transactional(readOnly = true)
class AssistantMemoryService(
    private val memoryRepository: AssistantMemoryRepository,
    private val threadRepository: AssistantThreadRepository,
    private val userRepository: UserRepository,
) {
    fun list(userId: Long): List<AssistantMemory> = memoryRepository.findAllOwned(userId)

    fun isEnabled(userId: Long): Boolean = threadRepository.findByUserId(userId)?.memoryEnabled ?: true

    /**
     * 새로 기억하거나 [replaceId] 의 기억을 고친다.
     * @throws IllegalArgumentException 내용이 비었거나 너무 길다
     * @throws IllegalStateException 기억이 꺼져 있거나 가득 찼다
     */
    @Transactional
    fun save(
        userId: Long,
        category: AssistantMemoryCategory,
        content: String,
        source: AssistantMemorySource,
        replaceId: Long? = null,
    ): AssistantMemory {
        val normalized = normalize(content)
        require(normalized.isNotEmpty()) { "기억할 내용이 비었습니다" }
        require(normalized.length <= AssistantMemory.MAX_CONTENT_LENGTH) { "기억은 ${AssistantMemory.MAX_CONTENT_LENGTH}자 이하로 줄여 주세요" }
        check(isEnabled(userId)) { "사용자가 기억 기능을 꺼 두었습니다" }

        if (replaceId != null) {
            val memory = memoryRepository.findOwned(userId, replaceId)
                ?: throw IllegalArgumentException("기억 #$replaceId 를 찾을 수 없습니다")
            memory.revise(category, normalized, source)
            return memory
        }
        val existing = memoryRepository.findAllOwned(userId)
        existing.firstOrNull { it.content.equals(normalized, ignoreCase = true) }?.let { return it }
        check(existing.size < MAX_MEMORIES) { "기억이 가득 찼습니다 (${MAX_MEMORIES}개). 덜 중요한 기억을 지우거나 replaceId 로 바꿔 주세요" }
        return memoryRepository.save(
            AssistantMemory(user = userRepository.getReferenceById(userId), category = category, content = normalized, source = source)
        )
    }

    /** 사용자가 기억을 고친다 (보낸 값만) */
    @Transactional
    fun update(userId: Long, memoryId: Long, category: AssistantMemoryCategory?, content: String?): AssistantMemory {
        val memory = memoryRepository.findOwned(userId, memoryId) ?: throw EntityNotFoundException("기억을 찾을 수 없습니다")
        val normalized = content?.let(::normalize) ?: memory.content
        require(normalized.isNotEmpty()) { "기억할 내용이 비었습니다" }
        require(normalized.length <= AssistantMemory.MAX_CONTENT_LENGTH) { "기억은 ${AssistantMemory.MAX_CONTENT_LENGTH}자 이하로 줄여 주세요" }
        memory.revise(category ?: memory.category, normalized, AssistantMemorySource.USER)
        return memory
    }

    @Transactional
    fun delete(userId: Long, memoryIds: Collection<Long>): Int = memoryIds.distinct().sumOf { memoryRepository.deleteOwned(userId, it) }

    @Transactional
    fun deleteAll(userId: Long): Int = memoryRepository.deleteAllOwned(userId)

    @Transactional
    fun setEnabled(userId: Long, enabled: Boolean, now: LocalDateTime = LocalDateTime.now()) {
        threadRepository.updateMemoryEnabled(userId, enabled, now)
    }

    /** 기억은 매번 지시문 바로 뒤에 들어간다. 줄을 바꿔 새 규칙처럼 보이거나 보이지 않는 글을 숨기지 못하게 한 줄로 다듬는다 */
    private fun normalize(content: String) = AssistantInputSanitizer.oneLine(content)

    companion object {
        const val MAX_MEMORIES = 40
    }
}
