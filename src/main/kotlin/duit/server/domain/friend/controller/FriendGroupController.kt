package duit.server.domain.friend.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.friend.dto.FriendGroupRequest
import duit.server.domain.friend.dto.FriendGroupResponse
import duit.server.domain.friend.dto.StartDateRequest
import duit.server.domain.friend.service.FriendGroupService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/friend-groups")
@Tag(name = "Friend Group", description = "친구 그룹. 이름과 넣은 친구는 만든 사람만 본다")
class FriendGroupController(
    private val friendGroupService: FriendGroupService,
) {

    @GetMapping
    @Operation(summary = "그룹 목록", description = "만든 순서")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getGroups(): List<FriendGroupResponse> = friendGroupService.getGroups()

    @PostMapping
    @Operation(summary = "그룹 만들기", description = "한 친구를 여러 그룹에 넣을 수 있다. 그룹은 100개까지")
    @RequireAuth
    @ResponseStatus(HttpStatus.CREATED)
    fun createGroup(@Valid @RequestBody request: FriendGroupRequest): FriendGroupResponse = friendGroupService.create(request)

    @PutMapping("/{groupId}")
    @Operation(summary = "그룹 고치기", description = "이름과 들어 있는 친구를 보낸 값으로 바꾼다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateGroup(@PathVariable groupId: Long, @Valid @RequestBody request: FriendGroupRequest): FriendGroupResponse =
        friendGroupService.update(groupId, request)

    @PutMapping("/{groupId}/start-date")
    @Operation(
        summary = "내 시작일 정하기",
        description = "방에서 함께 친구가 된 그룹에서만 정할 수 있다 (아니면 409). 그 모임에 있는 내 친구에게만 보인다. null 이면 아직 모른다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun updateStartDate(@PathVariable groupId: Long, @RequestBody request: StartDateRequest) =
        friendGroupService.updateStartDate(groupId, request)

    @DeleteMapping("/{groupId}")
    @Operation(summary = "그룹 지우기", description = "들어 있던 친구는 그대로 친구다. 이미 지웠어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteGroup(@PathVariable groupId: Long) = friendGroupService.delete(groupId)
}
