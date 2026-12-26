package duit.server.domain.friend.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.friend.dto.PersonReference
import duit.server.domain.friend.dto.UserBlockResponse
import duit.server.domain.friend.service.UserBlockService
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
@RequestMapping("api/v1/user-blocks")
@Tag(name = "User Block", description = "차단한 사람")
class UserBlockController(
    private val userBlockService: UserBlockService,
) {

    @GetMapping
    @Operation(summary = "차단한 사람 목록", description = "최근에 차단한 사람부터")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getBlocks(): List<UserBlockResponse> = userBlockService.getBlocks()

    @PostMapping
    @Operation(
        summary = "차단하기",
        description = "친구가 끊기고, 그 사람은 친구 요청도 약속도 다시 보낼 수 없다. 상대에게 알리지 않는다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun block(@Valid @RequestBody person: PersonReference) = userBlockService.block(person)

    @DeleteMapping("/{blockId}")
    @Operation(summary = "차단 풀기", description = "친구로 돌아가지는 않는다. 이미 풀었어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun unblock(@PathVariable blockId: Long) = userBlockService.unblock(blockId)
}
