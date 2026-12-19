package duit.server.domain.admin.repository

import duit.server.domain.admin.entity.AdminTrustedDevice
import org.springframework.data.jpa.repository.JpaRepository

interface AdminTrustedDeviceRepository : JpaRepository<AdminTrustedDevice, Long> {
    fun findByTokenHash(tokenHash: String): AdminTrustedDevice?
}
