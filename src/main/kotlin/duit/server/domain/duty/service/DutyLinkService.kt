package duit.server.domain.duty.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.link.RandomTokens
import duit.server.domain.common.link.WebLinks
import duit.server.domain.duty.dto.DutyLinkRequest
import duit.server.domain.duty.dto.DutyLinkResponse
import duit.server.domain.duty.dto.OpenDutyLinkResponse
import duit.server.domain.duty.entity.DutyLink
import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.duty.repository.DutyLinkRepository
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.profile.service.PublicProfileService
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.YearMonth

/** 앱 없이 내 근무를 보는 링크. 근무가 바뀌면 링크에서도 바뀌고, 개인 일정과 휴가 이름은 누구에게도 보이지 않는다 */
@Service
@Transactional(readOnly = true)
class DutyLinkService(
    private val dutyLinkRepository: DutyLinkRepository,
    private val userRepository: UserRepository,
    private val sharedDutyReader: SharedDutyReader,
    private val publicProfileService: PublicProfileService,
    private val peopleTransaction: PeopleTransaction,
    private val webLinks: WebLinks,
    private val securityUtil: SecurityUtil,
) {

    fun getLink(): DutyLinkResponse =
        dutyLinkRepository.findByIdOrNull(securityUtil.getCurrentUserId())?.let(::responseOf) ?: DutyLinkResponse.CLOSED

    /** 링크를 연다. 이미 열려 있으면 주소는 그대로 두고 보이는 것만 바꾼다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun open(request: DutyLinkRequest): DutyLinkResponse {
        val userId = securityUtil.getCurrentUserId()
        return peopleTransaction.run(listOf(userId)) {
            val link = dutyLinkRepository.findByIdOrNull(userId)
                ?.apply {
                    hidesPast = request.hidesPast
                    showsSleep = request.showsSleep
                }
                ?: dutyLinkRepository.save(
                    DutyLink(userRepository.getReferenceById(userId), RandomTokens.next(), request.hidesPast, request.showsSleep)
                )
            responseOf(link)
        }
    }

    /** 이미 닫았으면 그대로 끝낸다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun close() {
        val userId = securityUtil.getCurrentUserId()
        peopleTransaction.run(listOf(userId)) { dutyLinkRepository.deleteById(userId) }
    }

    /** 링크로 근무를 본다. 로그인하지 않아도 된다. 다음 달 근무표가 나오면 같은 링크에서 이어 보인다 */
    fun read(token: String, today: LocalDate = LocalDate.now()): OpenDutyLinkResponse {
        val link = dutyLinkRepository.findByToken(token) ?: throw EntityNotFoundException("닫혔거나 없는 링크입니다")
        val ownerId = link.userId!!
        val month = YearMonth.from(today)
        val from = if (link.hidesPast) today else month.atDay(1)
        val to = month.plusMonths(1).atEndOfMonth()

        val access = DutyAccess(ownerId, DutySharing(sleep = link.showsSleep))
        val duties = sharedDutyReader.read(listOf(access), from, to).getValue(ownerId)
        return OpenDutyLinkResponse.from(publicProfileService.nameOf(ownerId), from, to, duties)
    }

    private fun responseOf(link: DutyLink) = DutyLinkResponse.from(link, webLinks.duty(link.token))
}
