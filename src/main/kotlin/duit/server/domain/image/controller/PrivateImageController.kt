package duit.server.domain.image.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.image.service.PrivateImageService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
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
@RequestMapping("api/v1/my-images")
@Tag(name = "My Image", description = "올린 사람만 볼 수 있는 그림 (디데이 사진, 내 소품)")
class PrivateImageController(
    private val privateImageService: PrivateImageService,
) {

    @PutMapping("/{imageHash}", consumes = [WEBP])
    @Operation(
        summary = "그림 올리기",
        description = "본문은 webp 그대로다 (200KB까지). imageHash 는 본문의 SHA-256 을 소문자 16진수로 적은 것이다. " +
            "그림을 쓰는 값보다 먼저 올린다. 이미 있는 그림을 다시 올려도 된다. 7일 동안 쓰지 않은 그림은 지운다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun saveImage(@PathVariable imageHash: String, body: InputStream) =
        // 한도를 넘는 본문은 끝까지 읽지 않는다
        privateImageService.save(imageHash, body.readNBytes(PrivateImageService.MAX_BYTES + 1))

    @GetMapping("/{imageHash}", produces = [WEBP])
    @Operation(summary = "그림 받기", description = "내용이 바뀌지 않으므로 한 번 받은 그림은 다시 받지 않아도 된다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getImage(@PathVariable imageHash: String): ResponseEntity<ByteArray> =
        ResponseEntity.ok()
            .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
            .body(privateImageService.getContent(imageHash))

    companion object {
        private const val WEBP = "image/webp"
    }
}
