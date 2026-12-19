package duit.server.domain.common

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.common.quota.ExternalApi
import duit.server.domain.common.quota.ExternalApiDailyUsage
import duit.server.domain.event.entity.Event
import duit.server.domain.eventtype.entity.EventType
import duit.server.domain.job.entity.AddressLocation
import duit.server.domain.job.entity.AddressLocationStatus
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.SourceType
import duit.server.domain.location.entity.LocationUsageLog
import duit.server.domain.location.entity.LocationUsagePurpose
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerEligibility
import duit.server.domain.volunteer.entity.VolunteerLocationPrecision
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.entity.VolunteerSyncState
import duit.server.domain.volunteer.entity.VolunteerSyncTask
import jakarta.persistence.Column
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * `@Enumerated(STRING)` 컬럼의 선언 길이 ↔ enum 상수 이름 길이 정합성 검증.
 *
 * 테스트는 H2(create-drop)로 돌아 실제 MySQL 스키마를 타지 않기 때문에,
 * "enum 에 값을 추가했는데 DB 컬럼이 못 받는" 문제를 통합 테스트가 잡아주지 못한다.
 * (실제로 alarms.type 이 레거시 ENUM('EVENT_START','RECRUITMENT_START','RECRUITMENT_END') 인 채로
 *  구독 알람 값이 추가돼 프로덕션에서 MySQL 1265 Data truncated 가 발생했다 → V3 마이그레이션에서 VARCHAR 전환)
 *
 * VARCHAR 전환 이후 남는 위험은 "enum 이름이 컬럼 길이를 넘는 경우" 하나뿐이므로 그걸 여기서 막는다.
 */
@DisplayName("enum 컬럼 길이 정합성")
class EnumColumnLengthTest {

    @Test
    fun `AlarmType 이름이 모두 alarms_type 선언 길이 안에 들어간다`() =
        assertFitsInColumn(Alarm::class.java, "type", AlarmType.entries.map { it.name })

    @Test
    fun `SubscriptionType 이름이 모두 subscriptions_type 선언 길이 안에 들어간다`() =
        assertFitsInColumn(Subscription::class.java, "type", SubscriptionType.entries.map { it.name })

    @Test
    fun `행사 유형 코드 컬럼이 events·subscriptions 모두 유형 코드 최대 길이를 받는다`() {
        val longestCode = listOf("A".repeat(EventType.CODE_LENGTH))
        assertFitsInColumn(Event::class.java, "eventType", longestCode)
        assertFitsInColumn(Subscription::class.java, "eventType", longestCode)
    }

    @Test
    fun `SourceType 이름이 모두 job_postings_source_type 선언 길이 안에 들어간다`() =
        assertFitsInColumn(JobPosting::class.java, "sourceType", SourceType.entries.map { it.name })

    @Test
    fun `AddressLocationStatus 이름이 모두 address_locations_status 선언 길이 안에 들어간다`() =
        assertFitsInColumn(AddressLocation::class.java, "status", AddressLocationStatus.entries.map { it.name })

    @Test
    fun `LocationUsagePurpose 이름이 모두 location_usage_logs_purpose 선언 길이 안에 들어간다`() =
        assertFitsInColumn(LocationUsageLog::class.java, "purpose", LocationUsagePurpose.entries.map { it.name })

    @Test
    fun `봉사 enum 이름이 모두 각 컬럼 선언 길이 안에 들어간다`() {
        val category = VolunteerCategory.entries.map { it.name }
        val status = VolunteerStatus.entries.map { it.name }
        assertFitsInColumn(VolunteerProgram::class.java, "category", category)
        assertFitsInColumn(VolunteerProgram::class.java, "categoryOverride", category)
        assertFitsInColumn(VolunteerProgram::class.java, "status", status)
        assertFitsInColumn(VolunteerProgram::class.java, "locationPrecision", VolunteerLocationPrecision.entries.map { it.name })
        assertFitsInColumn(VolunteerPosting::class.java, "category", category)
        assertFitsInColumn(VolunteerPosting::class.java, "status", status)
        assertFitsInColumn(VolunteerPosting::class.java, "source", VolunteerSource.entries.map { it.name })
        assertFitsInColumn(VolunteerSyncState::class.java, "task", VolunteerSyncTask.entries.map { it.name })
        assertFitsInColumn(ExternalApiDailyUsage::class.java, "api", ExternalApi.entries.map { it.name })
        assertFitsInColumn(Subscription::class.java, "eligibility", VolunteerEligibility.entries.map { it.name })
    }

    private fun assertFitsInColumn(entity: Class<*>, fieldName: String, names: List<String>) {
        val declaredLength = entity.getDeclaredField(fieldName)
            .getAnnotation(Column::class.java)
            .length

        val tooLong = names.filter { it.length > declaredLength }

        assertTrue(tooLong.isEmpty()) {
            "${entity.simpleName}.$fieldName 선언 길이(${declaredLength})를 초과하는 값: " +
                tooLong.joinToString { "$it(${it.length}자)" } +
                ". 컬럼을 넓히는 Flyway 마이그레이션을 함께 추가하세요."
        }
    }
}
