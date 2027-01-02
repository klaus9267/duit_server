package duit.server.domain.ward.controller

import duit.server.application.common.RequireAuth
import duit.server.application.security.ClientIpResolver
import duit.server.domain.ward.dto.MyWardResponse
import duit.server.domain.ward.dto.MyWardsResponse
import duit.server.domain.ward.dto.WardCodeRequest
import duit.server.domain.ward.dto.WardCreateRequest
import duit.server.domain.ward.dto.WardJoinRequestBody
import duit.server.domain.ward.dto.WardLookupResponse
import duit.server.domain.ward.dto.WardNameRequest
import duit.server.domain.ward.dto.WardNameResponse
import duit.server.domain.ward.dto.WardPreviewResponse
import duit.server.domain.ward.service.WardEntryService
import duit.server.domain.ward.service.WardInviteService
import duit.server.domain.ward.service.WardService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/wards")
@Tag(name = "Ward", description = "병동 만들기, 초대로 들어가기. 한 사람은 병동 5곳까지 들어간다")
class WardController(
    private val wardService: WardService,
    private val wardEntryService: WardEntryService,
    private val wardInviteService: WardInviteService,
    private val clientIpResolver: ClientIpResolver,
) {

    @GetMapping("/mine")
    @Operation(
        summary = "내 병동 모두 보기",
        description = "들어가 있는 병동과, 들어가고 싶다고 해 둔 병동. 병동마다 `me.memberId` 를 `/api/v1/ward…` 의 `me` 로 보내 고른다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getMyWards(): MyWardsResponse = wardService.getAll()

    @PostMapping
    @Operation(
        summary = "병동 만들기",
        description = "만든 사람이 병동을 맡는다. 같은 이름의 병동이 있어도 따로 만들어진다. 5곳에 들어가 있거나 요청해 두었으면 409. " +
            "이미 만들어 들어가 있는 병동이면 그대로 답하므로, 응답을 받지 못했으면 다시 보내도 된다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.CREATED)
    fun createWard(@Valid @RequestBody request: WardCreateRequest): MyWardResponse = wardEntryService.create(request)

    @GetMapping("/lookup")
    @Operation(
        summary = "내가 들어가 있는 병동인지",
        description = "남의 병동은 있어도 없는 병동과 똑같이 답한다. 2027-01-02 전에 나간 앱만 부른다",
        deprecated = true,
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun lookUpWard(
        @Parameter(description = "병원 이름", example = "가나대학교병원")
        @RequestParam hospital: String,
        @Parameter(description = "병동 이름", example = "71병동")
        @RequestParam name: String,
    ): WardLookupResponse = wardEntryService.lookUp(hospital, name)

    @PostMapping("/find")
    @Operation(
        summary = "초대 코드로 병동 찾기",
        description = "로그인하지 않아도 된다. 닫혔거나 없는 코드면 404, 잇따라 틀리면 429 (Retry-After 뒤에 다시)",
    )
    @ResponseStatus(HttpStatus.OK)
    fun findWard(@Valid @RequestBody request: WardCodeRequest, httpRequest: HttpServletRequest): WardPreviewResponse =
        wardInviteService.find(request, clientIpResolver.resolve(httpRequest))

    @GetMapping("/open/{token}")
    @Operation(summary = "링크나 QR 로 받은 초대 보기", description = "로그인하지 않아도 된다. 닫혔거나 없는 초대면 404")
    @ResponseStatus(HttpStatus.OK)
    fun previewWard(@PathVariable token: String): WardPreviewResponse = wardInviteService.open(token)

    @PostMapping("/open/{token}/roster-name")
    @Operation(
        summary = "근무표에서 내 이름 찾기",
        description = "들어가기 전에, 들어가면 달력에 채워질 근무를 보여 준다. 근무표에 없는 이름이면 found 가 false 이고, 잇따라 틀리면 429",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun findMyName(
        @PathVariable token: String,
        @Valid @RequestBody request: WardNameRequest,
        httpRequest: HttpServletRequest,
    ): WardNameResponse = wardInviteService.findName(token, request, clientIpResolver.resolve(httpRequest))

    @PostMapping("/open/{token}/join")
    @Operation(
        summary = "초대로 들어가기",
        description = "ward 가 있으면 들어간 것이고, 근무표에 적힌 내 근무가 이미 달력에 채워져 있다 (`POST /api/v1/sync` 로 받는다). " +
            "ward 가 null 이고 request 가 있으면 병동을 맡은 사람의 확인을 기다린다. " +
            "근무표에 없는 이름으로 들어갔다 나오기를 되풀이하면 429",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun joinWard(@PathVariable token: String, @Valid @RequestBody request: WardJoinRequestBody): MyWardResponse =
        wardEntryService.join(token, request)
}
