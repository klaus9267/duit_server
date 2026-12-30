package duit.server.domain.friend.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.friend.dto.DaysOffOpenRequest
import duit.server.domain.friend.dto.DaysOffResponse
import duit.server.domain.friend.dto.FriendAcceptResponse
import duit.server.domain.friend.dto.FriendLinkPreviewResponse
import duit.server.domain.friend.dto.FriendLinkRequest
import duit.server.domain.friend.dto.FriendLinkResponse
import duit.server.domain.friend.service.FriendLinkService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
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
@RequestMapping("api/v1/friend-links")
@Tag(name = "Friend Link", description = "누르면 친구가 되는 링크와 QR, 쉬는 날만 보이는 링크")
class FriendLinkController(
    private val friendLinkService: FriendLinkService,
) {

    @GetMapping
    @Operation(summary = "보내 놓은 링크", description = "아직 열려 있는 링크 (최근 것부터). QR 은 나오지 않는다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getLinks(): List<FriendLinkResponse> = friendLinkService.getLinks()

    @PostMapping
    @Operation(
        summary = "링크·QR 만들기",
        description = "QR 은 몇 분 안에 다시 부르면 같은 것을 준다. 보내는 링크는 열려 있는 것이 50개까지",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.CREATED)
    fun createLink(@Valid @RequestBody request: FriendLinkRequest): FriendLinkResponse = friendLinkService.create(request)

    @DeleteMapping("/{linkId}")
    @Operation(summary = "링크 닫기", description = "닫은 링크는 다시 열리지 않는다. 이미 닫았어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun closeLink(@PathVariable linkId: Long) = friendLinkService.close(linkId)

    @GetMapping("/open/{token}")
    @Operation(
        summary = "받은 링크 열어 보기",
        description = "로그인하지 않아도 된다. token 은 주소의 마지막 부분이다. 닫혔거나 지났거나 없는 링크는 모두 404. " +
            "누가 보냈는지만 주고 근무는 주지 않는다",
    )
    @ResponseStatus(HttpStatus.OK)
    fun previewLink(@PathVariable token: String): FriendLinkPreviewResponse = friendLinkService.preview(token)

    @PostMapping("/open/{token}/days-off")
    @Operation(
        summary = "쉬는 날 링크로 쉬는 날 보기",
        description = "로그인하지 않아도 된다. 한 사람에게 보낸 링크(DAYS_OFF_ONE)는 처음 연 브라우저에서만 다시 열리고, 다른 곳에서는 404. " +
            "링크를 미리 읽는 메신저가 먼저 열지 않게 사람이 연 화면에서만 부른다",
    )
    @ResponseStatus(HttpStatus.OK)
    fun openDaysOff(@PathVariable token: String, @Valid @RequestBody request: DaysOffOpenRequest): DaysOffResponse =
        friendLinkService.openDaysOff(token, request)

    @PostMapping("/open/{token}/accept")
    @Operation(
        summary = "친구 하기",
        description = "바로 친구가 되면 친구 번호를, 상대가 확인해야 하면 null 을 준다. 이미 친구면 그 친구 번호. " +
            "내가 만든 링크는 400, 내가 차단한 사람이면 409",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun acceptLink(@PathVariable token: String): FriendAcceptResponse = friendLinkService.accept(token)
}
