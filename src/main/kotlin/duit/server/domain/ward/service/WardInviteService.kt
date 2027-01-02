package duit.server.domain.ward.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.limit.CodeAttemptLimiter
import duit.server.domain.common.link.WebLinks
import duit.server.domain.ward.dto.WardCodeRequest
import duit.server.domain.ward.dto.WardInviteResponse
import duit.server.domain.ward.dto.WardNameRequest
import duit.server.domain.ward.dto.WardNameResponse
import duit.server.domain.ward.dto.WardPreviewResponse
import duit.server.domain.ward.entity.Ward
import duit.server.domain.ward.entity.WardInvite
import duit.server.domain.ward.repository.WardMemberRepository
import duit.server.domain.ward.repository.WardRepository
import duit.server.domain.ward.repository.WardRosterRepository
import duit.server.domain.ward.repository.WardRosterRowRepository
import duit.server.domain.ward.repository.findMine
import duit.server.domain.ward.repository.newInvite
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * 병동 초대를 보내고, 받은 초대를 들어가기 전에 살펴본다. 들어가기 전에는 병동 이름과 사람 수만 보인다.
 *
 * 닫힌 초대, 없는 초대, 아무도 없는 병동의 초대는 모두 같은 404 로 답한다
 */
@Service
@Transactional(readOnly = true)
class WardInviteService(
    private val wardRepository: WardRepository,
    private val wardMemberRepository: WardMemberRepository,
    private val wardRosterRepository: WardRosterRepository,
    private val wardRosterRowRepository: WardRosterRowRepository,
    private val wardPeople: WardPeople,
    private val wardTransaction: WardTransaction,
    private val codeAttemptLimiter: CodeAttemptLimiter,
    private val webLinks: WebLinks,
    private val securityUtil: SecurityUtil,
) {

    /** 지금 열리는 초대. 7일이 지났으면 새로 만들어 준다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun get(myId: Long?, now: LocalDateTime = LocalDateTime.now()): WardInviteResponse {
        val ward = wardMemberRepository.findMine(securityUtil.getCurrentUserId(), myId)?.ward ?: throw WardTransaction.noWard()
        return if (ward.invite.isOpen(now)) responseOf(ward) else renew(myId, now) { !it.isOpen(now) }
    }

    /** 새 코드와 링크로 바꾼다. 전에 보낸 것은 이제 열리지 않는다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun renew(myId: Long?, now: LocalDateTime = LocalDateTime.now()): WardInviteResponse = renew(myId, now) { true }

    /** 불러 준 코드로 병동을 찾는다. 로그인하지 않아도 된다 */
    fun find(request: WardCodeRequest, clientIp: String, now: LocalDateTime = LocalDateTime.now()): WardPreviewResponse {
        val userId = securityUtil.getCurrentUserIdOrNull()
        val ward = codeAttemptLimiter.attempt(userId, clientIp) {
            WardInvite.codeOf(request.code)?.let(wardRepository::findByInviteCode)?.takeIf { it.invite.isOpen(now) }
        } ?: throw closedInvite()
        return previewOf(ward, userId)
    }

    /** 링크나 QR 로 받은 초대를 본다. 로그인하지 않아도 된다 */
    fun open(token: String, now: LocalDateTime = LocalDateTime.now()): WardPreviewResponse =
        previewOf(findOpen(token, now), securityUtil.getCurrentUserIdOrNull())

    /** 올라와 있는 근무표에서 내 이름을 찾아, 들어가면 채워질 근무를 알려 준다. 이름을 하나씩 넣어 보며 누가 있는지 알아낼 수 없게 틀린 횟수를 센다 */
    fun findName(token: String, request: WardNameRequest, clientIp: String, now: LocalDateTime = LocalDateTime.now()): WardNameResponse {
        val wardId = findOpen(token, now).id!!
        val name = WardNames.tidy(request.name)
        if (wardRosterRepository.findMonths(wardId).isEmpty()) return WardNameResponse.NOT_FOUND
        val person = codeAttemptLimiter.attempt(securityUtil.getCurrentUserId(), clientIp) { wardPeople.find(wardId, name) }
            ?: return WardNameResponse.NOT_FOUND
        return WardNameResponse.from(person, wardRosterRowRepository.findAllByPerson(person.id!!))
    }

    private fun renew(myId: Long?, now: LocalDateTime, isNeeded: (WardInvite) -> Boolean): WardInviteResponse = wardTransaction.runMine(myId) { locked, _ ->
        val ward = locked.ward
        if (isNeeded(ward.invite)) ward.invite = wardRepository.newInvite(now)
        responseOf(ward)
    }

    private fun findOpen(token: String, now: LocalDateTime): Ward =
        wardRepository.findByInviteToken(token)?.takeIf { it.invite.isOpen(now) } ?: throw closedInvite()

    private fun previewOf(ward: Ward, viewerId: Long?): WardPreviewResponse {
        val memberCount = wardMemberRepository.countByWard(ward.id!!)
        if (memberCount == 0L) throw closedInvite()
        val joined = viewerId?.let(wardMemberRepository::findAllByUser).orEmpty().any { it.ward.id == ward.id }
        return WardPreviewResponse.from(ward, memberCount.toInt(), joined)
    }

    private fun responseOf(ward: Ward) = WardInviteResponse.from(ward, webLinks.ward(ward.invite.token))

    companion object {
        fun closedInvite() = EntityNotFoundException("닫혔거나 없는 초대입니다")
    }
}
