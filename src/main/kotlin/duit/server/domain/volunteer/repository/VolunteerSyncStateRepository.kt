package duit.server.domain.volunteer.repository

import duit.server.domain.volunteer.entity.VolunteerSyncState
import duit.server.domain.volunteer.entity.VolunteerSyncTask
import org.springframework.data.jpa.repository.JpaRepository

interface VolunteerSyncStateRepository : JpaRepository<VolunteerSyncState, VolunteerSyncTask>
