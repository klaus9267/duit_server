package duit.server.domain.host.repository

import duit.server.domain.event.entity.EventStatus
import duit.server.domain.host.entity.Host
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface HostRepository : JpaRepository<Host, Long> {
    fun findByName(name: String): Host?

    /** 승인 대기 행사에만 걸린 주최는 뺀다. 행사 없이 관리자가 만든 주최는 나온다 */
    @Query(
        """
        SELECT h FROM Host h
        WHERE NOT EXISTS (SELECT eh.id FROM EventHost eh WHERE eh.host = h)
        OR EXISTS (SELECT eh.id FROM EventHost eh WHERE eh.host = h AND eh.event.status <> :pending)
        """
    )
    fun findAllApproved(@Param("pending") pending: EventStatus, pageable: Pageable): Page<Host>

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
