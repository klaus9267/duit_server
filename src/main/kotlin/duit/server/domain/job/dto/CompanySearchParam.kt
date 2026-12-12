package duit.server.domain.job.dto

import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable

@Schema(description = "회사 찾기 파라미터")
data class CompanySearchParam(
    @get:Parameter(description = "회사명 키워드 (띄어쓰기·대소문자 무시). 없으면 진행 중 공고가 많은 회사 순", example = "한빛")
    val keyword: String? = null,

    @get:Parameter(description = "페이지 번호 (0부터)", example = "0")
    val page: Int = 0,

    @get:Parameter(description = "페이지 크기 (1~50)", example = "20")
    @get:Schema(minimum = "1", maximum = "50", defaultValue = "20")
    val size: Int = 20,
) {
    init {
        require(page >= 0) { "page 는 0 이상이어야 합니다 (현재: $page)" }
        require(size in 1..MAX_SIZE) { "size 는 1 이상 $MAX_SIZE 이하여야 합니다 (현재: $size)" }
        require((keyword?.length ?: 0) <= MAX_KEYWORD_LENGTH) { "keyword 는 ${MAX_KEYWORD_LENGTH}자 이하여야 합니다" }
    }

    fun toPageable(): Pageable = PageRequest.of(page, size)

    companion object {
        const val MAX_SIZE = 50
        const val MAX_KEYWORD_LENGTH = 50
    }
}
