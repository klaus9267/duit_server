package duit.server.domain.job.dto

import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.EducationLevel
import duit.server.domain.job.entity.EmploymentType
import duit.server.domain.job.entity.FacilityType
import duit.server.domain.job.entity.JobCareer
import duit.server.domain.job.entity.JobShiftTime
import duit.server.domain.job.entity.SalaryType
import duit.server.domain.job.entity.WorkRegion
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import kotlin.reflect.KClass
import kotlin.reflect.KParameter
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor

@DisplayName("채용공고 조회 조건")
class JobPostingFilterParamTest {

    private val values = mapOf<String, Any>(
        "workRegions" to listOf(WorkRegion.SEOUL),
        "employmentTypes" to listOf(EmploymentType.PART_TIME),
        "educationLevel" to EducationLevel.BACHELOR,
        "salaryType" to SalaryType.ANNUAL,
        "closeTypes" to listOf(CloseType.FIXED),
        "facilityTypes" to listOf(FacilityType.CARE_HOSPITAL),
        "careers" to listOf(JobCareer.ENTRY),
        "shifts" to listOf(JobShiftTime.DAY),
        "searchKeyword" to "병동",
        "companyId" to 7L,
        "bookmarked" to true,
        "latitude" to 37.5665,
        "longitude" to 126.9780,
        "radiusKm" to 3.0,
    )

    @Test
    @DisplayName("목록은 개수 API 의 조건을 빠짐없이 받아 그대로 넘긴다")
    fun listTakesEveryCondition() {
        val conditions = parametersOf(JobPostingFilterParam::class)
        val listOnly = parametersOf(JobPostingCursorPaginationParam::class).keys - conditions.keys

        assertThat(listOnly).containsExactlyInAnyOrder("cursor", "size", "field")
        // 조건을 더하면 여기에도 값을 더한다
        assertThat(conditions.keys).isEqualTo(values.keys)

        val constructor = JobPostingCursorPaginationParam::class.primaryConstructor!!
        val param = constructor.callBy(constructor.parameters.filter { it.name in values }.associateWith { values[it.name] })
        val read = JobPostingFilterParam::class.memberProperties.associate { it.name to it.get(param) }
        assertThat(read).isEqualTo(values)
    }

    private fun parametersOf(type: KClass<*>): Map<String, KParameter> =
        type.primaryConstructor!!.parameters.associateBy { it.name!! }
}
