package duit.server.domain.job.dto

import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.reading.SelectionScheduleReader
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "공고 글에서 읽은 전형 일정. 공고에 없거나 확실하지 않은 날짜는 null 이다")
data class SelectionScheduleResponse(
    @field:Schema(description = "서류 발표일", example = "2027-01-08", nullable = true)
    val documentResultOn: LocalDate?,

    @field:Schema(description = "면접일. 며칠에 걸치면 첫날", example = "2027-01-14", nullable = true)
    val interviewOn: LocalDate?,

    @field:Schema(description = "면접이 며칠에 걸치면 마지막 날. 하루면 null", example = "2027-01-15", nullable = true)
    val interviewUntil: LocalDate?,

    @field:Schema(description = "최종 발표일", example = "2027-01-22", nullable = true)
    val finalResultOn: LocalDate?,
) {
    companion object {
        /** @return 읽은 날짜가 하나도 없으면 null */
        fun of(jobPosting: JobPosting): SelectionScheduleResponse? = SelectionScheduleReader.read(jobPosting)?.let {
            SelectionScheduleResponse(it.documentResultOn, it.interviewOn, it.interviewUntil, it.finalResultOn)
        }
    }
}
