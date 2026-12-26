package duit.server.domain.friend.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.link.RandomTokens
import duit.server.domain.common.link.WebLinks
import duit.server.domain.duty.dto.SharedDutyResponse
import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.duty.service.DutyAccess
import duit.server.domain.duty.service.SharedDuties
import duit.server.domain.duty.service.SharedDutyReader
import duit.server.domain.friend.dto.DaysOffOpenRequest
import duit.server.domain.friend.dto.DaysOffResponse
import duit.server.domain.friend.dto.FriendAcceptResponse
import duit.server.domain.friend.dto.FriendLinkPreviewResponse
import duit.server.domain.friend.dto.FriendLinkRequest
import duit.server.domain.friend.dto.FriendLinkResponse
import duit.server.domain.friend.entity.FriendLink
import duit.server.domain.friend.entity.FriendLinkKind
import duit.server.domain.friend.repository.FriendLinkRepository
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.friend.repository.UserBlockRepository
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.profile.service.PublicProfileService
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 누르면 친구가 되는 링크와 QR, 그리고 듀잇을 쓰지 않는 사람에게 보내는 쉬는 날 링크.
 *
 * 닫힌 링크, 지난 링크, 없는 링크, 나를 차단한 사람의 링크는 모두 같은 404 로 답한다. 차단됐다는 것을 알 수 없어야 한다
 */
@Service
@Transactional(readOnly = true)
class FriendLinkService(
    private val friendLinkRepository: FriendLinkRepository,
    private val friendshipRepository: FriendshipRepository,
    private val userBlockRepository: UserBlockRepository,
    private val userRepository: UserRepository,
    private val friendConnector: FriendConnector,
    private val friendNotices: FriendNotices,
    private val peopleTransaction: PeopleTransaction,
    private val publicProfileService: PublicProfileService,
    private val sharedDutyReader: SharedDutyReader,
    private val webLinks: WebLinks,
    private val securityUtil: SecurityUtil,
) {

    /** 보내 놓은 링크 가운데 아직 열려 있는 것 */
    fun getLinks(now: LocalDateTime = LocalDateTime.now()): List<FriendLinkResponse> =
        friendLinkRepository.findOpen(securityUtil.getCurrentUserId(), SENT_KINDS, now, Limit.unlimited()).map(::responseOf)

    @Transactional(propagation = Propagation.SUPPORTS)
    fun create(request: FriendLinkRequest, now: LocalDateTime = LocalDateTime.now()): FriendLinkResponse {
        val userId = securityUtil.getCurrentUserId()
        return peopleTransaction.run(listOf(userId)) {
            val link = when (request.kind) {
                FriendLinkKind.QR -> findRecentQr(userId, now)
                else -> null.also { requireFewLinks(userId, now) }
            }
            responseOf(link ?: friendLinkRepository.save(newLink(userId, request.kind, now)))
        }
    }

    /** 이미 닫았거나 없는 링크면 그대로 끝낸다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun close(linkId: Long, now: LocalDateTime = LocalDateTime.now()) {
        val userId = securityUtil.getCurrentUserId()
        peopleTransaction.run(listOf(userId)) { friendLinkRepository.findByOwner(userId, linkId)?.close(now) ?: Unit }
    }

    /** 링크를 열어 본다. 로그인하지 않아도 된다 */
    fun preview(token: String, now: LocalDateTime = LocalDateTime.now()): FriendLinkPreviewResponse {
        val link = friendLinkRepository.findByToken(token)?.takeIf { it.isOpen(now) } ?: throw closedLink()
        val ownerId = link.user.id!!
        val viewerId = securityUtil.getCurrentUserIdOrNull()
        if (viewerId != null && userBlockRepository.hasBlocked(ownerId, viewerId)) throw closedLink()

        return FriendLinkPreviewResponse(
            ownerName = publicProfileService.nameOf(ownerId),
            kind = link.kind,
            instant = link.isInstant(now),
            mine = viewerId == ownerId,
            duties = when (link.kind) {
                FriendLinkKind.ONE, FriendLinkKind.MANY -> comingDuties(ownerId, now.toLocalDate())
                else -> emptyList()
            },
        )
    }

    /** 쉬는 날 링크로 쉬는 날을 본다. 로그인하지 않아도 된다. 한 사람에게 보낸 링크는 처음 연 브라우저에서만 다시 열린다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun openDaysOff(token: String, request: DaysOffOpenRequest, now: LocalDateTime = LocalDateTime.now()): DaysOffResponse {
        val link = friendLinkRepository.findByToken(token)?.takeIf { it.kind.daysOffOnly && it.isOpen(now) } ?: throw closedLink()
        val ownerId = link.user.id!!
        if (link.kind == FriendLinkKind.DAYS_OFF_ONE && !openForOne(link, ownerId, request.viewer, now)) throw closedLink()

        val tomorrow = now.toLocalDate().plusDays(1)
        val daysOff = read(ownerId, DutySharing(duty = false), tomorrow, tomorrow.plusDays(DAYS_OFF_DAYS - 1))
        return DaysOffResponse.from(publicProfileService.nameOf(ownerId), daysOff)
    }

    /** 링크를 만든 사람과 친구가 되거나, 확인해 달라고 요청한다. 이미 친구면 그대로 친구 번호를 준다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun accept(token: String, now: LocalDateTime = LocalDateTime.now()): FriendAcceptResponse {
        val userId = securityUtil.getCurrentUserId()
        val ownerId = friendLinkRepository.findOwnerId(token) ?: throw closedLink()
        require(ownerId != userId) { "내가 만든 링크입니다" }
        return peopleTransaction.run(listOf(userId, ownerId)) { FriendAcceptResponse(accept(token, userId, ownerId, now)) }
    }

    private fun accept(token: String, userId: Long, ownerId: Long, now: LocalDateTime): Long? {
        // 응답을 받지 못해 다시 눌렀을 수 있다. 한 사람용 링크는 그때 이미 닫혀 있다
        friendshipRepository.findFriendId(userId, ownerId)?.let { return it }
        val link = friendLinkRepository.findByToken(token)?.takeIf { it.isOpen(now) && !it.kind.daysOffOnly } ?: throw closedLink()
        if (userBlockRepository.hasBlocked(ownerId, userId)) throw closedLink()
        check(!userBlockRepository.hasBlocked(userId, ownerId)) { "차단한 사람입니다. 먼저 차단을 풀어 주세요" }
        if (!link.isInstant(now)) return friendConnector.request(userId, ownerId, now)

        if (link.kind == FriendLinkKind.ONE) link.close(now)
        return friendConnector.connect(userId, ownerId, now).also { friendNotices.becameFriends(userId, ownerId) }
    }

    /** 여러 브라우저가 한꺼번에 열어도 하나만 받아 주게 주인을 잠그고 정한다 */
    private fun openForOne(link: FriendLink, ownerId: Long, viewer: String, now: LocalDateTime): Boolean {
        if (link.viewerKey != null) return link.openIn(viewer)
        return peopleTransaction.run(listOf(ownerId)) {
            friendLinkRepository.findByToken(link.token)?.takeIf { it.isOpen(now) }?.openIn(viewer) ?: false
        }
    }

    /** 보내기 전에 주인이 본 그대로: 오늘부터 7일의 근무와 쉬는 날 */
    private fun comingDuties(ownerId: Long, today: LocalDate): List<SharedDutyResponse> =
        SharedDutyResponse.listOf(read(ownerId, DutySharing(), today, today.plusDays(PREVIEW_DAYS - 1)))

    private fun read(ownerId: Long, shares: DutySharing, from: LocalDate, to: LocalDate): SharedDuties =
        sharedDutyReader.read(listOf(DutyAccess(ownerId, shares)), from, to).getValue(ownerId)

    /** 화면을 다시 열 때마다 새 QR 을 만들지 않는다. 바로 친구가 될 시간이 넉넉히 남은 것이 있으면 다시 쓴다 */
    private fun findRecentQr(userId: Long, now: LocalDateTime): FriendLink? =
        friendLinkRepository.findOpen(userId, listOf(FriendLinkKind.QR), now, Limit.of(1)).firstOrNull()
            ?.takeIf { it.isInstant(now + QR_MIN_REMAINING) }

    private fun requireFewLinks(userId: Long, now: LocalDateTime) =
        check(friendLinkRepository.findOpen(userId, SENT_KINDS, now, Limit.of(MAX_OPEN_LINKS)).size < MAX_OPEN_LINKS) {
            "열어 둔 링크가 너무 많습니다. 쓰지 않는 링크를 닫아 주세요"
        }

    private fun newLink(userId: Long, kind: FriendLinkKind, now: LocalDateTime) = FriendLink(
        user = userRepository.getReferenceById(userId),
        token = RandomTokens.next(),
        kind = kind,
        createdAt = now.truncatedTo(ChronoUnit.SECONDS),
    )

    private fun responseOf(link: FriendLink) =
        FriendLinkResponse.from(link, if (link.kind.daysOffOnly) webLinks.daysOff(link.token) else webLinks.friend(link.token))

    private fun closedLink() = EntityNotFoundException("닫혔거나 없는 링크입니다")

    companion object {
        const val MAX_OPEN_LINKS = 50
        const val PREVIEW_DAYS = 7L
        const val DAYS_OFF_DAYS = 14L

        /** 남에게 보내는 링크. QR 은 화면에만 뜨므로 목록에 넣지 않는다 */
        private val SENT_KINDS = FriendLinkKind.entries - FriendLinkKind.QR
        private val QR_MIN_REMAINING: Duration = Duration.ofMinutes(5)
    }
}
