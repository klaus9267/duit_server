package duit.server.domain.diary.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.device.service.LoginDeviceService
import duit.server.domain.diary.dto.DiaryKeysRequest
import duit.server.domain.diary.dto.DiaryOpenRequest
import duit.server.domain.diary.dto.DiarySyncRequest
import duit.server.domain.diary.dto.DiarySyncResponse
import duit.server.domain.diary.dto.DiaryTurnOnRequest
import duit.server.domain.diary.dto.DiaryVaultResponse
import duit.server.domain.diary.service.DiarySyncService
import duit.server.domain.diary.service.DiaryVaultService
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
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/diary")
@Tag(name = "Diary", description = "잠근 일지. 폰이 잠가서 올리고 서버는 읽을 수 없다. 앱과의 약속은 저장소의 `rules/duty-space.md` 에 있다")
class DiaryController(
    private val diaryVaultService: DiaryVaultService,
    private val diarySyncService: DiarySyncService,
    private val loginDeviceService: LoginDeviceService,
) {

    @GetMapping("/vault")
    @Operation(
        summary = "켜 둔 일지",
        description = "비밀번호로 여는 데 쓰는 값과 저장된 장 수를 준다. 켜지 않았으면 404. " +
            "`/api/v1/diary` 는 모두 기기별 로그인(`POST /api/v2/auth/social`) 토큰만 쓸 수 있고, 아니면 409",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getVault(): DiaryVaultResponse = diaryVaultService.getVault()

    @PostMapping("/vault")
    @Operation(
        summary = "일지를 다른 기기에서도 보기 켜기",
        description = "이 기기에서는 바로 열린다. 응답을 받지 못했으면 같은 vaultId 로 다시 보낸다. 다른 기기가 먼저 켰으면 409 DIARY_ALREADY_ON",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.CREATED)
    fun turnOn(@Valid @RequestBody request: DiaryTurnOnRequest): DiaryVaultResponse = diaryVaultService.turnOn(request)

    @PutMapping("/vault/keys")
    @Operation(
        summary = "비밀번호 바꾸기, 복구 코드 새로 만들기",
        description = "새 비밀번호(복구 코드)로 감싼 열쇠를 보낸다. 장은 다시 올리지 않는다. 그사이 다른 기기가 바꿨으면 409 DIARY_KEYS_CHANGED",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun changeKeys(@Valid @RequestBody request: DiaryKeysRequest): DiaryVaultResponse = diaryVaultService.changeKeys(request)

    @DeleteMapping("/vault")
    @Operation(
        summary = "끄기, 새로 시작하기",
        description = "계정에 저장된 장, 사진, 열쇠를 모두 지운다. 되돌릴 수 없다. 잠긴 기기에서도 된다. 이미 꺼져 있으면 204, " +
            "다른 일지가 켜져 있으면 409 DIARY_VAULT_CHANGED",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun turnOff(@RequestParam vaultId: String) = diaryVaultService.turnOff(vaultId)

    @PostMapping("/vault/open")
    @Operation(summary = "이 기기에서 열기", description = "비밀번호나 복구 코드로 열쇠를 푼 뒤에 부른다")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun open(@RequestBody request: DiaryOpenRequest) = diaryVaultService.open(request.vaultId)

    @DeleteMapping("/vault/open/{deviceId}")
    @Operation(
        summary = "내 기기의 일지 잠그기",
        description = "그 기기는 비밀번호를 다시 넣어야 일지를 받을 수 있다. 켜져 있는 다른 기기에는 화면에 뜨지 않는 푸시(diary_locked)로 바로 알린다. " +
            "이미 잠겨 있어도 204",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun lock(@PathVariable deviceId: Long) = loginDeviceService.lockDiary(deviceId)

    @PostMapping("/sync")
    @Operation(
        summary = "쓴 장을 보내고 다른 기기에서 바뀐 장 받기",
        description = """`POST /api/v1/sync` 와 같은 방법으로 받는다. 다른 점은 겹쳤을 때 고르지 않는다는 것이다.

- 이 기기가 보지 못한 변경이 있으면 저장하지 않고 저장된 장을 conflicts 로 준다. 폰이 두 글을 합쳐 그 version 으로 다시 보낸다
- 응답을 받지 못했으면 같은 내용을 그대로 다시 보낸다
- 409 DIARY_LOCKED 면 열쇠를 지우고 비밀번호를 다시 묻는다. 409 DIARY_VAULT_CHANGED 면 다른 기기가 끄거나 새로 시작한 것이다""",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun sync(@RequestBody request: DiarySyncRequest): DiarySyncResponse = diarySyncService.sync(request)
}
