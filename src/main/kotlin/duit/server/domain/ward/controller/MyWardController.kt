package duit.server.domain.ward.controller

import duit.server.application.common.RequireAuth
import duit.server.application.security.ClientIpResolver
import duit.server.domain.friend.dto.FriendAcceptResponse
import duit.server.domain.ward.dto.MyWardResponse
import duit.server.domain.ward.dto.WardInviteResponse
import duit.server.domain.ward.dto.WardLeaveRequest
import duit.server.domain.ward.dto.WardMembershipRequest
import duit.server.domain.ward.dto.WardNameRequest
import duit.server.domain.ward.dto.WardOwnerRequest
import duit.server.domain.ward.dto.WardRulesRequest
import duit.server.domain.ward.dto.WardUploaderRequest
import duit.server.domain.ward.service.WardColleagueService
import duit.server.domain.ward.service.WardEntryService
import duit.server.domain.ward.service.WardInviteService
import duit.server.domain.ward.service.WardService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/ward")
@Tag(name = "My Ward", description = "내가 들어가 있는 병동. 여러 곳이면 `me` 로 고른다")
class MyWardController(
    private val wardService: WardService,
    private val wardEntryService: WardEntryService,
    private val wardInviteService: WardInviteService,
    private val wardColleagueService: WardColleagueService,
    private val clientIpResolver: ClientIpResolver,
) {

    @GetMapping
    @Operation(summary = "내 병동 하나 보기", description = "들어가 있지 않아도 200 이고 ward 가 null 이다. 모두 보려면 `GET /api/v1/wards/mine`")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getMyWard(@Parameter(description = MY_WARD) @RequestParam me: Long?): MyWardResponse = wardService.get(me)

    @PutMapping("/rules")
    @Operation(summary = "병동 규칙 바꾸기", description = "병동을 맡은 사람만 바꾼다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateRules(
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
        @Valid @RequestBody request: WardRulesRequest,
    ): MyWardResponse = wardService.updateRules(request, me)

    @PutMapping("/membership")
    @Operation(summary = "내 근무를 언제부터 보여 줄지와 새 근무표 알림 바꾸기")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateMembership(
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
        @Valid @RequestBody request: WardMembershipRequest,
    ): MyWardResponse = wardService.updateMembership(request, me)

    @PutMapping("/my-name")
    @Operation(
        summary = "근무표에서 나를 다시 찾기",
        description = "근무표에 없는 이름이면 404, 이미 다른 사람이 들어온 이름이면 409, 잇따라 틀리면 429. " +
            "`evenIfMissing` 이면 근무표에 없는 이름으로도 바꾼다. " +
            "찾으면 그 이름의 근무가 달력에 채워지고, 앞서 잘못 고른 이름으로 채운 근무는 빠진다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateMyName(
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
        @Valid @RequestBody request: WardNameRequest,
        httpRequest: HttpServletRequest,
    ): MyWardResponse = wardService.updateName(request, clientIpResolver.resolve(httpRequest), me)

    @PutMapping("/owner")
    @Operation(
        summary = "나가지 않고 병동 맡기기",
        description = "병동을 맡은 사람만 한다. 맡긴 사람은 병동에 남고, 맡은 사람에게 알림이 간다. 응답을 받지 못했으면 다시 보내도 된다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateOwner(
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
        @Valid @RequestBody request: WardOwnerRequest,
    ): MyWardResponse = wardService.updateOwner(request, me)

    @PostMapping("/leave")
    @Operation(
        summary = "병동에서 나가기",
        description = "병동을 맡고 있고 다른 사람이 있으면 successorId 가 있어야 한다. 마지막 사람이 나가면 병동이 없어진다. 내 달력은 그대로다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun leaveWard(
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
        @Valid @RequestBody request: WardLeaveRequest,
    ) = wardService.leave(request, me)

    @PutMapping("/members/{memberId}")
    @Operation(summary = "근무표 올리는 일 맡기기", description = "병동을 맡은 사람만 한다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateMember(
        @PathVariable memberId: Long,
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
        @Valid @RequestBody request: WardUploaderRequest,
    ): MyWardResponse = wardService.updateUploader(memberId, request, me)

    @DeleteMapping("/members/{memberId}")
    @Operation(summary = "내보내기", description = "병동을 맡은 사람만 한다. 되돌리기를 보여 준다면 그 시간이 지난 뒤에 부른다. 이미 없는 사람이어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun expelMember(
        @PathVariable memberId: Long,
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
    ) = wardService.expel(memberId, me)

    @PostMapping("/members/{memberId}/friend-request")
    @Operation(
        summary = "병동 사람에게 친구 요청 보내기",
        description = "거둘 때는 `GET /api/v1/ward` 의 friendRequestId 로 `DELETE /api/v1/friend-requests/{requestId}` 를 부른다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun requestFriend(@PathVariable memberId: Long): FriendAcceptResponse = wardColleagueService.befriend(memberId)

    @GetMapping("/invite")
    @Operation(summary = "초대 코드와 링크 보기", description = "들어와 있는 사람은 누구나 초대할 수 있다. 7일이 지났으면 새로 만들어 준다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getInvite(@Parameter(description = MY_WARD) @RequestParam me: Long?): WardInviteResponse = wardInviteService.get(me)

    @PostMapping("/invite/renew")
    @Operation(summary = "새 코드로 바꾸기", description = "전에 보낸 코드와 링크는 이제 열리지 않는다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun renewInvite(@Parameter(description = MY_WARD) @RequestParam me: Long?): WardInviteResponse = wardInviteService.renew(me)

    @PostMapping("/requests/{requestId}/accept")
    @Operation(summary = "들어오고 싶다는 사람 받기", description = "병동을 맡은 사람만 한다. 그 사람에게 알림이 가고, 근무표에 적힌 근무가 달력에 채워진다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun acceptRequest(
        @PathVariable requestId: Long,
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
    ): MyWardResponse = wardEntryService.accept(requestId, me)

    @DeleteMapping("/requests/{requestId}")
    @Operation(summary = "들어오고 싶다는 사람 받지 않기", description = "병동을 맡은 사람만 한다. 이미 끝난 요청이어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun declineRequest(
        @PathVariable requestId: Long,
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
    ) = wardEntryService.decline(requestId, me)

    @DeleteMapping("/request")
    @Operation(summary = "내가 들어가고 싶다고 한 것 거두기", description = "해 둔 요청이 없어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun cancelMyRequest(
        @Parameter(description = "`GET /api/v1/wards/mine` 의 `requests` 에 있는 번호. 없으면 해 둔 요청을 모두 거둔다") @RequestParam id: Long?,
    ) = wardEntryService.cancelRequest(id)
}

/** 병동이 여럿일 때 고르는 값의 설명 */
const val MY_WARD = "그 병동에서의 내 번호 (`me.memberId`). 없으면 가장 먼저 들어간 병동"
