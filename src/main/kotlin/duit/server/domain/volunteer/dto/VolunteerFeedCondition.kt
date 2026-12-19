package duit.server.domain.volunteer.dto

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.entity.TimeSlot
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerEligibility
import java.time.DayOfWeek
import java.time.LocalDate

/** 피드 조회 조건 (요청 값을 검증하고 기본값을 채운 것) */
data class VolunteerFeedCondition(
    val categories: Set<VolunteerCategory> = VolunteerCategory.DEFAULT_FEED,
    val eligibility: VolunteerEligibility = VolunteerEligibility.ALL,
    val regions: Set<WorkRegion> = emptySet(),
    val sigungu: String? = null,
    val dates: List<LocalDate> = emptyList(),
    val weekdays: Set<DayOfWeek> = emptySet(),
    val timeSlots: Set<TimeSlot> = emptySet(),
    val online: Boolean? = null,
    val keyword: String? = null,
    val organizationId: Long? = null,
    val includeUpcoming: Boolean = true,
)

/** 거리순 조회의 기준점과 반경 */
data class VolunteerOrigin(val latitude: Double, val longitude: Double, val radiusKm: Double)
