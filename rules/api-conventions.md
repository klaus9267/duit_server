# API Conventions

> REST API 설계 규칙, 버전닝, 요청/응답 포맷, Swagger 규칙

## URL 설계

### 버전닝
```
api/v{version}/{resource}
```
- 현재: `v1` (대부분), `v2` (이벤트 목록 커서 페이지네이션)
- 예: `api/v1/events`, `api/v2/events`

### 리소스 네이밍
- **kebab-case** 사용: `api/v1/admin/auth`, `api/v1/check-nickname`
- **복수형**: `events`, `users`, `hosts`, `bookmarks`, `alarms`
- **서브리소스**: `api/v1/events/{eventId}/approve`
- **배치 작업**: `/batch` 접미사 — `api/v1/events/batch`, `api/v1/hosts/batch`
- **특수 엔드포인트**: `api/v1/events/calendar`, `api/v1/job-postings/calendar`, `api/v1/job-postings/count`, `api/v2/events/count`

### 전체 엔드포인트 매핑

| Controller | Base Path | 버전 | 엔드포인트 수 | 인증 |
|-----------|-----------|------|-------------|------|
| EventControllerV2 | `api/v2/events` | v2 | 3 | 없음 (공개) |
| EventController | `api/v1/events` | v1 | 7 | 관리자 작업만 |
| HostController | `api/v1/hosts` | v1 | 5 | CUD만 |
| UserController | `api/v1/users` | v1 | 8 | 대부분 |
| AuthController | `api/v1/auth` | v1 | 1 | 없음 (공개) |
| AuthControllerV2 | `api/v2/auth` | v2 | 1 | 없음 (공개) |
| LoginDeviceController | `api/v1/devices` | v1 | 3 | 전부 |
| SyncController | `api/v1/sync` | v1 | 1 | 전부 (기기별 로그인 토큰만) |
| HolidayController | `api/v1/holidays` | v1 | 1 | 없음 (공개) |
| PrivateImageController | `api/v1/my-images` | v1 | 2 | 전부 (본인 그림만) |
| DiaryController | `api/v1/diary` | v1 | 7 | 전부 (기기별 로그인 토큰만) |
| DiaryPhotoController | `api/v1/diary/photos` | v1 | 2 | 전부 (기기별 로그인 토큰만) |
| AdminHolidayController | `api/v1/admin/holidays` | v1 | 2 | 관리자·API 키 |
| MyProfileController | `api/v1/my-profile` | v1 | 2 | 전부 |
| FriendController | `api/v1/friends` | v1 | 4 | 전부 |
| FriendGroupController | `api/v1/friend-groups` | v1 | 5 | 전부 |
| FriendRequestController | `api/v1/friend-requests` | v1 | 3 | 전부 |
| FriendLinkController | `api/v1/friend-links` | v1 | 6 | `open` 의 보기와 쉬는 날만 공개 |
| FriendRoomController | `api/v1/friend-rooms` | v1 | 7 | 전부 (`open` 의 보기만 공개) |
| NearbyController | `api/v1/nearby` | v1 | 3 | 전부 |
| UserBlockController | `api/v1/user-blocks` | v1 | 3 | 전부 |
| MeetupController | `api/v1/meetups` | v1 | 4 | 전부 |
| DutyLinkController | `api/v1/duty-link` | v1 | 4 | `open` 만 공개 |
| CalendarFeedController | `api/v1/calendar-feed` | v1 | 4 | `{token}/duit.ics` 만 공개 |
| UserReportController | `api/v1/user-reports` | v1 | 1 | 전부 |
| AdminUserReportController | `api/v1/admin/user-reports` | v1 | 2 | 관리자 전용 |
| WardController | `api/v1/wards` | v1 | 7 | 전부 (`find` 와 `open` 의 보기만 공개) |
| MyWardController | `api/v1/ward` | v1 | 14 | 전부 |
| WardRosterController | `api/v1/ward/rosters` | v1 | 3 | 전부 |
| BookmarkController | `api/v1/bookmarks` | v1 | 2 | 전부 |
| AlarmController | `api/v1/alarms` | v1 | 7 | 전부 (푸시 시험 `test/*` 은 관리자 전용) |
| AlarmControllerV2 | `api/v2/alarms` | v2 | 1 | 전부 |
| DeadlineAlarmController | `api/v1/deadline-alarms` | v1 | 3 | 전부 |
| JobApplicationController | `api/v1/job-applications` | v1 | 1 | 전부 |
| SubscriptionController | `api/v1/subscriptions` | v1 | 3 | 전부 |
| CompanyController | `api/v1/companies` | v1 | 3 | `bookmarked` 만 |
| CompanyBookmarkController | `api/v1/company-bookmarks` | v1 | 1 | 전부 |
| AdminAuthController | `api/v1/admin/auth` | v1 | 2 | 없음 (login, login/verify 공개) |
| AdminController | `api/v1/admins` | v1 | 2 | 관리자 전용 |
| ViewController | `api/v1/views` | v1 | 1 | 없음 (공개) |
| EventTypeController | `api/v1/event-types` | v1 | 1 | 없음 (공개) |
| AdminEventTypeController | `api/v1/admin/event-types` | v1 | 5 | 관리자·API 키 |
| AssistantController | `api/v1/assistant` | v1 | 17 | 전부 (질문·다시 붙기·실시간 알림은 SSE) |
| AdminAssistantController | `api/v1/admin/assistant` | v1 | 2 | 관리자·API 키 |
| PlusController | `api/v1/plus` | v1 | 3 | `plans` 만 공개 |
| StoreNotificationController | `api/v1/webhooks/app-store`, `/google-play` | v1 | 2 | 없음 (공개, 앱은 부르지 않는다) |
| AdminPlusController | `api/v1/admin/plus` | v1 | 3 | 관리자 전용 |
| WakeAlarmController | `api/v1/wake/alarms`, `/awake` | v1 | 3 | 전부 |
| WakeHelperController | `api/v1/wake/helper`, `/requests` | v1 | 6 | 전부 |
| WakeMateController | `api/v1/wake/mates` | v1 | 2 | 전부 |

---

## Controller 규칙

### 필수 어노테이션
```kotlin
@RestController
@RequestMapping("api/v1/events")
@Tag(name = "Event", description = "행사 관련 API")
class EventController(
    private val eventService: EventService  // 생성자 주입
) {
    @GetMapping
    @Operation(summary = "행사 목록 조회", description = "행사 목록을 페이지네이션으로 조회합니다")
    @ResponseStatus(HttpStatus.OK)
    fun getEvents(
        @Valid @ParameterObject param: EventPaginationParam
    ) = eventService.getEvents(param)
}
```

### 체크리스트
- [ ] `@RestController` + `@RequestMapping`
- [ ] `@Tag(name, description)` on class
- [ ] 모든 엔드포인트에 `@Operation(summary, description)`
- [ ] 모든 엔드포인트에 `@ResponseStatus`
- [ ] 인증 필요 엔드포인트에 `@RequireAuth`
- [ ] Query params에 `@Valid @ParameterObject`
- [ ] Request body에 `@Valid @RequestBody`
- [ ] Expression-body style 선호 (`= eventService.xxx()`)

### HTTP 상태 코드 규칙

| 동작 | 메서드 | 상태 코드 | 응답 본문 |
|------|-------|---------|---------|
| 목록 조회 | GET | 200 OK | PageResponse / CursorPageResponse |
| 단건 조회 | GET | 200 OK | Response DTO |
| 생성 | POST | 201 CREATED | Response DTO |
| 수정 | PUT/PATCH | 200 OK | Response DTO |
| 삭제 | DELETE | 204 NO_CONTENT | 없음 |
| 승인/상태변경 | PATCH | 204 NO_CONTENT | 없음 |

### 인증 패턴
```kotlin
// 인증 필요 엔드포인트
@RequireAuth  // Swagger 자물쇠 + 401/403 응답 자동 추가
@ResponseStatus(HttpStatus.OK)
fun protectedEndpoint() = ...

// 관리자 전용 엔드포인트 — 관리자 토큰만 받고, AdminAuthorizationInterceptor 가 admins 테이블로 요청마다 검증 (해제 즉시 반영)
@RequireAdmin
@ResponseStatus(HttpStatus.OK)
fun adminEndpoint() = ...

// 공개 엔드포인트
@ResponseStatus(HttpStatus.OK)
fun publicEndpoint() = ...
```

- `/api/v1/admin*` 경로의 핸들러는 로그인 두 곳(`POST /api/v1/admin/auth/login`, `POST /api/v1/admin/auth/login/verify`)을 제외하고 모두 `@RequireAdmin` 이어야 한다 (`AdminEndpointAccessTest` 가 검증)

### 소셜 로그인 (`POST /api/v1/auth/social`, 2026-12-20~)
- 본문은 Firebase ID 토큰 문자열. 토큰의 `firebase.sign_in_provider` 가 `google.com`(GOOGLE)·`apple.com`(APPLE)일 때만 받는다. 앱과 웹이 제공하는 로그인 방식이 이 둘뿐이다 (카카오는 2026-01 앱에서 내림). 그 밖의 방식(`custom`, `password`, `anonymous`, `oidc.*` 등)은 400
- 방식은 사용자를 찾기 전에 정한다. 가입한 사용자(`users.provider_id` = 토큰 uid)는 가입할 때 방식(`users.provider_type`)과 같아야 하고, 다르면 400. 같은 Firebase 계정에 다른 로그인 방식을 이어도 가입한 방식으로만 들어온다
- 로그인 방식을 새로 열 때는 `AuthService.SIGN_IN_PROVIDERS` 에 넣고, 그 방식으로 가입한 사용자의 `provider_type` 을 정한다 (`ProviderType` 은 ORDINAL 로 저장되므로 값 순서를 바꾸지 않는다)
- 토큰의 이메일은 읽지도 저장하지도 않는다 (2026-12-25~). 사용자 응답(`UserResponse`)의 `email` 은 항상 빈 문자열이다. 필드를 빼거나 null 로 주면 배포된 앱이 "?" 로 보여 주므로 그 앱들이 사라질 때까지 남긴다
- 처음 가입한 사용자의 닉네임은 토큰의 `name`, 없으면 `사용자` 뒤에 임의의 여섯 자리 숫자다. 이미 쓰는 닉네임이면 뒤에 1부터 붙인다. `name` 은 가입하는 사람이 마음대로 정할 수 있는 값이고 닉네임은 친구와 병동 사람에게 보이므로, 보이지 않는 글자를 지우고 20자로 줄인다 (2027-01-02~)
- 닉네임 바꾸기(`PATCH /api/v1/users/nickname`)는 보이지 않는 글자나 이어진 공백이 들어 있으면 400 이다. 고쳐서 저장하면 앱이 보낸 값과 달라 실패로 본다. 앞뒤 공백만 지운다
- `POST /api/v1/auth/token`·`/id-token`(`DevAuthController`)은 아무 사용자의 토큰이나 주므로 `local` 프로필에서만 켠다. 프로필 이름이 틀리거나 비어도 켜지지 않게 `!prod` 가 아니라 `local` 로 적는다. 여기서 주는 ID 토큰은 커스텀 토큰으로 만든 것이라 `/auth/social` 에서 400 이다
- 운영 도구(듀잇 서퍼)는 관리자 계정 대신 API 키로 부른다. `Authorization: Bearer <키>` 로 보내고, JWT 로 읽히지 않는 값이면 `ApiKeyAuthenticator` 가 `api-keys`(env `SERVICE_API_KEYS`, `이름:SHA-256 hex` 를 쉼표로 이음)와 비교해 `ServiceClient` 로 인증한다. 서버에는 키 원문을 두지 않는다. 키는 `openssl rand -hex 32`, 해시는 `printf %s <키> | sha256sum`
- API 키로 열리는 관리자 기능은 `@RequireAdmin(allowApiKey = true)` 를 붙인 것뿐이다. 지금은 행사 등록(`POST /api/v1/events/admin`)·승인·수정·일괄 삭제. 회원 목록, 관리자 목록·해제, 주최 관리는 관리자 로그인만 받는다 (403). 사용자 본인 정보가 필요한 API(`SecurityUtil.getCurrentUserId`)도 API 키면 403
- 승인 대기 행사(`PENDING`)는 관리자나 API 키로만 본다. v2 목록에서 `status=PENDING` 이나 `statusGroup=PENDING` 을 비로그인으로 부르면 401, 일반 사용자는 403. v2 상세는 그 밖의 사용자에게 404 (없는 행사와 같게). 판단은 `AdminAccess`
- 관리자 로그인 실패 집계(`banned_ips`)와 로그인 알림에 쓰는 접속 주소는 `ClientIpResolver` 로 구한다. 접속한 쪽이 내부 주소(루프백·사설망)일 때만 `X-Forwarded-For` 를 오른쪽부터 읽어 처음 나오는 외부 주소를 쓴다. 운영은 Cloudflare Tunnel → nginx(`CF-Connecting-IP` 를 실제 주소로 삼아 `X-Forwarded-For` 를 그 값 하나로 덮어씀) → 앱 순서라 이 값이 방문자 주소다. 다른 앞단을 두면 nginx 설정을 같이 맞춘다

### 기기별 로그인 (`POST /api/v2/auth/social`, 2026-12-26~)
- 본문 `{idToken, device: {key, name, platform, appVersion?}, opened}` → `{accessToken, user, isNewUser, deviceId}`. 로그인 방식·가입 규칙은 v1 과 같다. 토큰에 기기 ID 와 로그인 번호가 들어간다
  - `key` 는 앱이 설치될 때 만들어 그 기기에만 두는 임의의 값(UUID)이다. 백업·기기 이전으로 다른 기기에 옮겨 가지 않게 저장한다
  - 화면 없이 도는 동안의 로그인은 `opened: false` 로 보낸다. 기기 목록의 마지막으로 연 시각이 바뀌지 않는다
- **앱은 401 일 때만 로그인이 끝난 것으로 본다**. 5xx·응답 없음이면 저장된 것을 그대로 보여 주고 나중에 다시 한다

| 어디서 | 응답 | 앱이 할 일 |
|--------|------|-----------|
| 로그인 | 401 `LOGIN_EXPIRED` | ID 토큰이 만료됐거나 잘못됐다. 토큰을 새로 받아도 같으면 로그인 화면 |
| 로그인 | 401 `DEVICE_SIGNED_OUT` | 이 기기를 로그아웃시켰다. 저장된 소셜 로그인으로는 다시 들어올 수 없다. 로그인 화면 |
| 그 밖의 API | 401 `UNAUTHORIZED` | 토큰이 만료됐다. 스스로 다시 로그인한다 |
| 그 밖의 API | 401 `DEVICE_SIGNED_OUT` | 로그인 화면 |

- 기기 목록 `GET /api/v1/devices`(지금 기기가 맨 앞, 나머지는 최근에 연 순서), 다른 기기 로그아웃 `DELETE /api/v1/devices/{deviceId}`, 지금 기기 로그아웃 `DELETE /api/v1/devices/current`. 로그아웃하면 그 기기의 토큰·푸시·AI 비서 실시간 연결이 모두 끊긴다. 다른 기기를 로그아웃시키면 그 기기로 화면에 뜨지 않는 푸시(`type=device_signed_out`)를 보낸다. 목록의 `signedInAt` 은 사람이 그 기기에서 마지막으로 로그인한 시각이다 (앱이 저장해 둔 로그인으로 스스로 다시 들어온 것은 치지 않는다). `diaryOpen` 은 그 기기에서 잠근 일지가 열려 있는지다
- v1 로그인(`/api/v1/auth/social`)도 로그아웃한 기기가 쓰던 소셜 로그인이면 401 `DEVICE_SIGNED_OUT` 이다. v1 로 받은 토큰에는 기기가 없어 `/devices/current` 는 409 이고 기기 목록에도 나오지 않는다

### 기기끼리 맞추기 (`POST /api/v1/sync`, 2026-12-26~)
- 한 번에 보내고 받는다. 요청·응답, 앱이 지킬 순서, 종류별 값은 `rules/duty-space.md`

### 친구 (`/api/v1/friends` …, 2026-12-27~)
- 보여 주는 것, 친구가 되는 길, 약속, 신고, 앱 없이 보는 링크의 약속은 `rules/friends.md`
- 응답에 회원 번호(`users.id`)를 넣지 않는다. 사람은 그 자리에서만 쓰는 번호(친구 행, 요청 행, 방의 구성원 행)로 가리킨다
- 짧은 번호를 넣어 보는 주소는 `CodeAttemptLimiter` 로 센다. 10분에 5번 틀리면 429 `TOO_MANY_ATTEMPTS` 와 `Retry-After`. 찾아보기 전에 미리 세고 맞으면 되돌린다 (찾은 뒤에 세면 한꺼번에 보낸 번호가 모두 지나간다). 접속 주소로도 세며, IPv6 는 앞 64비트로 센다 (`addressKey`)

### 병동 (`/api/v1/wards`, `/api/v1/ward` …, 2026-12-27~)
- `wards` 는 만들고 들어가는 것과 내 병동 모두(`mine`), `ward` 는 내가 들어가 있는 병동 하나다. 여러 곳이면 그곳에서의 내 번호를 `?me=` 로 보낸다. 근무표, 초대, 사람들의 달력을 채우는 규칙은 `rules/ward.md`
- 응답과 오류에 아직 들어오지 않은 사람의 온전한 이름을 넣지 않는다. 근무표를 받지 않은 이유는 몇 번째 줄인지로 알린다

### 잠근 일지 (`/api/v1/diary`, 2026-12-27~)
- 폰이 잠근 글을 맡아 두었다가 그 사람의 다른 기기에 준다. 서버는 풀 수 없다. 기기별 로그인 토큰만 받는다 (아니면 409)
- 잠그는 방법, 요청 순서, 겹친 글을 합치는 법은 `rules/duty-space.md` "잠근 일지"

| 409 의 `code` | 앱이 할 일 |
|--------------|-----------|
| `DIARY_ALREADY_ON` | 다른 기기가 먼저 켰다. 비밀번호를 물어 연다 |
| `DIARY_VAULT_CHANGED` | 다른 기기가 끄거나 새로 켰다. 열쇠와 cursor 를 버린다. 폰에 있는 글은 지우지 않는다 |
| `DIARY_LOCKED` | 이 기기의 일지가 잠겼다. 열쇠를 지우고 비밀번호를 다시 묻는다 |
| `DIARY_KEYS_CHANGED` | 다른 기기가 비밀번호나 복구 코드를 바꿨다. `GET /api/v1/diary/vault` 부터 다시 한다 |

### 듀잇 플러스 (`/api/v1/plus`, 2026-12-27~)
- 플랜 숫자, 산 구독 등록, 복원, 스토어마다 켜는 법은 `rules/plus.md`
- 스토어의 알림(`/api/v1/webhooks/app-store`, `/google-play`)은 서명을 따지지 않고 언제나 204 로 답한다. 알림에서는 어느 구독인지만 읽고 스토어에 다시 묻기 때문이다. 본문은 64KB 까지

### 알람 (`/api/v1/wake`, 2026-12-27~)
- 폰이 앞으로 울릴 알람을 맡기고, 답이 없으면 서버가 태블릿을 울리거나 깨워 주기로 한 사람에게 알린다. 알람을 맡기는 것은 폰의 기기별 로그인 토큰만 된다 (아니면 409, 폰이 아니면 400)
- 거절과 차단은 부탁한 사람에게 드러나지 않는다. 맡기는 때, 깨워 줄 사람, 같이 일어나기, 새벽에 보내는 푸시의 약속은 `rules/wake.md`

### 캘린더 구독 주소 (`/api/v1/calendar-feed`, 2026-12-27~)
- `GET /calendar-feed/{token}/duit.ics` 는 앱이 아니라 캘린더 앱이 부른다. 로그인 없이 iCalendar 글(`text/calendar`)을 준다. 닫은 주소는 404 다. 들어가는 것과 앱이 부르는 때는 `rules/duty-space.md`

### 화면에 뜨지 않는 푸시 (`SilentPushSender`, 2026-12-26~)
- data 의 `type` 만 보낸다 (`SilentPushType`: `device_signed_out` 로그아웃됨, `sync` 다른 기기에서 바뀐 것이 있음, `diary_locked` 일지가 잠김, `awake` 다른 기기에서 일어났다고 답함). 폰이 절전 중이거나 앱을 강제로 껐으면 늦게 오거나 오지 않으므로, 앱이 켜질 때 스스로 확인하는 것을 앞당기는 데에만 쓴다. 꺼져 있던 폰에는 종류마다 마지막 하나만 간다
- 기기별로 로그인하는 앱의 토큰(`user_device_tokens.login_device_id`)에만 보낸다. 배포된 앱은 이 종류를 모른다

### 관리자 로그인 (2단계 인증)
- 관리자 API 는 관리자 토큰만 받는다. 관리자 토큰은 JWT 에 `admin: true` 를 담아 `ROLE_ADMIN` 을 주는 토큰으로, 관리자 로그인으로만 발급한다 (`JwtTokenProvider.createAdminAccessToken`). `AdminAccess` 는 관리자 토큰이면서 `admins` 에 있는 사용자만 통과시킨다. 관리자인 사용자의 소셜 로그인 토큰은 관리자 API 에서 403
- 관리자 토큰 유효 시간은 `JWT_ADMIN_VALIDITY`(ms, 기본 12시간). 사용자 토큰(`JWT_VALIDITY`)과 따로 정한다
- `POST /api/v1/admin/auth/login` `{adminId, password, deviceToken?}` — 비밀번호가 맞으면
  - 신뢰 기기면(`deviceToken` 이 같은 관리자의 만료되지 않은 기기 토큰) `{accessToken, verificationRequired: false}`
  - 아니면 6자리 인증 코드를 Discord(`DISCORD_ADMIN_LOGIN_CODE_WEBHOOK_URL`)로 보내고 `{verificationRequired: true, challengeToken, expiresInSeconds: 300}`. 인증 코드는 관리자마다 10분에 5번까지 요청한다 (넘으면 409)
- `POST /api/v1/admin/auth/login/verify` `{challengeToken, code}` — 맞으면 `{accessToken, deviceToken}`. 기기 토큰이 있으면 확인한 때부터 30일 동안 인증 코드를 건너뛴다 (쓸 때마다 늘리지 않는다)
  - 코드는 5분 안에, 요청 하나에 5번까지 입력한다. 확인한 요청은 다시 쓸 수 없다. 시간이 지났거나 다 쓴 요청은 400 이고 처음부터 다시 로그인한다
  - 틀린 코드는 400 과 남은 횟수를 알리고, 비밀번호 실패처럼 IP 로그인 실패로 센다 (`banned_ips`, 마지막 실패 뒤 24시간 안에 이어진 실패 5번이면 차단). 시도 횟수는 400 이어도 커밋한다 (`noRollbackFor`)
  - IP 실패는 로그인 트랜잭션 안에서 센다 (`BannedIpService`, 행을 `INSERT … ON DUPLICATE KEY` 로 만들고 `FOR UPDATE` 로 읽어 더한다). `REQUIRES_NEW` 로 세면 요청 하나가 커넥션을 둘 쓰게 되어, 로그인하지 않은 사람이 틀린 로그인을 풀 크기(10)만큼 겹쳐 보내는 것만으로 모든 API 가 멈춘다
  - 같은 요청을 동시에 여러 번 확인하지 못하도록 요청 행을 `FOR UPDATE` 로 잠근다
- 인증 코드 채널은 관리자만 볼 수 있어야 한다. 요청하지 않은 코드가 오면 비밀번호가 샌 것이다 (메시지에 접속 주소·User-Agent 가 있다). 비밀번호를 바꾸는 API 는 없어 `admins.password` 를 BCrypt 해시로 직접 바꾼다
- DB 에는 확인 토큰·기기 토큰의 SHA-256 만, 인증 코드는 확인 토큰을 키로 한 HMAC-SHA256 만 둔다 (`AdminLoginSecrets`). 인증 코드는 트랜잭션 커밋 뒤에 비동기로 보낸다 (`AdminLoginCodeSender`)
- `ADMIN_LOGIN_CODE_ENABLED`(기본 true)를 끄면 비밀번호만으로 관리자 토큰을 준다 (local 프로필은 기본 false). 켠 채 `DISCORD_ADMIN_LOGIN_CODE_WEBHOOK_URL` 이 비어 있으면 앱이 뜨지 않는다 (배포 헬스체크에서 걸려 이전 컨테이너가 남는다)
- 관리자 토큰을 발급하면(비밀번호만·신뢰 기기·인증 코드 확인) Discord(`DISCORD_ADMIN_LOGIN_WEBHOOK_URL`)로 방식과 접속 정보를 알린다 (`AdminLoginAlert`). 웹훅이 비어 있으면 보내지 않는다. 소셜 로그인은 관리자 권한이 없어 알리지 않는다
- 비밀번호 실패는 IP 별(`banned_ips`)과 관리자 계정별(`admin_login_failures`, 2026-12-20~)로 센다. 계정 실패가 최근 1시간에 10번(`AdminAuthService.MAX_PASSWORD_FAILURES`·`PASSWORD_FAILURE_WINDOW`)이면, 신뢰 기기 토큰 없이 온 로그인은 비밀번호를 확인하지 않고 틀린 비밀번호와 같은 400 을 준다. 신뢰 기기에서는 비밀번호를 확인해 그대로 로그인한다
  - 한도 동안 거절한 요청은 IP 실패로만 세고 계정 실패로는 세지 않는다. 실패가 1시간 창에서 빠지면 다시 비밀번호를 확인한다. 없는 관리자 ID 의 실패는 계정 기록을 남기지 않는다
  - 비밀번호를 확인하지 않는 요청(없는 관리자 ID, 한도)도 가짜 해시로 BCrypt 를 한 번 돌린다. 응답 시간으로 있는 관리자 ID 를 알아낼 수 없게 한다
  - 한도에 닿는 순간(10번째 실패) Discord 관리자 로그인 채널로 마지막 접속 주소와 함께 알린다 (`AdminLoginAlert.onPasswordFailureLimit`). 계정 실패 기록은 400 이어도 커밋한다 (`login` 의 `noRollbackFor`)
- 운영 도구(듀잇 서퍼)는 관리자 로그인을 쓰지 않는다. 인증 코드를 입력할 사람이 없으므로 API 키를 쓴다
- 관리자 웹(duit-admin)은 기기 토큰을 브라우저 localStorage 에 두고 로그인 요청 본문에 함께 보낸다. 관리자 웹과 API 가 다른 사이트라 쿠키를 쓰지 않는다

### CORS 정책
- 허용 origin은 `SecurityConfig.corsConfigurationSource()`에서 명시적으로 관리한다
- 운영 웹 클라이언트는 `https://dutyit.net`, `https://www.dutyit.net`을 허용한다
- origin에는 scheme과 host만 사용하며 trailing slash나 path를 포함하지 않는다
- `allowedOriginPatterns`는 정규식이 아닌 origin pattern 문법이므로 일반 도메인의 점(`.`)을 escape하지 않는다

### 관리자 계정 관리 엔드포인트
- `GET /api/v1/admins` — 관리자 전용. `page`, `size`(1~100), `sortDirection` 만 받고 정렬은 항상 `id`(등록 순). 응답 `AdminResponse`: `id`, `adminId`, `userId`, `nickname`, `createdAt` (비밀번호 해시·`providerId` 미포함). 목록만으로 해제 대상을 식별할 수 있어 별도 상세 API는 두지 않는다
- `DELETE /api/v1/admins/{id}` — 관리자 전용. `id` 는 목록 응답의 `id`. 사용자 계정은 유지하고 그 사용자의 `admins` 행을 모두 삭제한다. 본인 해제 400, 대상 없음 404
- 해제는 `admins` 전체 행을 id 순서로 `FOR UPDATE` 잠가 직렬화하고, 락을 얻은 뒤 요청자 권한을 재검증한다. 관리자끼리 동시에 해제해도 한 명은 남는다
- 관리자 계정을 만드는 API 는 제공하지 않는다. 관리자 추가는 `admins` 에 직접 insert 한다 (`password` 는 BCrypt 해시, `user_id` 는 기존 사용자). 신규 DB 의 첫 관리자도 같다
- 운영 DB 의 `admins` 에 unique 제약(`user_id`, `admin_id`)이 있다고 가정하지 않는다. 해제는 행 id 가 아니라 사용자 기준으로 처리해 중복 행이 있어도 동작하고, 같은 `adminId` 행이 둘 이상이면 로그인은 400 으로 거부한다

### Actuator 노출 범위
- 웹으로 노출하는 엔드포인트는 `health`(배포 스크립트·compose 헬스체크)와 `prometheus`(Prometheus 수집)뿐이다. `management.endpoints.web.exposure.include` 에 `*` 를 쓰지 않고, 늘릴 때는 사용처를 함께 적는다
- `SecurityConfig` 도 `/actuator/health/**` 는 누구에게나, `/actuator/prometheus` 는 내부망에서 프록시 없이 바로 온 요청(`ClientIpResolver.isFromInside`)에만 연다. nginx 를 거친 인터넷 요청은 `X-Forwarded-For` 가 있어 401 이다 (2027-01-02~, 전에는 누구나 볼 수 있었다). 새 엔드포인트를 열 때는 `application.yml` 과 `SecurityConfig` 를 함께 바꾸고 `ActuatorExposureTest` 를 갱신한다
- `health` 상세(`show-details`)는 `never` 로 둔다
- Prometheus 는 docker 네트워크 안(`duit-server-*:8080`)에서 인증 없이 수집한다. 앞단 nginx 설정은 저장소 밖에 있다

### 사용자 디바이스 토큰 엔드포인트
- 기존 등록 엔드포인트는 `PATCH /api/v1/users/device/{token}`를 유지하되, 새 토큰을 **추가 등록**한다
- 디바이스 토큰은 컨트롤러에서 `@NotBlank`, `@Pattern` 같은 표준 Bean Validation으로 선검증하고 서비스는 검증 완료 입력만 받는다
- 같은 사용자가 이미 가진 토큰을 다시 등록하면 성공으로 처리하고 중복 row는 만들지 않는다
- 다른 사용자가 이미 가진 토큰을 등록하면 지금 사용자로 옮긴다
- 기기별로 로그인한 앱이면 그 기기에 이어 두고, 기기마다 마지막에 등록한 토큰 하나만 남긴다
- 로그아웃 시 현재 기기 토큰 제거는 `DELETE /api/v1/users/device/{token}`로 처리한다
- 삭제 엔드포인트는 토큰이 이미 없어도 `204 NO_CONTENT`로 idempotent 하게 처리한다
- 디바이스 토큰은 path variable로 전달되므로, 서버/프록시 접근 로그 노출 여부를 운영에서 점검해야 한다
  - cloudflared 가 syslog 에 남기는 요청 줄(`dest=…/users/device/{token}`)은 promtail 이 Loki 에 넣기 전에 `***` 로 바꾼다 (`docker/monitoring/promtail.yml`). 받은 링크(`…/open/{token}`)와 캘린더 구독 주소의 token 도 같다. 서버 로그에는 토큰을 쓰지 않는다 (FCM 실패 로그는 순번만)

### 회원 탈퇴 (`DELETE /api/v1/users`, 2026-12-25~)
- 회원이 가진 행을 모두 지운다. 구독·채용공고 북마크·회사 북마크는 `UserService.withdraw`, 행사 북마크·알림·기기 토큰·관리자 행은 `User` cascade, 나머지는 외래키 `ON DELETE CASCADE` 가 맡는다
- 커밋된 뒤 Firebase 계정(`users.provider_id`)도 지운다 (`FirebaseUtil.deleteUserAfterCommit`). 5초까지만 기다리고, 지우지 못해도 204 다. 지우지 못한 계정은 uid 를 error 로그로 남긴다
- 이미 탈퇴한 회원이 다시 불러도 204 다. 응답을 받지 못한 앱이 다시 부를 수 있다. 앞의 탈퇴가 아직 끝나지 않았으면 회원 행 잠금(`UserRepository.findForUpdateById`)에서 기다린다

### 채용공고 상세 응답 규칙
- `GET /api/v1/job-postings/{jobPostingId}`는 목록 DTO 재사용 대신 상세 전용 DTO를 사용한다
- 고용24 상세 응답은 DB에 저장된 구조화 필드 기준으로 만들고, `corpInfo`는 `company` 연관 엔티티에서 복원한다
- 우리 서비스 메타 정보는 `id`, `wantedAuthNo`, `isBookmarked`, 정렬 기준인 `postedAt`/`expiresAt`/`salaryMin`, `createdAt`, `updatedAt`처럼 최소 필드만 루트에 둔다
- 목록 API는 가벼운 summary DTO를 유지하고, 상세 API만 `wantedDtl` 기반 richer payload를 내려준다
- 채용공고 목록 API는 고용24 공고 중 간호사가 대상에 포함된 직종코드(`304000`, `304001`, `304002`) 공고만 노출한다. 간호조무사 코드 `307500`은 제외한다. 잡알리오·병원 채용 페이지 공고는 수집할 때 간호사 공고만 골라 저장하므로 직종코드 조건을 걸지 않는다 (`JobPostingListing.nurseTarget`). 중복 판정 대상도 같은 조건으로 고른다
- 응답에 `sourceType`(`WORK24`, `ALIO`, `HOSPITAL`)이 있다. 앱은 1.5.0 부터 이 값을 읽고, 모르는 값이면 고용24 링크를 만들지 않고 `dtlRecrContUrl` 로 원문을 연다. 출처를 추가할 때도 기존 필드의 타입과 null 여부는 바꾸지 않는다 (웹은 `company` 가 객체여야 하고, 앱은 `collectPsncnt` 를 문자열로 읽는다)
- 고용24 공고: `wantedAuthNo` = 구인인증번호, `dtlRecrContUrl` = 고용24 공고 화면(`https://www.work24.go.kr/wk/a/b/1500/empDetailAuthView.do?wantedAuthNo=…`, 지원할 수 있는 주소). 2027-01-02 전에는 모집 내용 글자만 나오는 주소였다. 회사가 고용24에서 비공개로 돌린 공고는 `isActive` = false 다
- 잡알리오 공고: `wantedAuthNo` = `ALIO-{채용공시일련번호}`, `dtlRecrContUrl` = 잡알리오 공고 페이지(`https://job.alio.go.kr/recruitview.do?idx=`), `jobsCd`·급여 필드 = null, `regionCd`·`empTpCd` = 잡알리오 코드 목록(쉼표 구분). 첨부 이미지가 아닌 파일은 `attachFileUrl` 에 넣지 않는다 (앱이 이미지로 그린다)
- 병원 채용 페이지 공고: `wantedAuthNo` = `HOSP-{16진수 24자리}`, `dtlRecrContUrl` = 병원 사이트의 공고 주소(쓸 수 없으면 채용 목록 주소, RFC 3986 형식), `jobsCd`·`empTpCd`·숫자 급여 = null, `collectPsncnt` = 인원 수 숫자 문자열(웹은 뒤에 "명"을 붙인다. 0명·00명·O명 같은 자리표시나 숫자가 없으면 null), `salTpNm` = 급여 원문, `workRegion`·`regionCd` = 일하는 곳의 주소와 시도 코드 2자리(대개 병원, 검진센터 같은 다른 곳이면 그곳), `receiptCloseDt` = `yyyyMMdd`·"채용시까지"·"상시채용"·null(마감을 모름), `postedAt` = 병원 게시일(모르면 접수 시작일, 그것도 모르면 처음 본 날이고 이때 `postedAtEstimated` = true. 새 공고만 모아 보이는 화면은 true 인 공고를 뺀다). 앱은 `HOSPITAL` 을 모르는 출처로 보고 `dtlRecrContUrl` 로 원문을 연다
- 우선 출처(고용24 > 잡알리오 > 병원 채용 페이지)와 같은 공고로 판정된 공고(`duplicateOfId` 있음)는 목록·달력에서 숨긴다. 북마크 목록(`bookmarked=true`)과 상세 조회에서는 그대로 보여 준다
- 목록과 개수의 `facilityTypes`·`careers`·`shifts` 는 공고 글을 읽어 저장해 둔 특징으로 거른다 (`rules/entities.md`). 보내지 않으면 거르지 않는다
  - `facilityTypes`(HOSPITAL·CARE_HOSPITAL·CARE_FACILITY·OTHER): 고른 것 중 하나. 응답의 `facilityType` 과 같은 값
  - `careers`(GRADUATE·ENTRY·ONE_TO_THREE·THREE_TO_FIVE·FIVE_TO_TEN·TEN_PLUS): 고른 것 중 하나라도 지원할 수 있으면 포함. 신입을 받는지 적지 않은 공고는 GRADUATE·ENTRY 에, 연차 없이 "경력" 만 적은 공고는 연차 구간 모두에 든다
  - `shifts`(DAY·EVENING·NIGHT): 고른 근무만으로 일할 수 있는 자리가 하나라도 있으면 포함. 나이트 없는 공고는 `DAY,EVENING`, 나이트 전담은 `NIGHT`. 근무를 알 수 없는 공고는 빠진다
- `GET /api/v1/job-postings/count` : 목록과 같은 조건을 받아 맞는 공고 수를 숫자 하나로 준다 (`field`·`size`·`cursor` 는 받지 않는다). 같은 조건으로 목록을 끝까지 넘긴 개수와 항상 같아야 한다. 조건은 `JobPostingFilterParam` 한곳에 두고 목록 파라미터가 이를 물려받으며, 쿼리도 `JobPostingRepositoryImpl.matching` 하나를 함께 쓴다. 조건을 더할 때 이 둘에 더한다. 캐시하지 않는다
- 잡알리오 공고 필터: `workRegions` 는 지역 코드(R3010 서울 ~ R3026 세종, R3030 해외 = ETC)로 맞추고, R3027 전남광주는 GWANGJU·JEONNAM 둘 다에 걸린다. `employmentTypes` 는 R1010 정규직·R1030 무기계약직 = FULL_TIME, R1040 비정규직 = CONTRACT, R1060·R1070 청년인턴 = INTERN. 잡알리오에는 급여가 없어 `salaryType` 필터에 걸리지 않고 급여순 정렬에서는 맨 뒤에 온다
- 고용24 공고 필터: `workRegions` 는 `regionCd`(시군구 코드 5자리)의 앞 두 자리로 맞춘다. 전남광주통합특별시는 12로 시작하는 코드로 오며, 옛 광주 자치구(12210 동구, 12240 서구, 12270 남구, 12300 북구, 12330 광산구)는 GWANGJU, 나머지 12xxx 는 JEONNAM 이다. 통합 전 코드(광주 29, 전남 46)도 그대로 맞춘다. `employmentTypes` 는 `empTpCd` 로 맞춘다: 10·11 = FULL_TIME, 20·21 = CONTRACT, 4 = DISPATCH. 11·21(시간(선택)제)은 PART_TIME 이기도 해서 두 유형에 모두 걸린다
- 병원 채용 페이지 공고 필터: `workRegions` 는 고용24와 같은 시도 코드 앞자리로 맞추고(강원 42·51, 전북 45·52), 코드가 없으면 주소 글자로 맞춘다. `employmentTypes` 는 `empTpCd` 가 없으므로 이름으로 맞춘다 (임시직 = CONTRACT). 마감을 모르는 공고(`receiptCloseDt` null)는 `closeTypes` 필터에 걸리지 않는다. 숫자 급여가 없어 급여순 정렬에서는 맨 뒤에 온다
- `JobPostingResponse`는 별도 이름 변환보다 `JobPosting` 엔티티 필드명을 최대한 그대로 따른다. 예: `wantedTitle`, `jobsNm`, `workRegion`, `empTpNm`
- 응답 DTO에 축약 필드가 포함되면 `@Schema(description = ...)`로 의미를 반드시 명시한다. 예: `minEdubgIcd`, `staAreaRegionCd`, `mltsvcExcHope`

---

## Request DTO 규칙

### 기본 구조
```kotlin
@ValidDateRange  // 커스텀 교차 필드 검증 (필요 시)
data class EventCreateRequest(
    @field:NotBlank(message = "행사 제목은 필수입니다")
    @field:Schema(description = "행사 제목", example = "2025 AI 컨퍼런스")
    val title: String,

    @field:Schema(description = "행사 시작 일시 (선택)", example = "2025-02-15T09:00:00")
    override val startAt: LocalDateTime?,
) : EventScheduleSource {
    fun toEntity(hosts: List<Host>): Event = Event(
        title = title,
        startAt = startAt,
        // ...
    )
}
```

### 체크리스트
- [ ] `data class`
- [ ] 필수 필드에 `@field:NotBlank` / `@field:NotNull`
- [ ] 모든 필드에 `@field:Schema(description, example)`
- [ ] 엔티티 변환 시 `toEntity()` 팩토리 메서드 포함
- [ ] 교차 필드 검증이 필요하면 커스텀 `@Constraint` 어노테이션

### 검증 어노테이션 정리

| 어노테이션 | 용도 | 예시 |
|-----------|------|-----|
| `@field:NotBlank` | 필수 문자열 | title, uri |
| `@field:NotNull` | 필수 non-null | type (구독) |
| `@field:NotEmpty` | 필수 컬렉션 | hostIds (List) |
| `@field:Size(min, max)` | 문자열 길이 | nickname(2~20), password(8~100) |
| `@field:Min` / `@field:Max` | 숫자 범위 | year, month |
| `@ValidDateRange` | 날짜 교차 검증 (`EventScheduleSource` 구현 클래스에) | EventCreateRequest, EventUpdateRequest |

- 목록에 null 이 섞인 요청은 400 이다 (`JacksonConfig`, 2026-12-27~). 목록이나 맵 안에 든 목록까지는 보지 않으므로 그런 요청은 받는 쪽에서 확인한다 (`SyncService`). 종류를 적지 않은 multipart 파트(`application/octet-stream`)의 JSON 도 같다 (2027-01-02~)

### 엉뚱한 값 (2027-01-02~)
서버 오류는 운영 알림을 울리므로, 잘못 만든 요청은 모두 4xx 로 답한다 (`MalformedRequestTest`)
- **날짜**: 주소와 본문에 적는 날짜·달은 1900~2100년만 받는다 (`RequestDates`, 400). DB 는 1000~9999년만 다루고 받은 날에 하루이틀을 더해 찾는 곳도 있다. 주소의 빈 날짜는 적지 않은 것과 같다. 더 좁은 범위가 필요하면 그 도메인에서 확인한다 (`SyncKeys`, `JobApplicationDetail`). 커서에 든 날짜는 저장된 값이라(마감일을 모르는 봉사는 9999-12-31) 1000~9999년을 받는다. 날짜를 담은 커서를 새로 만들면 `RequestDates.cursorModule()` 을 단다
- **긴 글**: 정규식으로 다듬기 전에 길이부터 본다. 본문은 1MB 까지 오고, 같은 글자를 되짚는 식(`\s*/?\s*`)은 길이의 제곱만큼 걸려 요청 하나가 CPU 하나를 오래 붙잡는다. 되짚지 않는 반복(`*+`)으로 적는다 (`AssistantInputSanitizer`)
- **목록 파라미터**: `?types=A,B` 와 `?types=A&types=B` 를 모두 받고, 빈 칸과 되풀이한 값은 버린다 (`QueryListConverter`). 그래서 enum 목록은 그 enum 의 개수를 넘지 않는다. 조회 조건을 목록만큼 `or` 로 잇는 곳은 여기에 기대므로, 글자나 숫자 목록을 그렇게 쓰려면 개수 한도를 따로 둔다 (`VolunteerFeedParam.dates`)
- **쿼리 파라미터 객체**: 생성자에 적은 이름만 읽는다 (`QueryBindingAdvice`). `page.x` 처럼 안쪽을 가리키는 이름은 무시하고, 대괄호는 `types[]` 와 `types[0]`~`types[99]` 만 받는다 (그 밖은 400)

---

## Response DTO 규칙

### 기본 구조
```kotlin
data class EventResponseV2(
    val id: Long,
    val title: String,
    val startAt: LocalDateTime?,     // 행사 기간이 없는 행사(공모전·서포터즈)는 null
    val eventType: String,           // Deprecated: 옛 앱용 기본 유형 (아래 "행사 유형")
    val eventTypeCode: String,
    val eventTypeName: String,
    val host: HostResponse,          // Deprecated: hosts 의 첫 번째 (구 클라이언트 호환)
    val hosts: List<HostResponse>,
    val viewCount: Int,
    val isBookmarked: Boolean = false
) {
    companion object {
        fun from(event: Event, types: EventTypeSnapshot, isBookmarked: Boolean = false) = EventResponseV2(
            id = event.id!!,
            title = event.title,
            // ...
        )
    }
}
```

### 체크리스트
- [ ] `data class`
- [ ] `companion object { fun from(entity): Response }` 팩토리 패턴
- [ ] 엔티티를 직접 반환하지 않을 것
- [ ] 중첩 엔티티도 Response DTO로 변환 (예: `event.hosts.map(HostResponse::from)`)
- [ ] `EventResponseV2` 구조를 바꾸면 `CacheConfig.CACHE_SCHEMA_VERSION` 을 올린다 — blue-green 전환 중 구/신 서버가 같은 Redis 캐시를 역직렬화하지 않도록

### 행사 주최 입력/응답 (다중 주최)
- 요청: `hosts: [{ hostId }, { hostName, thumbnailIndex? }]` (1~20개, 순서 유지). 신규 주최 로고는 multipart `hostThumbnails` 파트 목록에서 `thumbnailIndex` 로 매핑, 주최가 **새로 생성될 때만** 업로드
- 레거시: `hostId` / `hostName` + `hostThumbnail` (단일 주최). `hosts` 와 섞으면 400. `deleteHostThumbnail` 은 레거시 전용. 둘 다 보내면 `hostId` 를 쓰고, 그 주최가 없을 때만 `hostName` 으로 찾거나 만든다 (서퍼가 기억해 둔 주최가 자동 정리된 경우). `hostId` 만 보냈는데 없으면 404
- 주최 로고 수정/삭제는 `PUT /api/v1/hosts/{hostId}` 로만
- 응답: `hosts` (순서대로) + `host` (= 첫 번째, Deprecated). 목록의 `hostId` 필터는 "주최 중 하나라도 일치"
- 행사 일괄 삭제나 행사 수정으로 주최가 빠졌을 때 그 주최에 남은 행사가 없으면 주최도 지운다 (로고 파일 포함, `HostService.deleteHostsWithoutEvents`). 구독자가 있는 주최는 남긴다. 주최 API 로 따로 만든 주최는 아직 행사가 없어도 지우지 않는다
- 컬렉션(`hosts`)을 페이지 쿼리에서 fetch join 하지 말 것 — `default_batch_fetch_size` 로 로딩 (메모리 페이징 방지)

### 행사 제보 (`POST /api/v1/events`, 로그인 없음)
- 누구나 보낼 수 있으므로 승인 전에는 아무것도 공개하지 않는다. 행사는 `PENDING` 이고, 제보에 적힌 새 주최는 승인된 행사가 생길 때까지 `GET /api/v1/hosts` 에 나오지 않는다. 관리자와 API 키에게는 나온다 (2027-01-02~)
- 행사 `uri` 는 `http://`·`https://` 로 시작해야 한다 (400). 앱·웹·관리자 화면이 링크로 열기 때문에 `javascript:` 같은 주소를 받지 않는다. 수정(`PUT`)과 관리자 등록도 같다
- 횟수: 한 주소에서 한 시간에 20번, 모두 합쳐 하루 200번 (`EventSubmissionLimiter`, 넘으면 429). 웹의 제보 화면은 웹 서버가 대신 보내 여러 사람이 한 주소로 들어온다. 관리자와 API 키(서퍼)는 세지 않는다
- Discord 알림에는 제목과 주최를 서식 없이 적은 그대로 보여 준다. 제목에 적은 글이 다른 주소로 가는 링크로 보이지 않게 한다

---

## 페이지네이션 규칙

### Offset 기반 (v1, 관리자용)
```kotlin
data class PageResponse<T>(
    val content: List<T> = emptyList(),
    val pageInfo: PageInfo   // totalElements, totalPages, page, size, hasNext
)
```

### Cursor 기반 (v2, 클라이언트용)
```kotlin
data class CursorPageResponse<T>(
    val content: List<T> = emptyList(),
    val pageInfo: CursorPageInfo  // hasNext, nextCursor (Base64), pageSize
)
```

### Pagination Param 작성
```kotlin
data class EventCursorPaginationParam(
    @get:Parameter(description = "다음 페이지 커서")
    val cursor: String? = null,

    @get:Parameter(description = "페이지 크기 (1~100)")
    @get:Schema(minimum = "1", maximum = "100", defaultValue = "10")
    val size: Int = 10,

    @get:Parameter(description = "정렬 필드")
    @get:Schema(defaultValue = "CREATED_AT")
    val field: PaginationField = PaginationField.CREATED_AT,
) {
    init {
        require(size in 1..100) { "size는 1 이상 100 이하여야 합니다" }
    }
}
```

- 채용공고 목록 API는 `field=CREATED_AT|EXPIRES_AT|SALARY` 정렬을 지원한다
  - `CREATED_AT`: 고용24 등록 시각 내림차순
  - `EXPIRES_AT`: 미래 마감 시각 오름차순. 채용시까지/상시 공고는 고정 마감 공고 뒤에 배치
  - `SALARY`: 지급 주기를 연간 추정액으로 환산한 최소 급여 내림차순. 미공개 공고는 마지막에 배치
- 마감일이 지난 공고는 `isActive` 값이 갱신되지 않았더라도 모든 목록 조회에서 제외한다
- 급여 연간 환산은 월급×12, 시급×2,508(월 209시간), 일급×261 기준을 사용한다
- 채용공고 커서는 선택한 정렬값과 `id`를 함께 Base64로 인코딩한다. 다음 페이지 요청에는 첫 페이지와 같은 `field`를 전달해야 한다
- 기존 `{id}` 전용 커서는 기본 `CREATED_AT` 정렬에서만 호환한다. `EXPIRES_AT`/`SALARY`에 정렬값이 없는 커서를 보내면 `400 BAD_REQUEST`를 반환한다
- 행사 목록 API의 `searchKeyword`는 행사 제목 또는 주최자명(여러 주최 중 하나라도)에 부분 일치하면 조회한다

- `PaginationParam` 을 쓰는 목록은 정렬할 수 있는 필드를 `sortableFields` 로 정한다 (기본 `ID`·`CREATED_AT`, 주최는 `ID`·`NAME`). 그 밖의 필드로 정렬하면 400. 정렬을 스스로 만드는 목록은 `toPageableUnsorted()` 를 쓴다. 페이지 크기의 상한은 `maxSize` (기본 100, 주최 1000), 페이지 번호는 1,000,000 에서 멈춘다 (2027-01-02~)
- 정렬 필드를 받지 않는 목록은 `PaginationParam` 을 상속해 `field` 를 `PaginationField.ID` 로 고정하고 `@get:Parameter(hidden = true)` 로 Swagger 에서 숨긴다 (`AdminPaginationParam`). 엔티티에 없는 필드(`NAME` 등)가 `Sort` 로 흘러 500 이 나는 것을 막는다
- 소량 테이블 목록은 드라이빙 테이블에서 시작하는 JPQL 생성자 표현식(`SELECT new ...Response(...)`)으로 필요한 컬럼만 조회한다 (엔티티 로딩·N+1 없음, `countQuery` 는 조인 없이)

### 정렬 옵션 (PaginationField)

| 필드 | 설명 | 기본 방향 |
|------|-----|---------|
| ID | ID 최신순 | DESC |
| CREATED_AT | 등록일 최신순 | DESC |
| START_DATE | 시작일 임박/종료순 | ASC(ACTIVE) / DESC(FINISHED) |
| RECRUITMENT_DEADLINE | 모집 마감 임박순 | ASC(ACTIVE) / DESC(FINISHED) |
| VIEW_COUNT | 조회수 많은순 | DESC |

---

## Multipart 요청 처리

```kotlin
@PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
fun createEvent(
    @Valid @RequestPart("data") eventRequest: EventCreateRequest,  // JSON 파트
    @RequestPart("eventThumbnail", required = false)
    @Parameter(description = "행사 썸네일 이미지")
    eventThumbnail: MultipartFile?,  // 파일 파트
) = eventService.createEvent(eventRequest, eventThumbnail)
```
- JSON 데이터: `@RequestPart("data")` + `@Valid`
- 파일: `@RequestPart("name", required = false)` + `@Parameter`
- 이미지 파일은 `FileStorageService.uploadFile` 로 저장한다 (행사 썸네일 `events`, 주최 로고 `hosts`). 10MB 이하, 이름 확장자 jpg·jpeg·png·gif·webp, Content-Type `image/*` 에 더해 파일 앞부분 서명이 JPEG·PNG·GIF·WEBP 여야 한다. 어긋나면 400 (2026-12-20~, 전에는 500)
  - 저장 이름은 `{epoch ms}_{UUID}.{확장자}` 로 서버가 정하고, 확장자는 서명으로 확인한 형식을 따른다 (JPEG 는 `.jpg`). 올린 파일 이름은 쓰지 않는다
  - 지울 때(`deleteFile`)는 업로드 폴더 안의 파일만 지운다
  - `/uploads/**` 는 정적 리소스로 내보내고, 응답에 `Content-Security-Policy: default-src 'none'; sandbox` 를 붙인다 (`SecurityConfig`)

---

## 에러 응답 포맷

```json
{
    "code": "VALIDATION_FAILED",
    "message": "입력값 검증에 실패했습니다",
    "fieldErrors": [
        {
            "field": "title",
            "rejectedValue": "",
            "message": "행사 제목은 필수입니다"
        }
    ],
    "timestamp": "2025-02-11T14:30:00",
    "path": "/api/v1/events"
}
```
- 클래스 단위 검증(`@ValidDateRange` 등) 위반도 `fieldErrors` 에 담는다. 이때 `field` 는 요청 객체 이름(`eventCreateRequest`), `rejectedValue` 는 null (2026-12-05 전에는 빠져서 거절 사유가 응답에 없었다)
- 값의 형식이 틀리면 `fieldErrors[].message` 는 "값의 형식이 올바르지 않습니다" 다. 스프링의 메시지에는 서버의 클래스 이름이 들어 있어 그대로 내보내지 않는다 (2027-01-02~)
- 오류 본문은 요청의 `Accept` 와 상관없이 늘 `application/json` 이다 (2026-12-27~). 그림이나 SSE 를 받겠다고 한 요청도 같다. 오류 응답은 `GlobalExceptionHandler.jsonError` 로 만든다
- 로그와 Discord 알림에 적는 주소에서는 대문자나 숫자가 든 20자 이상의 값(초대 번호, 사진의 해시, 푸시 토큰)을 `***` 로 바꾼다. 응답의 `path` 는 보낸 주소 그대로다. API 이름은 소문자와 `-` 로만 지어 길어도 남는다

### ErrorCode 매핑

| ErrorCode | HTTP Status | 메시지 | 트리거 |
|-----------|------------|--------|-------|
| INTERNAL_SERVER_ERROR | 500 | 서버 내부 오류 | Exception (+ Discord 알림) |
| INVALID_REQUEST | 400 | 잘못된 요청 | IllegalArgumentException, 빠뜨린 파라미터·파트, 읽을 수 없는 본문, 스프링이 4xx 로 정한 그 밖의 예외 |
| UNAUTHORIZED | 401 | 인증 필요 | AuthenticationException |
| LOGIN_EXPIRED | 401 | "로그인이 끝났어요. 다시 로그인해 주세요." | ApiException (v2 로그인의 만료·잘못된 ID 토큰) |
| DEVICE_SIGNED_OUT | 401 | "이 기기는 로그아웃되었어요. 다시 로그인해 주세요." | ApiException, 로그아웃한 기기의 토큰 |
| FORBIDDEN | 403 | 접근 권한 없음 | AccessDeniedException |
| NOT_FOUND | 404 | 리소스 없음 | EntityNotFoundException |
| METHOD_NOT_ALLOWED | 405 | 지원하지 않는 HTTP 메서드 | HttpRequestMethodNotSupportedException |
| NOT_ACCEPTABLE | 406 | `Accept` 의 형식으로 줄 수 없음 | HttpMediaTypeNotAcceptableException |
| PAYLOAD_TOO_LARGE | 413 | 본문이 주소마다 정한 크기를 넘음. 따로 정하지 않은 주소는 1MB (파일을 올리는 multipart 는 `spring.servlet.multipart`) | `RequestBodyLimitConfig`, MaxUploadSizeExceededException |
| UNSUPPORTED_MEDIA_TYPE | 415 | 보낸 `Content-Type` 을 받지 않음 | HttpMediaTypeNotSupportedException |
| CONFLICT | 409 | 리소스 충돌 | IllegalStateException, EntityExistsException |
| DIARY_ALREADY_ON · DIARY_VAULT_CHANGED · DIARY_LOCKED · DIARY_KEYS_CHANGED | 409 | 위 "잠근 일지" | ApiException |
| VALIDATION_FAILED | 400 | 검증 실패 | MethodArgumentNotValidException, BindException, HandlerMethodValidationException (파라미터에 바로 붙인 검증. 첫 사유가 `message`) |
| DATA_INTEGRITY_VIOLATION | 409 | 제약 조건 위반 | DataIntegrityViolationException |
| TOO_MANY_ATTEMPTS | 429 | "여러 번 틀려서 잠시 쉬어요…" (+ `Retry-After`) | ApiException, 짧은 번호나 이름을 잇따라 틀림 (`CodeAttemptLimiter`), 구독을 10분에 20번 넘게 등록함, 행사 제보를 너무 많이 보냄 (`EventSubmissionLimiter`) |
| PLUS_LINKED_TO_OTHER | 409 | "다른 듀잇 계정에서 쓰고 있는 구독이에요." | ApiException, 구독 등록 |
| PLUS_STORE_UNAVAILABLE | 503 | "스토어에 구독을 확인하지 못했어요…" | ApiException, 구독 등록 (Discord 알림 없음) |
| FEATURE_NOT_READY | 503 | "아직 준비하고 있어요…" | ApiException, 서버에 그 기능의 키가 아직 없음 (Discord 알림 없음) |
| ASSISTANT_UNAVAILABLE · ASSISTANT_PAUSED · ASSISTANT_OVERLOADED | 503 | "앗.. 지금은 요청을 처리할 수 없어요…" 등 사용자에게 그대로 보일 문구 (+ `Retry-After`) | AssistantException (Discord 알림 없음) |
| ASSISTANT_DAILY_LIMIT | 429 | 오늘 대화를 모두 씀 | AssistantException |
| ASSISTANT_BUSY | 409 | 앞 질문에 답하는 중 | AssistantException |

---

## Swagger (OpenAPI) 규칙

### Controller
```kotlin
@Tag(name = "Event", description = "행사 관련 API")   // 클래스에
@Operation(summary = "행사 생성", description = "...")  // 메서드에
@RequireAuth                                           // 인증 필요 시
```

### Request DTO
```kotlin
@field:Schema(description = "행사 제목", example = "2025 AI 컨퍼런스")
```

### Pagination Param
```kotlin
@get:Parameter(description = "페이지 크기 (1~100)")
@get:Schema(minimum = "1", maximum = "100", defaultValue = "10")
```

### 현재 미흡한 부분
- 대부분의 Response DTO에 `@Schema` 어노테이션 누락
- 일부 Request DTO에 `@Schema` 누락 (AdminLoginRequest, UpdateNicknameRequest 등)
- `rules/anti-patterns.md` 참조

### 행사 목록 날짜 범위
- `GET /api/v2/events`의 `eventDateFrom`, `eventDateTo`, `recruitmentDateFrom`, `recruitmentDateTo`는 선택 날짜(`yyyy-MM-dd`)이며 양 끝 날짜를 포함한다. 각 범위는 한쪽만 지정할 수 있고 역순은 400이다.
- 행사 기간은 시작부터 종료까지이며 종료가 없으면 시작 시각을 쓴다. 모집 기간은 시작이 없으면 시작 제한이 없고, 마감이 없으면 행사 시작 시각을 마감으로 포함한다. 시작과 마감이 모두 없어도 이 규칙을 적용한다. 이 조회 규칙은 행사 상태 판정과 별개다.

### 행사 기간이 없는 행사 (2026-12-05~)
- 생성/수정 요청의 `startAt` 은 선택이다. 비우면 `recruitmentEndAt` 필수, `endAt` 은 넣을 수 없다 (400, `fieldErrors` 에 사유)
- 응답(v1·v2)의 `startAt` 은 null 이 될 수 있다. 앱은 출시 버전(1.6.0)부터 null 을 처리한다. 웹(duty-it-web)은 zod 스키마·더보기 응답 검사가 `startAt` 을 문자열로 요구하므로 웹을 먼저 고쳐 배포해야 한다
- v2 목록: START_DATE 정렬과 `eventDateFrom/To` 필터는 이런 행사를 뺀다 (RECRUITMENT_DEADLINE 정렬이 마감 없는 행사를 빼는 것과 같은 규칙). 최신순·조회수순·모집 마감순·`recruitmentDateFrom/To` 에는 나온다
- `GET /api/v1/events/calendar`: 모집 기간이 그 달과 겹치면 나온다 (아래 "달력"). 정렬은 COALESCE(행사 시작, 모집 시작, 모집 마감) 순 (앱 캘린더가 이런 행사를 모집 기간으로 그린다)
- v1 목록(`GET /api/v1/events`)은 이런 행사의 행사일을 모집 마감으로 보고, 시작일 정렬에서는 맨 뒤로 보낸다
- 행사 시작 알림(EVENT_START)은 보내지 않는다. 모집 시작·마감은 다른 행사처럼 알린다 (아래 "마감 알림"). 이런 행사는 모집 마감 시각에 종료로 바뀌는데, 날짜만 아는 마감(0시)은 마감 날이 되자마자 종료가 되므로 그날 하루는 모집 중으로 보고 알린다

### 행사 유형 (2026-12-20~)
- 유형은 `event_types` 테이블이다 (V18 표와 기본 유형, V19 행사 외래키, V20 구독 외래키·`legacy_match`. 그 전에는 enum). `GET /api/v1/event-types` (공개) 가 보여 줄 순서대로 `{ code, name, description, displayOrder }` 배열을 준다. 앱·웹·서퍼가 받아 저장해 두고 이름을 보여 준다
  - `ETag`(목록 내용의 SHA-256 앞 32자) + `Cache-Control: max-age=300, public, stale-while-revalidate=86400`. `If-None-Match` 가 맞으면 본문 없이 304 (Spring `HttpEntityMethodProcessor`)
- 관리: `api/v1/admin/event-types` (`@RequireAdmin(allowApiKey = true)`). GET(행사 수·구독 수·`deletable`), POST(201, 기타 바로 앞에 추가), PATCH `{code}`(이름·설명·legacyCode), PUT `order`(모든 코드를 순서대로, 목록이 바뀌었으면 409), DELETE `{code}`(204)
  - 코드: `^[A-Z][A-Z0-9_]{1,29}$`, 만든 뒤 바꾸지 않는다. 코드가 겹치면 409
  - 이름·설명(`EventTypeTexts`): 보이지 않는 문자(폭 없는 공백 등)를 빼고 공백을 한 칸으로 줄여 저장한다. 이름은 NFKC 로 펴서(전각 → 반각) 30자 안이어야 한다. 이름은 공백·대소문자·악센트를 무시하고 겹치면 409 ("세미나 실습" = "세미나실습"). DB 유니크 키(`uk_event_types_name`)에 걸려도 같은 409 메시지
  - 순서 변경: 같은 코드가 두 번 있으면 400, 지금 목록과 코드가 다르면 409
  - 삭제: 그 유형의 행사가 하나라도 있으면(승인 대기 포함) 409, 기타는 409, 다른 유형이 이 유형을 대체 유형(legacyCode)으로 쓰면 409. 그 유형 구독은 함께 지운다. DB 외래키(`fk_events_event_type`·`fk_subscriptions_event_type`)도 막는다. 기본 유형도 행사가 없으면 지울 수 있다: 그 뒤 옛 앱이 그 유형으로 제보하면 기타가 되고, 옛 앱의 그 유형 구독은 400 이다 (관리 화면이 지우기 전에 알린다)
  - 바꾸는 요청은 유형 행 전체를 `FOR UPDATE` 로 잠그고 한 줄로 처리한다. 순서는 10, 20, 30 … 으로 다시 매긴다
- `legacyCode`: 유형 11개가 박혀 있는 옛 앱에 이 유형 대신 보낼 기본 유형 (`LegacyEventType`). 기본 유형은 자기 자신으로 고정(바꾸면 400), 새 유형은 정하지 않으면 ETC. 기본 유형이 아닌 값은 400, 지워진 기본 유형은 409 (legacy_code 는 늘 있는 유형을 가리킨다)
- 응답(행사 v1·v2, 알람의 행사, 봉사 상세의 행사): `eventType` = 옛 앱용 기본 유형(늘 11개 중 하나, Deprecated), `eventTypeCode` = 실제 코드, `eventTypeName` = 이름. 옛 앱(1.1.3~)은 모르는 유형을 기타로 보이므로 `eventType` 에 새 코드를 넣지 않는다
- 요청: 행사 생성·수정은 `eventTypeCode` 가 있으면 그것, 없으면 옛 `eventType`. 없는 코드는 400 (`없는 행사 유형입니다: X`). 둘 다 없으면 400
  - 옛 앱이 지워진 기본 유형을 보내면 기타로 받는다 (제보가 막히지 않게)
  - 수정: 지금 유형이 관리자가 추가한 유형이면 옛 `eventType` 의 기본 유형 값으로는 바꾸지 않는다. 옛 클라이언트는 새 유형을 나타낼 수 없어 받은 대체 유형(또는 대체 유형이 바뀌기 전 값)을 돌려보낼 뿐이다 (인턴십 행사가 옛 앱 수정 한 번으로 연수가 되지 않게). 이런 행사의 유형은 `eventTypeCode` 로 바꾼다. 지금 유형이 기본 유형이면 옛 값대로 바꾼다
- 필터: `typeCodes`(v2 목록)·`typeCode`(달력)는 정확히 그 유형. 옛 `types`·`type` 은 코드나 `legacyCode` 가 그 값인 유형까지 고른다 (옛 앱의 연수 필터에 연수로 보이는 인턴십이 나온다). 둘을 함께 보내면 합친다. 모르는 값은 건너뛰고, 고른 것이 하나도 없으면 빈 목록(400 아님)
  - v2 목록 캐시 키는 해석한 코드 목록이다 (`types=TRAINING` 과 `typeCodes=INTERNSHIP,TRAINING` 이 같은 키). 거르지 않으면 `*` 라 어떤 코드(`ALL` 포함)와도 겹치지 않는다
- 구독(EVENT_TYPE): `eventTypeCode`(없으면 옛 `eventType`)가 있는 유형이어야 한다. 응답은 `eventType`(옛 앱용)·`eventTypeCode`·`eventTypeName`
  - 알림: 새 클라이언트가 `eventTypeCode` 로 만든 구독(`legacy_match=0`)은 정확히 그 유형의 새 행사에만 울린다. 옛 앱이 `eventType` 으로 만든 구독과 V20 전의 구독(`legacy_match=1`)은 대체 유형이 그 유형인 새 유형의 행사에도 울린다: 옛 앱에는 그 행사가 그 유형으로 보이기 때문이다 (연수 구독 → 인턴십 행사 알림, 알림 사유 이름은 "연수")
- 서버 안에서는 `EventTypeCatalog` 가 목록을 메모리에 둔다: TTL 30초가 지나면 직전 목록을 주며 뒤에서 다시 읽고, 이 서버에서 바꾸면 커밋 뒤 버린다. 다른 요청이 새 목록을 읽는 중이면 2초까지 기다려 그 목록을 받는다 (관리 API 응답은 DB 를 바로 읽어 바꾼 값이 곧바로 보이고, 공개 목록은 클라이언트 캐시 5분 안에 따라온다). 목록에 없는 코드를 만나면 1초에 한 번까지 바로 다시 읽는다 (blue-green 상대 서버가 방금 만든 유형). 처음 읽기는 5초까지만 기다리고 실패한다 (요청이 커넥션을 쥔 채 끝없이 줄 서지 않게)
  - 이름·legacyCode 를 바꾸면 행사 캐시(`EventCacheEvictService.evictAll`)를 커밋 뒤 비우고, 35초(목록 TTL + 5초) 뒤 한 번 더 비운다: 바꾸기 전 목록으로 만든 응답이 비운 직후 캐시에 다시 들어가는 경합과 상대 서버의 낡은 목록을 지운다
- blue-green: 새 유형 추가와 기본 유형 삭제는 이전 서버(enum 매핑)가 내려간 뒤에 한다. `deploy.sh` 는 트래픽을 넘긴 직후 이전 환경을 내리므로 배포가 끝나면 된다
- 이전 이미지(V18 전)로 되돌릴 때: 새 유형을 가리키는 행이 있으면 이전 이미지의 enum 변환이 실패한다. `scripts/sql/rollback_dynamic_event_types.sql` 이 지워진 기본 유형을 다시 넣고, 새 유형 행사를 대체 유형으로 바꾸고, 새 유형 구독을 빼 둔다(원래 값은 `event_type_rollback_*` 표에 남기고 남긴 행만 바꾼다. 끝의 두 확인 값이 0 이어야 전환한다). 여러 번 돌려도 되므로 전환 전에 한 번, 전환 직후에 한 번 더 돌린다 (배포 스크립트는 이전 이미지가 뜰 때까지 새 이미지로 요청을 받는다). 새 이미지로 다시 올린 뒤 `restore_dynamic_event_types.sql` 로 되돌리고(다시 넣은 기본 유형은 행사·구독이 없고 다른 유형의 대체 유형도 아닐 때만 지운다. 끝의 확인 쿼리가 되돌리지 못한 행을 보여 준다), 확인한 뒤 `cleanup_dynamic_event_types_rollback.sql` 로 남긴 표를 지운다. 세 스크립트는 `EventTypesMigrationTest` 가 MySQL 의 마지막 마이그레이션 스키마에서 돌려 본다 (구독 컬럼이 바뀌면 스크립트의 컬럼 목록도 고친다)
- 마이그레이션 실패: V19·V20 은 `lock_wait_timeout=10` 으로 표 잠금을 10초까지만 기다린다 (이전 서버의 긴 트랜잭션 뒤에 행사 조회가 줄 서지 않게). 실패하면 새 컨테이너가 뜨지 않고 이전 서버가 그대로 서비스한다. ALTER 한 문장은 실패해도 바뀐 것이 없으니 `flyway_schema_history` 의 실패 기록을 지우고(flyway repair) 다시 배포한다

### 달력 (행사·채용공고)
- `GET /api/v1/events/calendar?year&month[&type][&bookmarked]`, `GET /api/v1/job-postings/calendar?year&month[&bookmarked]`. 한 달 치를 페이지네이션 없이 배열로 준다
- `bookmarked` 기본값: 행사는 `true`(예전 북마크 전용 달력과 호환, 스토어 앱은 이 파라미터를 보내지 않는다), 공고는 `false`(목록 API 와 같음). `bookmarked=true` 는 로그인 필요 — 경로는 permitAll 이고 서비스가 `AuthenticationCredentialsNotFoundException` 으로 401 을 낸다. `false` 는 비로그인도 되고, 로그인하면 `isBookmarked` 를 채운다
- 행사: 행사 기간(시작~종료, 종료가 없으면 시작일 하루)이나 모집 기간이 그 달에 걸치면 포함한다. 달력의 모집 기간은 모집 시작~마감이고, 한쪽만 있으면 그 날 하루, 둘 다 없으면 없다. v2 목록 날짜 필터의 모집 기간 규칙(비어 있는 끝을 열어 둠)을 쓰지 않는 이유: 모집 시작일이 없는 행사가 지난 모든 달에 나타난다. 행사 기간이 없는 행사는 모집 기간으로만 걸린다. 승인 대기 제외. 정렬은 COALESCE(행사 시작, 모집 시작, 모집 마감), id
- 행사 조회·캐시: 그 달 승인된 행사 전체를 `event-calendar` 캐시에 달마다 하나 둔다 (TTL 5분, `EventCacheEvictService.evictAll` 이 비움). 유형 필터와 북마크 달력은 이 목록을 메모리에서 거르고, `isBookmarked` 는 `BookmarkedEventIdsCache` 로 덧입힌다. 두 캐시가 맞으면 DB 를 보지 않는다. 캐시 I/O 는 트랜잭션 밖에서 한다 (D-027, `CacheIoOutsideTransactionIntegrationTest`). SQL 은 주최·조회수까지 fetch join 한 1개(DISTINCT 없음)이고, 기간 겹침을 OR 로 묻기 때문에 인덱스로 좁혀지지 않아 events 를 전부 읽는다 (MySQL 8 실측: 1천 건 3ms, 5만 건 130ms)
- 공고 조회·캐시: 전체 달력은 `job-calendar` 캐시에 달마다 하나 둔다 (TTL 10분, `JobSyncService.syncAll` 이 끝나면 비움). `isBookmarked` 는 사용자의 공고 북마크 ID 를 `uq_job_bookmark_user_job` 인덱스만으로 읽어 덧입힌다. 공고 ID 수백 개를 IN 으로 넘기지 않는다. 북마크 달력은 우선 출처와 겹친 공고도 보여 줘서 전체 달력의 부분집합이 아니므로 캐시하지 않고, `job_bookmarks(user_id)` 에서 출발하는 조인으로 읽는다 (0.2ms). 전체 달력 SQL 은 `is_active=1` 인덱스로 활성 공고만 읽으므로 비활성 공고가 쌓여도 느려지지 않는다 (활성 1.4천 건 6ms)
- 공고: 등록일(`postedAt`)이나 마감일(`expiresAt`)이 그 달에 있으면 포함하고, 앱은 두 날짜에 각각 표시한다. 채용시까지·상시 공고는 등록일에만 나온다. 노출 조건은 목록과 같고(`JobPostingRepositoryImpl.listedConditions`), 목록과 달리 마감이 지난 공고를 빼지 않는다 — 달력은 지난 날짜도 그린다. 비활성(출처에서 내려간) 공고는 빠지므로 지난 달일수록 적게 나온다
- 공고 응답은 달력 전용 DTO `JobPostingCalendarResponse`(id, wantedTitle, corpNm, sourceType, receiptCloseDt, postedAt, expiresAt, isBookmarked). 본문 TEXT 컬럼을 읽지 않게 필요한 컬럼만 고른다. 상세는 `GET /api/v1/job-postings/{id}`

### 회사 (찾기·상세·북마크·새 공고 알림, 2026-12-12~)
- 새 공고 알림 푸시와 중복 구독 오류에서는 공고를 낸 곳을 "회사" 도 "병원" 도 아닌 "곳" 이라고 한다. 3분의 1이 넘게 요양원·복지시설처럼 병원이 아니고, "기관" 은 봉사 기관을 뜻한다. API 이름은 company 그대로 쓰고, AI 비서의 제안 문구는 아직 "병원" 이라고 한다
- `GET /api/v1/companies?keyword&page&size` (공개, `size` 1~50, 기본 20): `PageResponse<CompanySummaryResponse>`. `keyword` 가 없으면 진행 중 공고가 있는 회사를 공고 많은 순으로, 있으면 이름에 키워드가 들어간 회사(공백·대소문자 무시. 띄어쓰기 말고도 탭·줄바꿈·줄바꿈 없는 공백·전각 공백을 이름과 키워드 양쪽에서 똑같이 뺀다)를 이름 일치 → 이름이 키워드로 시작 → 공고 많은 순으로 준다. 지금 공고가 없는 회사도 검색되어 북마크·알림을 미리 걸 수 있다. 로그인하면 `isBookmarked` 를 채운다
- `GET /api/v1/companies/{companyId}` (공개): `CompanyDetailResponse` = 예전 `JobCompanyResponse` 필드 전부 + `activeJobPostingCount`, `bookmarkCount`(북마크한 사용자 수), `subscriptionId`(로그인 사용자의 JOB_COMPANY 구독 ID, 없으면 null)
- `GET /api/v1/companies/bookmarked` (인증): `List<CompanySummaryResponse>`, 최신 북마크 순. 예전 응답의 `id`·`corpNm`·`isBookmarked` 는 그대로다 (앱의 알림 조건 화면이 읽는다)
- `GET /api/v1/job-postings?companyId=` : 그 회사의 공고만. 나머지 필터·정렬·커서는 그대로
- "진행 중 공고" 수(`activeJobPostingCount`)는 채용 목록과 같은 노출 기준(`JobPostingListing`: 활성, 간호 직종, 우선 출처와 겹친 공고 숨김, 마감 전)으로 센다. 회사 화면의 공고 수와 `companyId` 로 거른 목록이 어긋나지 않게 하기 위해서다
- 채용공고 상세(`GET /api/v1/job-postings/{id}`)의 `company.isBookmarked` 는 로그인 사용자 기준으로 정확하다. 목록·알림에 임베딩된 `company.isBookmarked` 는 항상 false
- 채용공고 응답의 `applicationStartOn` = 접수를 시작하는 날 (모르면 null. 병원 채용 페이지 공고만 알 수 있다)
- 채용공고 응답의 `selectionSchedule` = 공고 글에서 읽은 서류 발표·면접·최종 발표 날짜. 상세에서만 준다. 읽은 날짜가 없으면 null 이고 대부분의 공고가 그렇다. 읽는 규칙은 `duty-space.md` "지원 일정"
- 채용공고 응답의 `checkedAt` = 공고가 아직 진행 중인 것을 마지막으로 확인한 때, 곧 그 출처를 마지막으로 빠짐없이 읽은 때(`job_sync_states.last_full_sync_at`). 상세에서만 준다 (목록·알림은 늘 null). 내려간 공고이거나 출처를 빠짐없이 읽은 적이 없으면 null
- 북마크는 `POST /api/v1/company-bookmarks/{companyId}` 토글. 새 공고 알림은 북마크와 따로 `POST /api/v1/subscriptions` (`JOB_COMPANY`) / `DELETE /api/v1/subscriptions/{id}`

### 구독 알림 (2026-12-12~)
- 키워드 매칭(`KeywordMatcher`): 대소문자·띄어쓰기·문장부호를 보지 않고(NFKC 정규화 후 글자·숫자만 비교), 띄어 쓴 단어가 모두 대상 필드 어딘가에 있으면 일치한다. 단어 하나는 필드 하나 안에서 찾는다. 대상 필드 — 채용: 제목·회사명·모집직종·근무지역·고용24 검색 키워드 (상세 본문 제외), 행사: 제목·주최명
- 키워드 구독 생성: 앞뒤 공백 제거·연속 공백 하나로 저장, 50자 초과·글자/숫자 없음은 400, 같은 단어 묶음("간호사 서울" = "서울 간호사")은 중복 400
- 한 사람이 만들 수 있는 구독은 종류를 합쳐 200개다 (`SubscriptionService.MAX_PER_USER`, 넘으면 409). 키워드와 봉사 구독은 새 글마다 전부 읽어 메모리에서 맞춰 본다
- 한 사용자에게 같은 행사·공고 알람은 한 건이다. 여러 구독에 걸리면 사유 하나를 고른다: 주최 > 키워드 > 유형, 회사 > 키워드. 이미 받은 대상은 사유가 달라도 다시 만들지 않는다
- 푸시는 사용자당 한 번: 채용 수집 한 번에 공고 여러 건이 걸리면 묶음 푸시 1건 (`type=subscription_digest`, `count`, `tab=job|event|all`). 본문의 대표 공고는 회사 구독으로 걸린 공고 중 최신(없으면 키워드로 걸린 공고 중 최신)이다. 한 건이면 그 알람의 푸시 (`type`=알람 종류 소문자, `eventId`|`jobPostingId`, `alarmId`, 바로 보낸 푸시만 `subscriptionId`)
- `alarmSettings.push` 가 true 가 아닌 사용자(false·null)는 알림함에만 쌓이고 푸시를 받지 않는다. null 을 꺼짐으로 보는 것은 북마크 알림(`BookmarkRepository` 의 `push = true`)과 앱 설정 화면이 그렇게 보여 주기 때문이다. 알림 설정 네 칸이 모두 비어 설정 자체가 null 인 예전 사용자(`User.allowsPush()`)도 꺼짐이고, `GET /api/v1/users/me` 는 이때 `alarmSettings` 의 네 값을 null 로 준다
- 조용한 시간 21:00~08:00 (`PushQuietHours`, 알람을 만들 때 기준): 알림함에만 쌓고 푸시는 미뤄 둔다 (`alarms.push_pending`). `SubscriptionDigestScheduler` 가 08:01 부터 20:51 까지 10분마다 미뤄 둔 알람을 사용자당 1건으로 보내고 표시를 지운다 (한 건이면 그 알람의 푸시. 아침 푸시에는 `subscriptionId` 가 없다). 구독 알람뿐 아니라 다시 열린 봉사, 바뀐 공고, 글 알람도 여기로 모이므로 여러 건일 때의 제목이 다르다: 구독 알람끼리면 `밤사이 새 맞춤 … N건`, 바뀐 공고끼리면 `밤사이 북마크한 공고 N건이 바뀌었어요`, 섞이면 `밤사이 알림 N건`(모두 채용공고면 `밤사이 채용공고 알림 N건`). 그 사이 읽은 알람, 푸시를 끈 사용자, 만든 지 24시간이 지난 알람은 보내지 않고 표시만 지운다. 테스트 프로필은 `push.quiet-hours.enabled=false`
- 알람 V2 응답의 `subscriptionLabel` = 알림을 울린 구독 대상 이름 (북마크 알람·이전 알람은 null). 앱이 알림 사유를 서버와 같은 기준으로 보여 준다

### 알림함 (`GET /api/v1/alarms`, `GET /api/v2/alarms`)
- 앱은 모르는 종류의 알람을 받으면 업데이트 안내를 띄운다. 그래서 이미 배포된 앱이 아는 종류만 `AlarmType.kt` 의 집합에 적어 두고 그 종류만 준다. 새 종류를 만들어도 이 집합에는 더하지 않는다
  - v1: 행사 알람 (`V1_INBOX_ALARM_TYPES`). v2 기본: 행사와 채용 구독 (`V2_INBOX_ALARM_TYPES`). v2 `includeVolunteer=true`: 봉사 알람도 (`V2_VOLUNTEER_INBOX_ALARM_TYPES`)
  - v2 `includeAll=true`: 앞으로 더할 종류까지 모두. 모르는 종류를 글로 보여 줄 수 있는 앱만 보낸다
- 봉사 화면이 생기기 전의 앱(v1 과 v2 기본 요청)은 행사의 모집 시작·마감 알람에 날짜와 상관없이 "내일 …" 이라고 적는다. 그래서 이 두 요청에는 마감 하루 전에 올린 `RECRUITMENT_END` 만 준다 (`AlarmRepository.findInbox` 의 `saysTomorrow`). 3일 전이나 당일 마감, 접수 시작은 푸시로만 가고, `includeVolunteer=true` 나 `includeAll=true` 로 물으면 모두 준다
- v2 응답의 `title`·`body` = 알림함에 그대로 보여 줄 글, `link` = 눌렀을 때 앱에서 열 곳. 있으면 `target` 이 있어도 이곳을 연다 (모두 null 가능)
  - 앱: 모르는 `type` 이면 `title`·`body` 를 그대로 보여 준다. `target` 은 `includeAll=true` 일 때만 null 일 수 있다
  - 서버: 새로 더하는 종류는 `title` 을 늘 채운다. 예전부터 있던 종류는 null 일 수 있고, 그때는 앱이 `type` 과 `target` 으로 문구를 만든다
- 올라온 때(`createdAt`, 같으면 `id`) 순이다. 다시 올린 알람(`Alarm.raiseAgain`)은 ID 가 그대로라 ID 순이면 옛 자리에 묻힌다

### 마감 알림 (2026-12-26~)
- 북마크한 행사·채용공고·봉사의 접수 시작과 마감, 지원한 곳의 발표와 면접을 한 가지 규칙으로 알린다 (`domain.deadline`). 언제 알릴지는 `DeadlineAlarmRules`, 누구의 어떤 북마크와 지원인지는 `DeadlineAlarmQueryRepository` 가 정하고, 회차 발송과 "다음에 올 알림" 이 이 둘을 함께 쓴다. 조건을 다른 곳에 따로 적으면 화면과 실제 알림이 어긋난다
- 설정 `GET`·`PUT /api/v1/deadline-alarms/settings`: `{daysBefore, hour, applicationStart, postingChanged}`. 저장한 적 없는 사용자는 기본값(3일 전·하루 전, 9시, 접수 시작과 공고 변경 켬)이다. PUT 은 네 값을 모두 받아 통째로 바꾼다. `daysBefore` 는 7·3·1·0 중 여러 개(비우면 마감 알림을 끈다), `hour` 는 9·12·20 중 하나이고, 다른 값은 400
- 받는 사람: 채용공고·봉사는 푸시와 북마크 알림을 켠 사용자. 행사는 행사 시작 알림과 같다 (북마크 알림을 껐어도 캘린더 알림을 켜고 캘린더에 담은 행사는 알린다. 기기를 등록한 사용자만)
- 마감: 고른 날마다 고른 시각에 알린다. 마감 시각이 0시면 날짜만 아는 것이라 그날 하루 종일로 보고, 당일 알림은 마감이 고른 시각과 같은 시이거나 더 이르면 보내지 않는다. 마감을 모르거나 채용시까지·상시인 공고, 내려간 공고, 승인 대기이거나 끝난 행사, 목록에 보이지 않는 봉사 카드는 빠진다
- 접수 시작: `hour` 와 상관없이 여는 날 아침 9시에 알린다. 연 뒤에 북마크했으면 알리지 않는다. 봉사 카드는 회차를 모은 것이라 처음 열릴 때만 알리고, 마감했다 다시 열린 카드는 봉사 알림이 따로 알린다
- 지원한 곳(`duty-space.md` "지원 일정"): `hour` 와 상관없이 서류 발표와 최종 발표는 그날 아침 9시, 면접은 전날 저녁 8시에 알린다. 지원했다고 적고 그 줄의 알림을 켜 둔 것만이고, 마감해서 내려간 공고도 알린다. 받는 사람은 푸시를 켠 사용자다 (북마크 알림을 꺼도 온다)
- 같은 공고를 여러 출처에서 북마크했으면 우선 출처 것으로 한 번만 알린다 (`duplicateOfId`. 봉사 카드와 이어진 DU-IT 행사는 행사 쪽). 출처마다 마감이 며칠 다를 수 있어 날짜가 달라도 한 공고로 본다
- 한 사용자에게 같은 공고의 같은 종류 알람은 한 행이고, 하루 전에는 3일 전에 만든 알람을 다시 올린다. 종류는 행사 `RECRUITMENT_END/START`, 채용공고 `JOB_RECRUITMENT_END/START`, 봉사 `VOLUNTEER_RECRUITMENT_END/START`, 지원한 곳 `JOB_DOCUMENT_RESULT`·`JOB_INTERVIEW`·`JOB_FINAL_RESULT`
- 회차는 하루 세 번(9·12·20시)이다. `DeadlineAlarmScheduler` 가 09:00 부터 20:55 까지 5분마다 돌며 오늘 지난 회차 중 `deadline_alarm_runs` 에 없는 것을 차례로 한다. 제시각에 서버가 꺼져 있었어도 켜지면 그날 안에 보내고, 21시부터는 하지 않는다
  - DB 임대 `deadline-alarm` 을 잡은 서버만 돈다. 사용자 500명씩 커밋하고, 실패한 묶음이 있으면 나머지를 보낸 뒤 회차를 끝낸 것으로 적지 않는다. 다음 실행은 오늘 이미 올린 알람을 건너뛰고 남은 사람에게만 보낸다. 실패는 회차마다 한 번 Discord 로 알린다 (`DEADLINE_ALARM_ERROR`)
- 다음에 올 알림 `GET /api/v1/deadline-alarms/upcoming?size`(1~20, 기본 5): 가까운 것부터 `[{at, kind, title, body, target: {targetType, id}}]`. `kind` 는 `DEADLINE`, `APPLICATION_START`, 지원한 곳이면 `DOCUMENT_RESULT`·`INTERVIEW`·`FINAL_RESULT`, `title` 은 기관이나 행사 이름, `body` 는 `채용 마감 3일 전` 같은 짧은 설명
- 공고가 바뀔 때(`PostingChangeNotificationService`): 채용공고의 마감이나 지원 자격(무엇을 바뀐 것으로 보는지는 entities "JobPosting 상세 저장 규칙"의 "바뀐 공고"), 승인된 행사의 모집 마감 날짜가 바뀌면 바로 알린다 (`JOB_CHANGED`·`EVENT_CHANGED`). 조용한 시간이면 아침으로 미루고, `postingChanged` 를 끈 사람에게는 보내지 않는다
  - 무엇이 바뀌었는지는 `title`·`body` 에 남긴다. 또 바뀌면 같은 알람을 새 글로 다시 올린다
  - 행사는 시각만 바뀐 것, 마감일이 새로 생기거나 없어진 것, 이미 지난 날로 바뀐 것을 알리지 않는다. 봉사 카드는 회차에 따라 마감일이 자주 움직여 알리지 않는다
- 북마크한 공고의 푸시는 한 회차에 사용자당 한 건이다. 알림이 하나면 `type`(알람 종류 소문자)·대상 ID·`alarmId`, 여럿이면 구독 알림과 같은 묶음(`type=subscription_digest`, `count`, `tab`)이고 가장 급한 것이 대표다
- 지원한 곳의 푸시는 묶지 않고 곳마다 한 건이다. `link` 는 `/job-applications/{공고 ID}`. 수험번호는 폰에만 있으므로 **폰이 글 뒤에 `· 수험번호 …` 를 붙여 띄운다** (`SubscriptionPush.completedByApp`, `FCMService.sendAlarmsToComplete`)
  - iOS: `mutable-content` 가 켜진 알림이다. 알림 확장이 글을 고치고, 고치지 못하면 보낸 글이 그대로 뜬다
  - 안드로이드: `notification` 없이 `data` 만 간다. 앱이 `data.title`·`data.body` 로 **직접 띄우지 않으면 아무것도 보이지 않는다**. 그래서 기기별 로그인(`POST /api/v2/auth/social`)을 한 기기에만 이렇게 보내고, 배포된 앱에는 보통 알림으로 보낸다. 기기별로 로그인하는 앱은 이 처리를 함께 넣어야 한다
  - 새벽에 답이 없다고 알리는 푸시, 태블릿을 울리는 푸시, 같이 일어나는 사람이 깨우는 푸시도 이렇게 간다 (`wake.md` "알림")
- 시간에 민감한 푸시(`SubscriptionPush.timeSensitiveFor`): 정한 시간 안에 닿지 못하면 버린다. iOS 는 `interruption-level: time-sensitive` 라 방해 금지 중에도 뜬다 (앱에 그 권한이 있어야 한다). 새벽에 바로 알아야 하는 알람에만 쓴다
- 글 알람: 행사·공고·봉사를 가리키지 않는 알림은 `MessageAlarmService.send(messages, urgent)` 로 보낸다. 부르는 쪽 트랜잭션과 함께 커밋되고 푸시는 커밋 뒤에 나간다. 푸시를 끈 사용자는 알림함에만 남고, 조용한 시간이면 아침으로 미룬다 (`urgent` 는 바로 보낸다). 푸시 데이터는 `type`·`link`·`alarmId` + 받은 `data` 인데, 아침으로 미룬 푸시에는 `data` 가 없으므로 화면을 여는 데 필요한 값은 `link` 에 담는다
- 이전 이미지(V26 전)로 되돌릴 때: 이전 서버는 새 종류의 알람을 읽지 못해 그런 알람을 받은 사용자의 알림함이 열리지 않는다. 전환하기 전에 한 번, 전환 직후에 한 번 더 지운다: `DELETE FROM alarms WHERE type IN ('JOB_RECRUITMENT_END', 'JOB_RECRUITMENT_START', 'JOB_CHANGED', 'EVENT_CHANGED', 'FRIEND_REQUEST', 'FRIEND_ADDED', 'MEETUP_INVITED', 'MEETUP_SETTLED', 'MEETUP_CANCELLED', 'MEETUP_ANSWERED', 'USER_REPORT_RESULT', 'WARD_JOIN_REQUEST', 'WARD_JOINED', 'WARD_ROSTER', 'WARD_OWNER', 'JOB_DOCUMENT_RESULT', 'JOB_INTERVIEW', 'JOB_FINAL_RESULT', 'JOB_APPLICATION_CHANGED', 'WAKE_HELP_REQUEST', 'WAKE_HELP_ACCEPTED', 'WAKE_HELP_ENDED', 'WAKE_NO_ANSWER', 'WAKE_ANSWERED', 'WAKE_ALARM_UNCONFIRMED')`. 새 종류를 더하면 여기에도 더한다

### 채용공고 목록 위치 조건
- `GET /api/v1/job-postings` 의 선택 파라미터: `latitude`·`longitude`(기준 위치, 함께 보냄), `radiusKm`(0.1~100, 기준 위치 필요), `field=DISTANCE`(가까운 순, 기준 위치 필요). 위경도는 한국 범위(위도 32.0~39.5, 경도 123.5~132.5) 밖이면 400. 개수 API 도 같은 위치 조건을 받고, 로그인한 사용자면 목록과 같은 목적(`JOB_POSTING_SEARCH`)으로 이용사실을 남긴다
- 기준 위치를 주면 좌표를 찾은 공고만 나온다. 위치 조건이 없으면 SQL 은 이전과 같고 응답의 `distanceKm` 은 `null` 이다
- 좌표 자료의 표시 제한 때문에 응답에 좌표를 담지 않는다. 기준 위치는 100m 격자에 맞추고, 거리·정렬·커서·반경은 100m 구간으로 다룬다 (`distanceKm` 은 0.1km 단위 내림, 반경 안 = 표시 거리 < `radiusKm`)
- 지도 영역 검색·마커 표시는 하지 않는다 (좌표 표시 금지, 추후 과제)
- 로그인한 상태로 위치 조건을 쓰면 컨트롤러가 검색 전에 `LocationUsageService.recordCurrentUser` 로 이용사실을 남긴다 (위치정보법). 로그인하지 않은 요청은 특정 개인을 알 수 없어 남기지 않는다
- `DISTANCE` 정렬은 같은 100m 구간 안에서 ID 최신순이다. 커서에는 구간과 ID 가 들어 있다
### 봉사 피드 (2026-12-20~)
- 봉사는 행사 경로가 아니라 따로 모은다: `api/v1/volunteers`(공개), `api/v1/volunteer-bookmarks`(인증), `api/v1/admin/volunteers`(`@RequireAdmin(allowApiKey = true)`, 서퍼 API 키 가능)
- `GET /api/v1/volunteers` : `CursorPageResponse<VolunteerSummaryResponse>`. 정렬 `DEADLINE`(기본, 마감 임박순)·`LATEST`(최근 올라온 순)·`DISTANCE`(`latitude`·`longitude` 필수, `radiusKm` 1~100 기본 20). 커서는 정렬마다 다르다 (정렬을 바꾸면 처음부터, 다른 정렬의 커서는 400)
  - 필터: `categories`(기본 NURSING·MEDICAL_SITE·HEALTH_CAMPAIGN), `eligibility`(ALL·NURSING_STUDENT·NURSE — 내 자격으로 지원할 수 없는 봉사를 뺀다), `regions`, `sigungu`(regions 를 하나만 골랐을 때), `dates`(활동일, 31개까지), `weekdays`, `timeSlots`, `online`, `keyword`(2~50자, 제목·기관), `organizationId`, `includeUpcoming`(기본 true)
  - 청소년만 받는 봉사, 관리자가 숨긴 카드는 나오지 않는다. 로그인하면 `isBookmarked`
  - 요일·시간대는 아는 회차만 합친 값이다. 모르는 카드(null)는 요일·시간대 필터에 나오지 않는다
- `GET /api/v1/volunteers/{programId}` : 카드 + 본문·자격 요건·회차 목록(지난 회차 포함, 신청 링크 `applyUrl`)·AI 정리·DU-IT 행사(`event`, `EventResponse`). 숨긴 카드 404. 마감한 카드는 볼 수 있다
- `GET /api/v1/volunteers/organizations?keyword&size` : 기관 검색 (키워드 없으면 모집 중 카드가 많은 순). `GET .../organizations/{id}` : 기관 + 카드(최대 50) + 로그인 사용자의 `VOLUNTEER_ORGANIZATION` 구독 ID
- 북마크 `POST /api/v1/volunteer-bookmarks/{programId}` 토글 → `{programId, isBookmarked}`. `GET /api/v1/volunteer-bookmarks?cursor&size` 최근 북마크 순
- 구독: `POST /api/v1/subscriptions` 에 `VOLUNTEER_KEYWORD`(keyword)·`VOLUNTEER_ORGANIZATION`(volunteerOrganizationId)·`VOLUNTEER_REGION`(region, sigungu 선택) + `eligibility`(기본 ALL). 같은 지역(시군구까지)·같은 기관은 중복 400
- **옛 앱 호환**: 앱은 모르는 구독 type·알람 대상을 만나면 목록 전체를 버리거나 빈 칸을 그린다. 그래서 봉사 구독은 `GET /api/v1/subscriptions?includeVolunteer=true`(또는 type 지정)일 때만, 봉사 알람은 `GET /api/v2/alarms?includeVolunteer=true`(또는 `includeAll=true`)일 때만 준다. 알람 대상은 `targetType=VOLUNTEER_PROGRAM`, `volunteerProgram`(카드 요약)
- 봉사 알림: 새로 열린 카드를 구독자에게 사용자당 카드마다 한 건 (사유 기관 > 키워드 > 지역, 구독의 eligibility 로 자격이 맞는 것만). 지역 구독은 간호·의료 현장만. DU-IT 행사로 이미 알림을 받은 사람은 건너뛴다. 북마크한 카드가 마감했다 다시 열리면 알린다 (푸시·북마크 알림을 켠 사람). 모집 시작과 마감은 "마감 알림" 이 맡는다. 푸시 데이터 `volunteerProgramId`(+ DU-IT 행사면 `eventId`), 묶음 푸시 `tab=volunteer`
- 서퍼 AI 정리: `GET /api/v1/admin/volunteers/enrichments/pending?promptVersion&limit` → 같은 본문(`contentKey`)은 한 번만. `PUT /api/v1/admin/volunteers/enrichments` 로 결과를 넣으면 그 본문을 쓰는 카드의 요약·자격 칩이 바뀐다. 지금 공고에 없는 contentKey 는 저장하지 않고 돌려준다
- 서퍼 중복 확인: `GET /api/v1/admin/volunteers/matches?url|title&hostName` — 1365·VMS 공고 링크나 제목으로 피드의 카드를 찾는다. 있어도 행사는 올려도 된다 (다음 수집이 같은 카드에 묶는다)
- 운영: `GET .../sync-status`(작업별 마지막 실행·오류, 오늘 API 사용량, 출처별 공고 수), `POST .../sync/{task}`(뒤에서 실행, 202), `PATCH .../programs/{id}/hidden`, `PATCH .../programs/{id}/category`(null 이면 고정 해제), `POST .../programs/{id}/merge`, `POST .../postings/{id}/detach`

### AI 비서 (2026-12-20~)
- 상세 계약(SSE 이벤트·위젯·버튼·화면 문맥·오류 코드)은 `rules/assistant.md`
- `POST /api/v1/assistant/messages` 와 `GET .../turns/{turnId}/stream` 은 `text/event-stream`. **받을 수 없어도 200** 이고 `error` 이벤트 하나(`{code, message, retryAfterSeconds}`)로 알린다 — 앱은 `message` 를 그대로 보여 준다. 응답 헤더 `Cache-Control: no-cache`, `X-Accel-Buffering: no`
- SSE 의 비동기 디스패치는 `SecurityConfig` 에서 `DispatcherType.ASYNC` 를 열어 둔다 (인증은 첫 요청에서 끝났다). 앱이 끊었거나 정해 둔 시간이 지나 닫힌 연결은 오류가 아니다 (`GlobalExceptionHandler.handleClosedStream`, 응답도 알림도 없다)
- 같은 `clientMessageId` 로 다시 보내면 새로 묻지 않고 그 차례에 붙는다. 남의 차례·기억·버튼은 모두 404 (있는지도 알려 주지 않는다)
- 버튼 실행 `POST /api/v1/assistant/actions/{actionId}` 는 한 번만 성공한다 (`alreadyHandled`). `resendQuestion: true` 면 그 차례의 질문을 같은 `clientMessageId` 로 다시 보내 답을 잇는다
- 대화 지우기 `DELETE /api/v1/assistant/messages`(204, 답하는 중이면 409), 근무표 읽기 `PUT /api/v1/assistant/duty-access` `{allowed}`(204, 지금 값은 `status` 의 `dutyAccess`)
- 위젯 입력 `PUT /api/v1/assistant/turns/{turnId}/widgets/{widgetId}/inputs` 는 위젯 하나의 값을 통째로 바꾸고 `{turnId, widgetId, revision, updatedAt}` 를 돌려준다 (200). 같은 값이면 revision 그대로
- 실시간 알림 `GET /api/v1/assistant/events` 는 `text/event-stream` (`hello` → `turn`·`widget_inputs`·`history_changed`, 15초 ping, 30분 뒤 닫힘). 헤더는 위 SSE 와 같다
- 관리자: `GET /api/v1/admin/assistant/usage?from&to`(최대 92일), `PUT /api/v1/admin/assistant/control` `{paused, pauseMessage, clearProviderBlock}` — 멈추면 사용자에게 `pauseMessage` 가 보인다
