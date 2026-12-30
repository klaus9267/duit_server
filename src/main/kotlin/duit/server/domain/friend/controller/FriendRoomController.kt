package duit.server.domain.friend.controller

import duit.server.application.common.RequireAuth
import duit.server.application.security.ClientIpResolver
import duit.server.domain.friend.dto.FriendRoomCodeRequest
import duit.server.domain.friend.dto.FriendRoomCompleteRequest
import duit.server.domain.friend.dto.FriendRoomPreviewResponse
import duit.server.domain.friend.dto.FriendRoomRequest
import duit.server.domain.friend.dto.FriendRoomResponse
import duit.server.domain.friend.service.FriendRoomService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/friend-rooms")
@Tag(name = "Friend Room", description = "번호 하나로 여럿이 한꺼번에 친구가 되는 방")
class FriendRoomController(
    private val friendRoomService: FriendRoomService,
    private val clientIpResolver: ClientIpResolver,
) {

    @PostMapping
    @Operation(summary = "방 열기", description = "10분 동안 열려 있다. 전에 열어 둔 방은 닫힌다")
    @RequireAuth
    @ResponseStatus(HttpStatus.CREATED)
    fun openRoom(@Valid @RequestBody request: FriendRoomRequest): FriendRoomResponse = friendRoomService.open(request)

    @GetMapping("/{roomId}")
    @Operation(
        summary = "방 보기",
        description = "방 화면이 켜져 있는 동안 2~3초마다 부른다. status 가 COMPLETED 면 모두 친구가 된 것이고, 내보내졌으면 404",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getRoom(@PathVariable roomId: Long): FriendRoomResponse = friendRoomService.get(roomId)

    @PostMapping("/find")
    @Operation(
        summary = "번호로 방 찾기",
        description = "들어가기 전에 방 이름과 연 사람을 보여 준다. 없는 번호면 404, 잇따라 틀리면 429 (Retry-After 뒤에 다시)",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun findRoom(@Valid @RequestBody request: FriendRoomCodeRequest, httpRequest: HttpServletRequest): FriendRoomPreviewResponse =
        friendRoomService.find(request, clientIpResolver.resolve(httpRequest))

    @GetMapping("/open/{token}")
    @Operation(summary = "QR 로 연 방 보기", description = "로그인하지 않아도 된다. 닫혔거나 없는 방은 404")
    @ResponseStatus(HttpStatus.OK)
    fun previewRoom(@PathVariable token: String): FriendRoomPreviewResponse = friendRoomService.preview(token)

    @PostMapping("/open/{token}/join")
    @Operation(summary = "방에 들어가기", description = "이미 들어가 있어도 200. 한 방에 50명까지")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun joinRoom(@PathVariable token: String): FriendRoomResponse = friendRoomService.join(token)

    @DeleteMapping("/{roomId}/members/{memberId}")
    @Operation(summary = "방에서 나가기·내보내기", description = "연 사람이 나가면 방이 닫힌다. 이미 나갔어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun removeMember(@PathVariable roomId: Long, @PathVariable memberId: Long) = friendRoomService.remove(roomId, memberId)

    @PostMapping("/{roomId}/complete")
    @Operation(
        summary = "모두 친구 되기",
        description = "연 사람만 누른다. 화면에 보인 사람을 모두 보낸다. 그사이 들어온 사람이 있으면 409 이고, 방을 다시 받아 보여 준 뒤 누르게 한다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun completeRoom(@PathVariable roomId: Long, @Valid @RequestBody request: FriendRoomCompleteRequest): FriendRoomResponse =
        friendRoomService.complete(roomId, request)
}
