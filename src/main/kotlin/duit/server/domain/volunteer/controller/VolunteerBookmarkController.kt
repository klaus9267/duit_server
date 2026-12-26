package duit.server.domain.volunteer.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.common.dto.pagination.CursorPageResponse
import duit.server.domain.volunteer.dto.VolunteerBookmarkToggleResponse
import duit.server.domain.volunteer.dto.VolunteerSummaryResponse
import duit.server.domain.volunteer.service.VolunteerBookmarkService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/volunteer-bookmarks")
@Tag(name = "Volunteer Bookmark", description = "봉사 카드 북마크")
class VolunteerBookmarkController(
    private val bookmarkService: VolunteerBookmarkService,
) {
    @PostMapping("{programId}")
    @RequireAuth
    @Operation(
        summary = "봉사 북마크 토글",
        description = "봉사 카드를 북마크하거나 해제한다. 북마크한 카드는 모집을 시작하는 날과 마감 며칠 전(마감 알림 설정), 마감했다 다시 열릴 때 알린다 (푸시·북마크 알림을 켠 경우).",
    )
    @ResponseStatus(HttpStatus.OK)
    fun toggle(@PathVariable programId: Long): VolunteerBookmarkToggleResponse = bookmarkService.toggle(programId)

    @GetMapping
    @RequireAuth
    @Operation(summary = "북마크한 봉사", description = "최근에 북마크한 순. 마감한 카드도 나온다.")
    @ResponseStatus(HttpStatus.OK)
    fun getBookmarks(
        @Parameter(description = "다음 페이지 커서 (응답의 pageInfo.nextCursor)")
        @RequestParam(required = false) cursor: String?,
        @Parameter(description = "페이지 크기 (1~50)", example = "20")
        @RequestParam(defaultValue = "20") size: Int,
    ): CursorPageResponse<VolunteerSummaryResponse> = bookmarkService.getBookmarks(cursor, size)
}
