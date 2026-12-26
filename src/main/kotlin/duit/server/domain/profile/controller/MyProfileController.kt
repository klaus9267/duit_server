package duit.server.domain.profile.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.profile.dto.MyProfileRequest
import duit.server.domain.profile.dto.MyProfileResponse
import duit.server.domain.profile.service.PublicProfileService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/my-profile")
@Tag(name = "My Profile", description = "친구와 병동 사람에게 보이는 나")
class MyProfileController(
    private val publicProfileService: PublicProfileService,
) {

    @GetMapping
    @Operation(summary = "보이는 이름 조회", description = "아직 정하지 않았으면 닉네임을 준다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getMyProfile(): MyProfileResponse = publicProfileService.getMyProfile()

    @PutMapping
    @Operation(summary = "보이는 이름 정하기", description = "닉네임은 바뀌지 않는다. 다른 사람과 같은 이름이어도 된다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateMyProfile(@Valid @RequestBody request: MyProfileRequest): MyProfileResponse =
        publicProfileService.updateMyName(request)
}
