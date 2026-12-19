package duit.server.domain.host.repository

import duit.server.domain.host.entity.Host
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface HostRepository : JpaRepository<Host, Long> {
    fun findByName(name: String): Host?

    @Query(
        """
        SELECT h FROM Host h
        WHERE h.id IN :hostIds
        AND NOT EXISTS (SELECT eh.id FROM EventHost eh WHERE eh.host = h)
        AND NOT EXISTS (SELECT s.id FROM Subscription s WHERE s.host = h)
        """
    )
    fun findAllWithoutEventsAndSubscriptions(@Param("hostIds") hostIds: Collection<Long>): List<Host>
}
