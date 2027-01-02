package duit.server.domain.ward.repository

import duit.server.domain.ward.entity.WardOptOut
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface WardOptOutRepository : JpaRepository<WardOptOut, Long> {

    @Query("SELECT o.nameHash FROM WardOptOut o WHERE o.ward.id = :wardId")
    fun findNameHashes(@Param("wardId") wardId: Long): Set<String>

    @Modifying
    @Query("DELETE FROM WardOptOut o WHERE o.ward.id = :wardId AND o.nameHash = :nameHash")
    fun deleteByName(@Param("wardId") wardId: Long, @Param("nameHash") nameHash: String)
}
