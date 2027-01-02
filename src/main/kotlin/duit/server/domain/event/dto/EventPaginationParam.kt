package duit.server.domain.event.dto

import duit.server.domain.common.dto.pagination.PaginationField
import duit.server.domain.common.dto.pagination.PaginationParam
import io.swagger.v3.oas.annotations.media.Schema
import org.springframework.data.domain.Sort

data class EventPaginationParam(
    @field:Schema(description = "페이지 번호", defaultValue = "0")
    override val page: Int = 0,

    @field:Schema(description = "페이지 크기 (1~100)", defaultValue = "10")
    override val size: Int = 10,

    @field:Schema(description = "정렬 순서", defaultValue = "DESC")
    override val sortDirection: Sort.Direction = Sort.Direction.DESC,

    @field:Schema(description = "정렬 필드", defaultValue = "ID")
    override val field: PaginationField = PaginationField.CREATED_AT,

    @field:Schema(description = "[Deprecated: typeCodes 사용] 옛 앱의 행사 유형 필터. 옛 앱에서 이 유형으로 보이는 행사도 함께 나온다. null 이면 전체", deprecated = true)
    val type: List<String>?,

    @field:Schema(description = "행사 유형 코드 필터 (GET /api/v1/event-types 의 code). 고른 유형만 나온다")
    val typeCodes: List<String>? = null,

    @field:Schema(description = "주최")
    val hostId: Long?,

    @field:Schema(description = "검색 키워드 (제목, 주최기관명 검색)")
    val searchKeyword: String?

) : PaginationParam(page, size, sortDirection, field) {
    /** [eventTypes]: [type]·[typeCodes] 를 EventTypeResolver.filter 로 바꾼 코드 (null 이면 전체) */
    fun toFilter(
        currentUserId: Long?,
        eventTypes: Collection<String>?,
        excludePending: Boolean = true,
        isBookmarked: Boolean = false,
        includeFinished: Boolean = false
    ): EventSearchFilter {
        return EventSearchFilter(
            eventTypes = eventTypes?.toList(),
            hostId = this.hostId,
            excludePending = excludePending,
            isBookmarked = isBookmarked,
            includeFinished = includeFinished,
            searchKeyword = this.searchKeyword,
            userId = currentUserId,
            sortField = this.field,
            sortDirection = this.sortDirection ?: Sort.Direction.ASC
        )
    }
}

