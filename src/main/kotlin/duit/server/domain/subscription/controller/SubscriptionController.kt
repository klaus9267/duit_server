package duit.server.domain.subscription.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.subscription.dto.SubscriptionCreateRequest
import duit.server.domain.subscription.dto.SubscriptionResponse
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.service.SubscriptionService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/subscriptions")
@Tag(name = "Subscription", description = "구독 관련 API")
class SubscriptionController(
    private val subscriptionService: SubscriptionService,
) {

    @PostMapping
    @Operation(
        summary = "구독 생성",
        description = """
현재 인증 사용자의 구독을 1건 생성한다.

**type 별 body 필수 필드:**

| type | 필수 필드 | 알림 트리거 |
|---|---|---|
| EVENT_KEYWORD | keyword (1~50자) | 행사 제목·주최명에 키워드의 모든 단어가 있을 때 |
| EVENT_HOST    | hostId | 해당 주최가 새 행사 등록/승인 시 |
| EVENT_TYPE    | eventTypeCode (GET /api/v1/event-types 의 code. 옛 앱은 eventType) | 해당 유형의 새 행사 등록/승인 시 |
| JOB_KEYWORD   | keyword (1~50자) | 채용공고 제목·회사명·모집직종·근무지역·검색 키워드에 키워드의 모든 단어가 있을 때 |
| JOB_COMPANY   | companyId | 해당 회사의 새 채용공고 수집 시 |
| VOLUNTEER_KEYWORD | keyword (1~50자), eligibility | 봉사 제목·기관명에 키워드의 모든 단어가 있는 봉사가 모집을 시작할 때 |
| VOLUNTEER_ORGANIZATION | volunteerOrganizationId, eligibility | 해당 기관의 봉사가 모집을 시작할 때 (마감했다 다시 열릴 때 포함) |
| VOLUNTEER_REGION | region (+ sigungu), eligibility | 그 지역의 간호·의료 현장 봉사가 모집을 시작할 때 |

**봉사 구독:** eligibility(ALL·NURSING_STUDENT·NURSE, 없으면 ALL)로 지원할 수 없는 봉사는 알리지 않는다
(간호학생: 면허가 있어야 하는 봉사 제외, 간호사: 학생만 받는 봉사 제외). 알림은 봉사 피드(GET /api/v1/volunteers)에 보이는 카드만.

**키워드 매칭:** 대소문자·띄어쓰기·문장부호를 보지 않는다 ("중환자 실" = "중환자실"). 띄어 쓴 단어는 모두 있어야 한다 ("서울 간호사").
keyword 는 앞뒤 공백을 지우고 연속 공백을 하나로 줄여 저장한다. 같은 단어 묶음("간호사 서울" = "서울 간호사")은 중복 구독이다.

**알림:** 한 대상(행사·공고)에 여러 구독이 걸려도 알림은 한 건. 한 번의 채용 수집에서 여러 공고가 걸리면 푸시는 "새 맞춤 채용공고 N건" 한 건으로 묶는다.
푸시 알림을 끈 사용자는 알림함에만 쌓인다. 21:00~08:00 에 생긴 알림은 알림함에만 쌓고 푸시는 아침(08:01~)에 사용자당 한 건으로 묶어 보낸다.

type 이 사용하지 않는 다른 필드는 무시된다 — 클라이언트가 같은 Form 재사용 가능. 자기 type 의 필수 필드(빈 keyword / null hostId 등) 누락만 400.

**응답 (201 Created):** 생성된 구독 — 폴리모픽 [SubscriptionResponse] 자식 (oneOf 8종).
클라이언트는 응답의 type 필드로 어떤 자식인지 분기해 해당 필드 접근.

**예외:**
- 400 INVALID_REQUEST: 자기 type 의 필수 필드 누락 / 50자 초과 또는 글자·숫자 없는 keyword / 없는 행사 유형 / 동일 (사용자, type, 대상) 중복 구독
- 404 NOT_FOUND: hostId / companyId / volunteerOrganizationId 가 존재하지 않는 경우
- 409 CONFLICT: 구독이 이미 200개
- 401 UNAUTHORIZED: 인증 없음
        """,
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.CREATED)
    fun createSubscription(
        @Valid @RequestBody request: SubscriptionCreateRequest,
    ): SubscriptionResponse = subscriptionService.createSubscription(request)

    @GetMapping
    @Operation(
        summary = "구독 목록 조회",
        description = """
현재 인증 사용자의 구독을 ID 내림차순(최신순)으로 반환한다.

**응답 (200 OK):** 배열. 각 원소는 [SubscriptionResponse] sealed interface 의 자식 (oneOf):
- `EventKeywordSubscriptionResponse`  — { id, type, keyword, createdAt }
- `EventHostSubscriptionResponse`     — { id, type, host: { id, name }, createdAt }
- `EventTypeSubscriptionResponse`     — { id, type, eventType(옛 앱용), eventTypeCode, eventTypeName, createdAt }
- `JobKeywordSubscriptionResponse`    — { id, type, keyword, createdAt }
- `JobCompanySubscriptionResponse`    — { id, type, company: { id, name }, createdAt }
- `VolunteerKeywordSubscriptionResponse` — { id, type, keyword, eligibility, createdAt }
- `VolunteerOrganizationSubscriptionResponse` — { id, type, volunteerOrganization: { id, name }, eligibility, createdAt }
- `VolunteerRegionSubscriptionResponse` — { id, type, region, sigungu?, eligibility, createdAt }

봉사 구독(VOLUNTEER_*)은 includeVolunteer=true 이거나 type 으로 고를 때만 준다 (기존 앱은 모르는 type 을 받으면 목록 전체를 버린다).

클라이언트는 원소의 type 필드로 분기해서 자기 type 의 필드를 읽으면 됨.
페이지네이션은 없음

**예외:**
- 401 UNAUTHORIZED: 인증 없음
        """,
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getSubscriptions(
        @RequestParam(required = false) type: SubscriptionType?,
        @Parameter(description = "봉사 구독(VOLUNTEER_*)도 함께 받는다 (기본 false)")
        @RequestParam(defaultValue = "false") includeVolunteer: Boolean,
    ): List<SubscriptionResponse> = subscriptionService.getSubscriptions(type, includeVolunteer)

    @DeleteMapping("{subscriptionId}")
    @Operation(
        summary = "구독 삭제",
        description = """
본인 소유 구독만 삭제 가능. 삭제된 구독은 더 이상 알림을 트리거하지 않음.
기존 [Alarm] 은 그대로 유지된다 (구독이 삭제됐다고 과거 알람도 사라지지는 않음).

**Path:**
- subscriptionId: 삭제 대상 구독 ID

**응답 (204 No Content):** 본문 없음.

**예외:**
- 400 INVALID_REQUEST: 본인 소유 아님 / 존재하지 않는 ID
  (다른 사용자 구독 존재 여부 노출을 막기 위해 둘 다 동일 메시지로 400 응답)
- 401 UNAUTHORIZED: 인증 없음
        """,
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteSubscription(@PathVariable subscriptionId: Long) =
        subscriptionService.deleteSubscription(subscriptionId)
}
