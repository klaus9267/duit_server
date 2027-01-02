package duit.server.domain.subscription.repository

import duit.server.domain.eventtype.repository.EventTypeUsage
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface SubscriptionRepository : JpaRepository<Subscription, Long> {

    // 사용자 본인 구독 목록
    fun findAllByUserIdOrderByIdDesc(userId: Long): List<Subscription>
    fun countByUserId(userId: Long): Long
    fun findAllByUserIdAndTypeOrderByIdDesc(userId: Long, type: SubscriptionType): List<Subscription>

    // 본인 소유 구독인지 확인 (DELETE 권한 체크용)
    fun findByIdAndUserId(id: Long, userId: Long): Subscription?

    @Modifying
    @Query("DELETE FROM Subscription s WHERE s.user.id = :userId")
    fun deleteAllByUserId(@Param("userId") userId: Long): Int

    // 회사 상세의 "새 공고 알림" 상태
    fun findFirstByUserIdAndTypeAndCompanyId(userId: Long, type: SubscriptionType, companyId: Long): Subscription?

    // 봉사 기관 상세의 "모집 알림" 상태
    fun findFirstByUserIdAndTypeAndVolunteerOrganizationId(userId: Long, type: SubscriptionType, volunteerOrganizationId: Long): Subscription?

    // 중복 구독 방지 (SubscriptionService.create 시 사용). 키워드는 KeywordSubscriptionRules 가 단어 묶음으로 비교한다
    fun existsByUserIdAndTypeAndHostId(userId: Long, type: SubscriptionType, hostId: Long): Boolean
    fun existsByUserIdAndTypeAndEventType(userId: Long, type: SubscriptionType, eventType: String): Boolean
    fun existsByUserIdAndTypeAndCompanyId(userId: Long, type: SubscriptionType, companyId: Long): Boolean
    fun existsByUserIdAndTypeAndVolunteerOrganizationId(userId: Long, type: SubscriptionType, volunteerOrganizationId: Long): Boolean

    // ─────────────────────────────────────────────────────────────────────
    // 매칭 (행사 승인·채용공고 수집 시 구독자 찾기).
    // 알림을 만들며 구독자의 푸시 설정과 구독 대상 이름을 읽으므로 함께 가져온다 (구독자 수만큼 추가 조회 방지).
    // user.admin: User 쪽에서 본 1:1 이라 지연 로딩이 되지 않아, 빼면 사용자마다 admins 를 따로 조회한다
    // ─────────────────────────────────────────────────────────────────────
    @EntityGraph(attributePaths = ["user", "user.admin"])
    fun findAllByType(type: SubscriptionType): List<Subscription>  // KEYWORD 매칭용 (KeywordMatcher 로 거른다)

    @EntityGraph(attributePaths = ["user", "user.admin", "host"])
    fun findAllByTypeAndHostIdIn(type: SubscriptionType, hostIds: Collection<Long>): List<Subscription>

    @EntityGraph(attributePaths = ["user", "user.admin"])
    fun findAllByTypeAndEventType(type: SubscriptionType, eventType: String): List<Subscription>

    // 옛 앱 방식의 유형 구독 (대체 유형이 이 유형인 새 유형의 행사에도 울린다, Subscription.legacyMatch)
    @EntityGraph(attributePaths = ["user", "user.admin"])
    fun findAllByTypeAndEventTypeAndLegacyMatchTrue(type: SubscriptionType, eventType: String): List<Subscription>

    @EntityGraph(attributePaths = ["user", "user.admin", "company"])
    fun findAllByTypeAndCompanyIdIn(type: SubscriptionType, companyIds: Collection<Long>): List<Subscription>

    /** 봉사 구독 전체 (새 봉사 카드를 메모리에서 맞춘다. 구독 수가 카드 수보다 훨씬 적다) */
    @EntityGraph(attributePaths = ["user", "user.admin", "volunteerOrganization"])
    fun findAllByTypeIn(types: Collection<SubscriptionType>): List<Subscription>

    // ─────────────────────────────────────────────────────────────────────
    // 행사 유형 관리 (EventTypeService)
    // ─────────────────────────────────────────────────────────────────────
    @Query("SELECT s.eventType AS code, COUNT(s) AS count FROM Subscription s WHERE s.type = :type AND s.eventType IS NOT NULL GROUP BY s.eventType")
    fun countGroupByEventType(@Param("type") type: SubscriptionType): List<EventTypeUsage>

    fun countByTypeAndEventType(type: SubscriptionType, eventType: String): Long

    /** 지우는 유형의 구독. 영속성 컨텍스트에 구독을 올리지 않은 채 부르므로 비우지 않는다 (잠근 유형 엔티티를 지키려고) */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Subscription s WHERE s.type = :type AND s.eventType = :eventType")
    fun deleteAllByTypeAndEventType(@Param("type") type: SubscriptionType, @Param("eventType") eventType: String): Int
}
