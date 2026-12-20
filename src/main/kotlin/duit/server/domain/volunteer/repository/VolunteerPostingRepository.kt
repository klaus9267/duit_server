package duit.server.domain.volunteer.repository

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate
import java.time.LocalDateTime

interface VolunteerPostingRepository : JpaRepository<VolunteerPosting, Long> {

    fun findAllBySourceAndSourceIdIn(source: VolunteerSource, sourceIds: Collection<String>): List<VolunteerPosting>

    fun findBySourceAndSourceId(source: VolunteerSource, sourceId: String): VolunteerPosting?

    /** 아직 마감하지 않은 공고의 출처 ID (목록에서 사라진 공고를 찾는다) */
    @Query("SELECT p.sourceId FROM VolunteerPosting p WHERE p.source = :source AND p.status <> :closed")
    fun findActiveSourceIds(
        @Param("source") source: VolunteerSource,
        @Param("closed") closed: VolunteerStatus = VolunteerStatus.CLOSED,
    ): List<String>

    fun findAllByProgramIdIn(programIds: Collection<Long>): List<VolunteerPosting>

    fun findAllByProgramIdOrderByRecruitEndDateAscIdAsc(programId: Long): List<VolunteerPosting>

    /** 회차 키마다 가장 최근 카드 */
    @Query(
        "SELECT p.seriesKey AS seriesKey, MAX(p.program.id) AS programId FROM VolunteerPosting p " +
            "WHERE p.seriesKey IN :seriesKeys GROUP BY p.seriesKey"
    )
    fun findLatestProgramIdsBySeriesKeys(@Param("seriesKeys") seriesKeys: Collection<String>): List<SeriesProgramId>

    /** 다른 출처에 같은 제목 키로 올라온 공고 (출처 간 중복 후보) */
    @EntityGraph(attributePaths = ["program"])
    fun findAllByTitleKeyInAndSourceNot(titleKeys: Collection<String>, source: VolunteerSource): List<VolunteerPosting>

    @EntityGraph(attributePaths = ["program"])
    fun findAllByTitleKeyIn(titleKeys: Collection<String>): List<VolunteerPosting>

    /** 상세를 읽을 때가 된 공고 (분류 우선순위는 호출한 쪽이 정한다) */
    @Query(
        "SELECT p.id AS id, p.sourceId AS sourceId, p.category AS category, p.detailDueAt AS dueAt, " +
            "p.recruitEndDate AS recruitEndDate, p.detailFetchedAt AS fetchedAt FROM VolunteerPosting p " +
            "WHERE p.source = :source AND p.detailDueAt <= :now"
    )
    fun findDueDetails(@Param("source") source: VolunteerSource, @Param("now") now: LocalDateTime): List<DueDetail>

    /** 날짜가 지나 상태가 바뀔 수 있는 공고: 마감일이 지났거나, 모집 시작일이 됐거나, 마감일 없이 오래됐다 */
    @Query(
        "SELECT p FROM VolunteerPosting p WHERE p.status <> :closed AND (" +
            "p.recruitEndDate < :today " +
            "OR (p.status = :upcoming AND p.recruitStartDate <= :today) " +
            "OR (p.recruitEndDate IS NULL AND p.recruitStartDate < :staleBefore))"
    )
    fun findStatusChangeCandidates(
        @Param("today") today: LocalDate,
        @Param("staleBefore") staleBefore: LocalDate,
        @Param("closed") closed: VolunteerStatus = VolunteerStatus.CLOSED,
        @Param("upcoming") upcoming: VolunteerStatus = VolunteerStatus.UPCOMING,
    ): List<VolunteerPosting>

    @Query(
        "SELECT p.region AS region, p.sigungu AS sigungu, AVG(p.latitude) AS latitude, AVG(p.longitude) AS longitude " +
            "FROM VolunteerPosting p WHERE p.latitude IS NOT NULL AND p.longitude IS NOT NULL " +
            "AND p.region IS NOT NULL AND p.sigungu IS NOT NULL GROUP BY p.region, p.sigungu"
    )
    fun findDistrictCentroids(): List<DistrictCentroid>

    @Query(
        "SELECT DISTINCT p.districtCode AS districtCode, p.sigungu AS sigungu FROM VolunteerPosting p " +
            "WHERE p.districtCode IS NOT NULL AND p.sigungu IS NOT NULL"
    )
    fun findDistrictNames(): List<DistrictName>

    /**
     * AI 요약이 없는(또는 다른 프롬프트 버전으로 만든) 본문. 같은 본문의 공고 여러 건 중 하나씩만 쓴다.
     * 마감 전 공고만, 최근 공고부터.
     */
    @Query(
        "SELECT p FROM VolunteerPosting p WHERE p.contentKey IS NOT NULL AND p.status <> :closed " +
            "AND p.category IN :categories AND NOT EXISTS (" +
            "SELECT 1 FROM VolunteerEnrichment e WHERE e.contentKey = p.contentKey AND e.promptVersion = :promptVersion) " +
            "ORDER BY p.id DESC"
    )
    fun findAwaitingEnrichment(
        @Param("promptVersion") promptVersion: String,
        @Param("categories") categories: Collection<VolunteerCategory>,
        pageable: Pageable,
        @Param("closed") closed: VolunteerStatus = VolunteerStatus.CLOSED,
    ): List<VolunteerPosting>

    @Query("SELECT DISTINCT p.program.id FROM VolunteerPosting p WHERE p.contentKey IN :contentKeys")
    fun findProgramIdsByContentKeys(@Param("contentKeys") contentKeys: Collection<String>): List<Long>

    @Query("SELECT DISTINCT p.contentKey FROM VolunteerPosting p WHERE p.contentKey IN :contentKeys")
    fun findContentKeysIn(@Param("contentKeys") contentKeys: Collection<String>): List<String>

    /** 상세가 아직 없는데 읽을 예정인 공고가 있는 카드 (분류가 정해지지 않아 알림을 미룬다) */
    @Query(
        "SELECT DISTINCT p.program.id FROM VolunteerPosting p WHERE p.program.id IN :programIds " +
            "AND p.detailFetchedAt IS NULL AND p.detailDueAt IS NOT NULL"
    )
    fun findProgramIdsAwaitingDetail(@Param("programIds") programIds: Collection<Long>): List<Long>

    fun countBySourceAndStatusNot(source: VolunteerSource, status: VolunteerStatus): Long

    /** 분류 규칙이 바뀐 뒤 다시 분류할 공고. 피드에 보이는 마감 전 공고부터 */
    @Query(
        "SELECT p FROM VolunteerPosting p WHERE p.classifierVersion < :version " +
            "ORDER BY CASE WHEN p.status = :closed THEN 1 ELSE 0 END, p.id"
    )
    fun findOutdatedClassifications(
        @Param("version") version: Int,
        @Param("closed") closed: VolunteerStatus,
        pageable: Pageable,
    ): List<VolunteerPosting>
}

interface SeriesProgramId {
    val seriesKey: String
    val programId: Long
}

interface DueDetail {
    val id: Long
    val sourceId: String
    val category: VolunteerCategory
    val dueAt: LocalDateTime
    val recruitEndDate: LocalDate?
    val fetchedAt: LocalDateTime?
}

interface DistrictCentroid {
    val region: WorkRegion
    val sigungu: String
    val latitude: Double
    val longitude: Double
}

interface DistrictName {
    val districtCode: String
    val sigungu: String
}
