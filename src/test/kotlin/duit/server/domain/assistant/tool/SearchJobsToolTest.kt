package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.common.dto.pagination.CursorPageInfo
import duit.server.domain.common.dto.pagination.CursorPageResponse
import duit.server.domain.job.dto.JobPostingCursorPaginationParam
import duit.server.domain.job.entity.FacilityType
import duit.server.domain.job.entity.JobCareer
import duit.server.domain.job.entity.JobShiftTime
import duit.server.domain.job.service.JobPostingService
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("search_jobs 도구")
class SearchJobsToolTest {

    private val service = mockk<JobPostingService>()
    private val tool = SearchJobsTool(service)

    private fun search(args: String): JobPostingCursorPaginationParam {
        val param = slot<JobPostingCursorPaginationParam>()
        every { service.getJobPostings(capture(param)) } returns
            CursorPageResponse(emptyList(), CursorPageInfo(hasNext = false, nextCursor = null, pageSize = 8))
        tool.execute(
            ToolArgs(ObjectMapper().readTree(args) as ObjectNode),
            ToolContext(scope = mockk(), turnId = 1, now = LocalDateTime.of(2026, 12, 24, 9, 0)),
        )
        return param.captured
    }

    @Test
    fun `나이트 없는 신규 병원 공고처럼 기관 종류·경력·근무로 찾는다`() {
        val param = search("""{"facilityTypes":["HOSPITAL"],"careers":["GRADUATE","ENTRY"],"shifts":["DAY","EVENING"]}""")

        assertThat(param.facilityTypes).containsExactly(FacilityType.HOSPITAL)
        assertThat(param.careers).containsExactly(JobCareer.GRADUATE, JobCareer.ENTRY)
        assertThat(param.shifts).containsExactly(JobShiftTime.DAY, JobShiftTime.EVENING)
    }

    @Test
    fun `말하지 않은 조건은 걸지 않고, 모르는 값은 고쳐 부르게 한다`() {
        val param = search("""{"keyword":"병동"}""")
        assertThat(listOf(param.facilityTypes, param.careers, param.shifts)).containsOnlyNulls()

        assertThatThrownBy { search("""{"shifts":["MIDNIGHT"]}""") }.isInstanceOf(ToolFailure::class.java)
    }
}
