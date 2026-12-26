package duit.server.domain.job.repository

import duit.server.domain.job.entity.FacilityType
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.SourceType
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface JobPostingRepository : JpaRepository<JobPosting, Long>, JobPostingRepositoryCustom {

    /** 동기화 반영용. 첨부 목록을 함께 읽고, 키워드 목록은 [fetchKeywordLists] 로 이어서 채운다 */
    @EntityGraph(attributePaths = ["corpAttachList"])
    fun findAllByWantedAuthNoIn(wantedAuthNos: Collection<String>): List<JobPosting>

    fun findAllBySourceTypeAndWantedAuthNoIn(sourceType: SourceType, wantedAuthNos: Collection<String>): List<JobPosting>

    /** 이미 읽은 공고들의 키워드 목록을 한 번에 채운다. 첨부·키워드는 둘 다 bag 이라 한 쿼리로 같이 페치하지 못한다 */
    @Query("SELECT jobPosting FROM JobPosting jobPosting LEFT JOIN FETCH jobPosting.keywordList WHERE jobPosting.id IN :ids")
    fun fetchKeywordLists(@Param("ids") ids: Collection<Long>): List<JobPosting>

    /**
     * 채용 상세: 공고·회사·첨부 목록과 출처를 마지막으로 읽은 때를 SQL 1개로, 키워드 목록은 지연 로딩 1개로 (전에는 4개 — performance D-026).
     * 첨부·키워드는 둘 다 List(bag)라 한 번에 페치 조인하면 MultipleBagFetchException → 하나만 조인한다.
     * 첨부 수만큼 같은 공고가 되풀이되므로 첫 행만 쓴다.
     */
    @Query(
        """
        SELECT jobPosting AS jobPosting, syncState.lastFullSyncAt AS sourceCheckedAt
        FROM JobPosting jobPosting
        LEFT JOIN FETCH jobPosting.company
        LEFT JOIN FETCH jobPosting.corpAttachList
        LEFT JOIN JobSyncState syncState ON syncState.sourceType = jobPosting.sourceType
        WHERE jobPosting.id = :id
        """
    )
    fun findDetailById(@Param("id") id: Long): List<JobPostingDetailRow>

    @EntityGraph(attributePaths = ["company"])
    @Query("SELECT jobPosting FROM JobPosting jobPosting WHERE jobPosting.id IN :ids ORDER BY jobPosting.id")
    fun findAllWithCompanyByIdIn(@Param("ids") ids: Collection<Long>): List<JobPosting>

    /** 특징(기관 종류·경력·근무)을 다시 읽을 공고: 진행 중인 공고와 아직 읽지 않은 공고 */
    @Query(
        """
        SELECT jobPosting.id
        FROM JobPosting jobPosting
        WHERE jobPosting.isActive = true OR jobPosting.facilityType IS NULL
        ORDER BY jobPosting.id
        """
    )
    fun findIdsToReadTraits(): List<Long>

    fun countBySourceTypeAndIsActiveTrue(sourceType: SourceType): Long

    @Query(
        """
        SELECT COUNT(jobPosting)
        FROM JobPosting jobPosting
        WHERE jobPosting.isActive = true
          AND jobPosting.sourceType = :sourceType
          AND jobPosting.wantedAuthNo NOT IN :activeExternalIds
          AND jobPosting.updatedAt <= :snapshotStartedAt
        """
    )
    fun countMissingActivePostings(
        @Param("sourceType") sourceType: SourceType,
        @Param("activeExternalIds") activeExternalIds: Set<String>,
        @Param("snapshotStartedAt") snapshotStartedAt: LocalDateTime,
    ): Long

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        """
        UPDATE JobPosting jobPosting
        SET jobPosting.isActive = false, jobPosting.updatedAt = :snapshotStartedAt
        WHERE jobPosting.isActive = true
          AND jobPosting.sourceType = :sourceType
          AND jobPosting.wantedAuthNo NOT IN :activeExternalIds
          AND jobPosting.updatedAt <= :snapshotStartedAt
        """
    )
    fun deactivateMissingActivePostings(
        @Param("sourceType") sourceType: SourceType,
        @Param("activeExternalIds") activeExternalIds: Set<String>,
        @Param("snapshotStartedAt") snapshotStartedAt: LocalDateTime,
    ): Int

    /** 중복 표시는 공고 내용 변경이 아니므로 updatedAt 을 건드리지 않는다 (누락 공고 비활성화의 동시성 기준이 updatedAt) */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE JobPosting jobPosting SET jobPosting.duplicateOfId = :duplicateOfId WHERE jobPosting.id IN :ids")
    fun updateDuplicateOf(
        @Param("ids") ids: Collection<Long>,
        @Param("duplicateOfId") duplicateOfId: Long?,
    ): Int

    /** 특징을 다시 읽은 것은 공고 내용 변경이 아니므로 updatedAt 을 건드리지 않는다 ([updateDuplicateOf] 와 같은 이유) */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        """
        UPDATE JobPosting jobPosting
        SET jobPosting.facilityType = :facilityType,
            jobPosting.careerBits = :careerBits,
            jobPosting.shiftBits = :shiftBits
        WHERE jobPosting.id IN :ids
        """
    )
    fun updateTraits(
        @Param("ids") ids: Collection<Long>,
        @Param("facilityType") facilityType: FacilityType,
        @Param("careerBits") careerBits: Int,
        @Param("shiftBits") shiftBits: Int,
    ): Int
}

interface JobPostingDetailRow {
    val jobPosting: JobPosting

    /** 공고가 올라온 출처를 마지막으로 빠짐없이 읽은 때. 아직 없으면 null */
    val sourceCheckedAt: LocalDateTime?
}
