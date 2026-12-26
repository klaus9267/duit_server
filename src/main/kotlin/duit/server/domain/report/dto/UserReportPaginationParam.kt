package duit.server.domain.report.dto

import duit.server.domain.common.dto.pagination.PaginationField
import duit.server.domain.common.dto.pagination.PaginationParam
import duit.server.domain.report.entity.UserReportStatus
import io.swagger.v3.oas.annotations.media.Schema
import org.springframework.data.domain.Sort

data class UserReportPaginationParam(
    override val page: Int? = 0,
    override val size: Int? = 20,
    override val sortDirection: Sort.Direction? = Sort.Direction.DESC,
    override val field: PaginationField? = PaginationField.ID,

    @field:Schema(description = "이 상태의 신고만. 보내지 않으면 모두", nullable = true)
    val status: UserReportStatus? = null,
) : PaginationParam(page, size, sortDirection, field)
