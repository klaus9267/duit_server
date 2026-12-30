package duit.server.domain.sync.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.dto.SyncResponse
import duit.server.domain.sync.service.SyncService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/sync")
@Tag(name = "Sync", description = "근무표와 설정을 기기끼리 맞추기")
class SyncController(
    private val syncService: SyncService,
) {

    @PostMapping
    @Operation(
        summary = "바뀐 것을 보내고 다른 기기에서 바뀐 것 받기",
        description = """폰에 먼저 저장하고, 바뀐 것만 보낸다. 응답에는 이 기기가 아직 받지 않은 것이 온다. 보낼 것이 없어도 같은 주소로 받는다.

- 다른 기기에서도 같은 것을 바꿨으면 나중에 바꾼 쪽을 남기고 conflicts 로 알린다
- 응답을 받지 못했으면 그대로 다시 보내면 된다. 두 번 보내도 한 번 보낸 것과 같다
- 기기별 로그인(`POST /api/v2/auth/social`)으로 받은 토큰만 쓸 수 있다. 아니면 409

종류마다 key 와 value 에 담는 것은 저장소의 `rules/duty-space.md` 에 있다""",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun sync(@RequestBody request: SyncRequest): SyncResponse = syncService.sync(request)
}
