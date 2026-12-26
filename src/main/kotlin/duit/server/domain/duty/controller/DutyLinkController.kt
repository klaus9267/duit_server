package duit.server.domain.duty.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.duty.dto.DutyLinkRequest
import duit.server.domain.duty.dto.DutyLinkResponse
import duit.server.domain.duty.dto.OpenDutyLinkResponse
import duit.server.domain.duty.service.DutyLinkService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/duty-link")
@Tag(name = "Duty Link", description = "앱 없이 내 근무를 보는 링크")
class DutyLinkController(
    private val dutyLinkService: DutyLinkService,
) {

    @GetMapping
    @Operation(summary = "내 근무 링크", description = "열어 두지 않았으면 url 이 null 이고, 보이는 것은 처음 값이다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getLink(): DutyLinkResponse = dutyLinkService.getLink()

    @PutMapping
    @Operation(
        summary = "링크 열기·보이는 것 바꾸기",
        description = "링크를 보낼 때 부른다. 이미 열려 있으면 주소는 그대로이고, 바꾼 것은 이미 보낸 링크에도 바로 적용된다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun openLink(@RequestBody request: DutyLinkRequest): DutyLinkResponse = dutyLinkService.open(request)

    @DeleteMapping
    @Operation(summary = "링크 닫기", description = "보낸 링크가 더 열리지 않는다. 다시 열면 새 주소가 된다. 이미 닫았어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun closeLink() = dutyLinkService.close()

    @GetMapping("/open/{token}")
    @Operation(
        summary = "받은 링크로 근무 보기",
        description = "로그인하지 않아도 된다. token 은 주소의 마지막 부분이다. 이번 달과 다음 달을 준다. 닫혔거나 없는 링크는 404",
    )
    @ResponseStatus(HttpStatus.OK)
    fun readLink(@PathVariable token: String): OpenDutyLinkResponse = dutyLinkService.read(token)
}
