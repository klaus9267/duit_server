package duit.server.domain.diary.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.diary.service.DiaryPhotoService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.io.InputStream
import java.time.Duration

@RestController
@RequestMapping("api/v1/diary/photos")
@Tag(name = "Diary")
class DiaryPhotoController(
    private val diaryPhotoService: DiaryPhotoService,
) {

    @PutMapping("/{photoHash}", consumes = [MediaType.APPLICATION_OCTET_STREAM_VALUE])
    @Operation(
        summary = "잠근 사진 올리기",
        description = "본문은 폰이 잠근 webp 그대로다 (잠그기 전 200KB까지). photoHash 는 본문의 SHA-256 을 소문자 16진수로 적은 것이다. " +
            "사진을 붙인 장보다 먼저 올린다. 이미 있는 사진을 다시 올려도 된다. 7일 넘게 쓰지 않는 사진은 지운다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun savePhoto(@PathVariable photoHash: String, body: InputStream) =
        // 한도를 넘는 본문은 끝까지 읽지 않는다
        diaryPhotoService.save(photoHash, body.readNBytes(DiaryPhotoService.MAX_BYTES + 1))

    @GetMapping("/{photoHash}", produces = [MediaType.APPLICATION_OCTET_STREAM_VALUE])
    @Operation(summary = "잠근 사진 받기", description = "내용이 바뀌지 않으므로 한 번 받은 사진은 다시 받지 않아도 된다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getPhoto(@PathVariable photoHash: String): ResponseEntity<ByteArray> =
        ResponseEntity.ok()
            .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
            .body(diaryPhotoService.getContent(photoHash))
}
