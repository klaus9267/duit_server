package duit.server.domain.friend.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.friend.dto.FriendDutiesResponse
import duit.server.domain.friend.dto.FriendResponse
import duit.server.domain.friend.dto.FriendUpdateRequest
import duit.server.domain.friend.service.FriendService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

@RestController
@RequestMapping("api/v1/friends")
@Tag(name = "Friend", description = "친구와 서로 보여 주는 근무")
class FriendController(
    private val friendService: FriendService,
) {

    @GetMapping
    @Operation(summary = "친구 목록", description = "친구가 된 순서. 지금 상태는 부른 때를 기준으로 셈한다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getFriends(): List<FriendResponse> = friendService.getFriends()

    @PatchMapping
    @Operation(
        summary = "보여 주는 것·즐겨찾기 바꾸기",
        description = "고른 친구 모두에게 한 번에 적용한다. 보내지 않은 칸은 그대로 둔다. 상대에게 알리지 않는다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun updateFriends(@Valid @RequestBody request: FriendUpdateRequest) = friendService.update(request)

    @DeleteMapping("/{friendId}")
    @Operation(
        summary = "친구 끊기",
        description = "서로의 목록에서 사라지고 근무가 보이지 않는다. 상대에게 알리지 않는다. 다시 친구가 될 수 있다. 이미 끊었어도 204",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun disconnect(@PathVariable friendId: Long) = friendService.disconnect(friendId)

    @GetMapping("/duties")
    @Operation(
        summary = "친구들의 근무",
        description = "친구가 나에게 보여 주는 것만 준다. 같은 근무를 한 날끼리 묶여 있다. " +
            "한 번에 366일, 친구 수 × 날짜 수로 36,600까지 볼 수 있고 넘으면 친구를 나누어 부른다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getDuties(
        @Parameter(description = "첫날", example = "2026-12-01") @RequestParam from: LocalDate,
        @Parameter(description = "마지막 날", example = "2027-01-31") @RequestParam to: LocalDate,
        @Parameter(description = "볼 친구 번호. 보내지 않으면 모든 친구") @RequestParam(required = false) friendIds: Set<Long>?,
    ): List<FriendDutiesResponse> = friendService.getDuties(from, to, friendIds)
}
