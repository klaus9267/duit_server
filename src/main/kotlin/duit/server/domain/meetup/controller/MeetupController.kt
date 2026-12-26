package duit.server.domain.meetup.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.meetup.dto.MeetupAnswerRequest
import duit.server.domain.meetup.dto.MeetupRequest
import duit.server.domain.meetup.dto.MeetupResponse
import duit.server.domain.meetup.dto.MeetupsResponse
import duit.server.domain.meetup.service.MeetupService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

@RestController
@RequestMapping("api/v1/meetups")
@Tag(name = "Meetup", description = "친구에게 그날 볼지 물어보고 약속 잡기")
class MeetupController(
    private val meetupService: MeetupService,
) {

    @GetMapping
    @Operation(summary = "약속 목록", description = "오늘부터의 약속. 날짜가 지난 것은 나오지 않는다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getMeetups(): MeetupsResponse = meetupService.getMeetups()

    @PutMapping("/{date}")
    @Operation(
        summary = "그날 볼지 물어보기·약속 잡기",
        description = "하루에 하나이고, 다시 부르면 보낸 대로 고친다. 새로 부른 친구와 뺀 친구에게만 알리므로 같은 요청을 되풀이해도 된다. " +
            "이미 부른 친구의 답은 그대로 남는다. 고른 사람이 모두 친구가 아니게 됐으면 409",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateMeetup(@PathVariable date: LocalDate, @Valid @RequestBody request: MeetupRequest): MeetupResponse =
        meetupService.update(date, request)

    @DeleteMapping("/{date}")
    @Operation(
        summary = "물어본 것·약속 취소",
        description = "좋다고 답한 친구와, 적어 둔 약속이면 어렵다고 답하지 않은 친구에게 알린다. 이미 취소했어도 204",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun cancelMeetup(@PathVariable date: LocalDate) = meetupService.cancel(date)

    @PutMapping("/invitations/{invitationId}/answer")
    @Operation(
        summary = "친구가 물어본 약속에 답하기",
        description = "그날이 지날 때까지 바꿀 수 있고, 답이 바뀔 때만 친구에게 알린다. 취소됐거나 지난 약속은 404",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun answer(@PathVariable invitationId: Long, @Valid @RequestBody request: MeetupAnswerRequest) =
        meetupService.answer(invitationId, request)
}
