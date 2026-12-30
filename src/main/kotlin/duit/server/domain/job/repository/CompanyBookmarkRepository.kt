package duit.server.domain.job.repository

import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.CompanyBookmark
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface CompanyBookmarkRepository : JpaRepository<CompanyBookmark, Long> {

    fun findByCompanyIdAndUserId(companyId: Long, userId: Long): CompanyBookmark?

    fun existsByCompanyIdAndUserId(companyId: Long, userId: Long): Boolean

    fun countByCompanyId(companyId: Long): Long

    @Query(
        """
        SELECT cb.company
        FROM CompanyBookmark cb
        WHERE cb.user.id = :userId
        ORDER BY cb.id DESC
        """
    )
    fun findBookmarkedCompaniesByUserId(userId: Long): List<Company>

    @Query("SELECT cb.company.id FROM CompanyBookmark cb WHERE cb.user.id = :userId AND cb.company.id IN :companyIds")
    fun findBookmarkedCompanyIds(
        @Param("userId") userId: Long,
        @Param("companyIds") companyIds: Collection<Long>,
    ): List<Long>

    @Modifying
    @Query("DELETE FROM CompanyBookmark cb WHERE cb.user.id = :userId")
    fun deleteAllByUserId(@Param("userId") userId: Long): Int
}
