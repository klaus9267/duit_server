package duit.server.domain.volunteer.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "봉사 북마크 토글 결과")
data class VolunteerBookmarkToggleResponse(
    @field:Schema(description = "카드 ID", example = "1024")
    val programId: Long,

    @field:Schema(description = "토글 뒤 북마크 여부", example = "true")
    val isBookmarked: Boolean,
)
