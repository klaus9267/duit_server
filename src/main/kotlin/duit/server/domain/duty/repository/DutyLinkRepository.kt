package duit.server.domain.duty.repository

import duit.server.domain.duty.entity.DutyLink
import org.springframework.data.jpa.repository.JpaRepository

interface DutyLinkRepository : JpaRepository<DutyLink, Long> {

    fun findByToken(token: String): DutyLink?
}
