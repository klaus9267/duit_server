package duit.server.domain.common.dto.pagination

import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort

abstract class PaginationParam(
    open val page: Int?,
    open val size: Int?,
    open val sortDirection: Sort.Direction?,
    open val field: PaginationField?
) {
    protected open val maxSize: Int
        get() = 100

    /** 이 목록이 정렬할 수 있는 기준. 엔티티에 없는 칸으로 정렬하면 조회하다 서버 오류가 난다 */
    protected open val sortableFields: Set<PaginationField>
        get() = setOf(PaginationField.ID, PaginationField.CREATED_AT)

    fun toPageable(): Pageable {
        val sortField = field ?: PaginationField.ID
        require(sortField in sortableFields) { "이 목록은 ${sortField.name} 기준으로 정렬할 수 없습니다" }
        return toPageableUnsorted().withSort(sortDirection ?: Sort.Direction.DESC, sortField.displayName)
    }

    fun toPageableUnsorted(): PageRequest =
        PageRequest.of((page ?: 0).coerceIn(0, MAX_PAGE), (size ?: 10).coerceIn(1, maxSize))

    companion object {
        /** 이보다 뒤는 비어 있다. 건너뛸 행의 수가 Int 를 넘으면 조회하다 서버 오류가 난다 */
        private const val MAX_PAGE = 1_000_000
    }
}
