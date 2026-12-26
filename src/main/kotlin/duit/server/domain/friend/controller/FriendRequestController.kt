package duit.server.domain.friend.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.friend.dto.FriendAcceptResponse
import duit.server.domain.friend.dto.FriendRequestsResponse
import duit.server.domain.friend.service.FriendRequestService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/friend-requests")
@Tag(name = "Friend Request", description = "주고받은 친구 요청")
class FriendRequestController(
    private val friendRequestService: FriendRequestService,
) {

    @GetMapping
    @Operation(summary = "친구 요청 목록", description = "거절된 요청도 보낸 사람에게는 기다리는 중으로 보인다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getRequests(): FriendRequestsResponse = friendRequestService.getRequests()

    @PostMapping("/{requestId}/accept")
    @Operation(summary = "친구 요청 받기", description = "보낸 사람이 그사이 거뒀거나 이미 끝난 요청이면 404. 목록을 다시 받는다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun acceptRequest(@PathVariable requestId: Long): FriendAcceptResponse = friendRequestService.accept(requestId)

    @DeleteMapping("/{requestId}")
    @Operation(summary = "친구 요청 거절·거두기", description = "받은 요청이면 거절하고, 보낸 요청이면 거둔다. 상대에게 알리지 않는다. 이미 없어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun removeRequest(@PathVariable requestId: Long) = friendRequestService.remove(requestId)
}
