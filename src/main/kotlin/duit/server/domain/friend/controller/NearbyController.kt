package duit.server.domain.friend.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.friend.dto.FriendAcceptResponse
import duit.server.domain.friend.dto.NearbyRequest
import duit.server.domain.friend.dto.NearbyResponse
import duit.server.domain.friend.service.NearbyService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/nearby")
@Tag(name = "Nearby", description = "가까이 있는 사람과 친구 되기. 위치는 받지 않는다")
class NearbyController(
    private val nearbyService: NearbyService,
) {

    @PostMapping
    @Operation(
        summary = "근처 사람 보기",
        description = "친구 추가 화면이 켜져 있는 동안 3초마다 부른다. 폰은 받은 code 를 블루투스로 알리고, 다른 폰에서 받은 번호를 보낸다. " +
            "20초 동안 부르지 않으면 상대 화면에서 사라진다. 방을 연 사람은 방 화면에서도 계속 불러야 방이 근처에 떠오른다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun look(@Valid @RequestBody request: NearbyRequest): NearbyResponse = nearbyService.look(request)

    @DeleteMapping
    @Operation(summary = "근처에서 사라지기", description = "화면을 닫거나 ‘주변에 안 보이기’ 를 켤 때 부른다. 눌러 둔 것도 지워진다")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun leave() = nearbyService.leave()

    @PostMapping("/{code}/press")
    @Operation(
        summary = "근처 사람 누르기",
        description = "상대도 나를 눌렀으면 친구가 되어 친구 번호를 주고, 아니면 null 을 준다. 그 뒤에 상대가 누르면 근처 사람 보기의 friendId 로 알 수 있다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun press(@PathVariable code: String): FriendAcceptResponse = nearbyService.press(code)
}
