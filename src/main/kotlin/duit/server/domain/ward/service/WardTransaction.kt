package duit.server.domain.ward.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.executeRetryingDeadlock
import duit.server.domain.ward.entity.Ward
import duit.server.domain.ward.entity.WardMember
import duit.server.domain.ward.entity.owner
import duit.server.domain.ward.repository.WardMemberRepository
import duit.server.domain.ward.repository.WardRepository
import duit.server.domain.ward.repository.findMine
import jakarta.persistence.EntityNotFoundException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate

/**
 * 병동 하나를 바꾸는 트랜잭션. 병동을 먼저 잠가, 같은 병동의 요청이 겹쳐도 하나씩 지나간다.
 *
 * 잠근 뒤에 읽은 것만 믿을 수 있으므로 트랜잭션 밖에서 부른다
 */
@Component
class WardTransaction(
    private val wardRepository: WardRepository,
    private val wardMemberRepository: WardMemberRepository,
    private val transactionTemplate: TransactionTemplate,
    private val securityUtil: SecurityUtil,
) {
    /**
     * [action] 은 DB 만 바꾼다. 다른 요청과 엇갈려 되돌려지면 처음부터 한 번 더 한다.
     * 병동을 잠가도 탈퇴와 다른 병동에 들어가는 일은 막지 못한다. 그래서 그사이 없어진 회원을 가리켜 실패해도 다시 읽고 한 번 더 한다
     */
    fun <T> run(wardId: Long, action: (LockedWard) -> T): T = try {
        attempt(wardId, action)
    } catch (e: DataIntegrityViolationException) {
        attempt(wardId, action)
    }

    private fun <T> attempt(wardId: Long, action: (LockedWard) -> T): T = transactionTemplate.executeRetryingDeadlock {
        val ward = wardRepository.findForUpdate(wardId)
        val members = wardMemberRepository.findAllByWard(wardId)
        // 모두 탈퇴해 아무도 없는 병동은 매일 지운다. 그 전에도 없는 병동으로 본다
        if (ward == null || members.isEmpty()) throw EntityNotFoundException("없거나 없어진 병동입니다")
        action(LockedWard(ward, members))
    }

    /** 로그인한 사람이 들어가 있는 병동을 바꾼다. @param myId 어느 병동인지 ([findMine]) */
    fun <T> runMine(myId: Long?, action: (LockedWard, WardMember) -> T): T {
        val userId = securityUtil.getCurrentUserId()
        val wardId = wardMemberRepository.findMine(userId, myId)?.ward?.id ?: throw noWard()
        return run(wardId) { locked -> action(locked, locked.members.find { it.user.id == userId } ?: throw noWard()) }
    }

    companion object {
        fun noWard() = EntityNotFoundException("들어가 있는 병동이 없습니다")
    }
}

/** 잠근 병동과, 잠근 뒤에 읽은 사람들 (들어온 순서) */
class LockedWard(val ward: Ward, val members: List<WardMember>) {
    val owner: WardMember = members.owner()

    fun requireOwner(member: WardMember) {
        if (member !== owner) throw AccessDeniedException("병동을 맡은 사람만 할 수 있습니다")
    }

    fun requireUploader(member: WardMember) {
        if (!member.canUpload(ward.rules, isOwner = member === owner)) {
            throw AccessDeniedException("병동을 맡은 사람과 근무표를 맡은 사람만 올릴 수 있습니다")
        }
    }

    fun hasMember(userId: Long): Boolean = members.any { it.user.id == userId }

    fun member(memberId: Long): WardMember =
        members.find { it.id == memberId } ?: throw EntityNotFoundException("이미 병동에 없는 사람입니다")
}
