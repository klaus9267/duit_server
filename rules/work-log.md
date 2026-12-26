# Work Log

> 프로젝트 작업 일지. 코드만 봐서는 알 수 없는 맥락을 기록한다.

---

## 현재 상태 스냅샷

> 매 작업 후 갱신. 새 세션 시작 시 이 섹션만 읽으면 전체 파악 가능.

 **마지막 작업일**: 2026-12-27
 **진행 중인 작업**: 근무 공간 서버 (규칙과 앱과의 약속은 `rules/duty-space.md`). 기기별 로그인(V25), 마감 알림(V26), 기기끼리 맞추기와 근무표·공휴일(V27~V29), 꾸민 달력과 알람 설정(V30)까지 했다. 다음은 친구. 아래 2026-12-27 항목. 그 전: 채용 공고를 낸 곳을 사용자에게 "회사"라고 부르지 않기(마이그레이션·env 없음). 아래 2026-12-26 항목. 그 전: 같은 말이 길게 되풀이된 공고 글에서 정규식이 스택을 넘기던 문제(마이그레이션·env 없음). 아래 2026-12-25 항목. 그 전: 이메일 저장 중단(마이그레이션·env 없음, 예전에 저장한 값은 그대로 있음). 아래 2026-12-25 항목. 그 전: 구독·북마크가 있는 회원의 탈퇴가 409 로 실패하던 문제(마이그레이션·env 없음). 아래 2026-12-25 항목. 그 전: 병원 공고의 등록일이 추정값인지 알려 주는 `postedAtEstimated`(Linear P-21, V24, env 없음. 서퍼 쪽 변경과 순서 상관없이 배포해도 된다). 아래 2026-12-24 항목. 그 전: 채용공고를 기관 종류·경력·근무로 거르는 조건(Linear P-24, V23, env 없음). 아래 2026-12-24 항목. 배포하면 첫 동기화가 시작될 때 진행 중인 공고의 특징을 채운다. 그 전: 조건에 맞는 채용공고 개수 API `GET /api/v1/job-postings/count`(Linear P-23, 마이그레이션·env 없음). 아래 2026-12-24 항목. 그 전: 채용 파트타임 필터에 고용24 시간선택제 포함(Linear P-22). 그 전: 채용 지역 필터의 전남광주통합특별시 코드(12xxx) 처리. 그 전: AI 비서 위젯 입력·실시간 알림(V22, 브랜치 `claude/assistant-live-sync`) — 퀴즈 답·입력칸 값을 위젯마다 저장해 다른 기기에 바로 알리고, 다음 질문 앞에 `[위젯 입력]` 으로 붙인다. 아래 2026-12-22 항목. 그 전: AI 비서 서버(`domain.assistant`, V21)를 2026-12-22 01:43 KST 운영에 켠 채로 배포했다(#229 → #230). 운영 `.env` 에 키·솔트·`ASSISTANT_ENABLED=true` 를 먼저 넣고 CD 한 번으로 올렸다. 자세한 것은 아래 2026-12-20 AI 비서 항목의 "운영 배포". 다음: 앱·웹 화면(SSE·위젯 렌더러, `rules/assistant.md` 의 클라이언트 계약), 첫 주 비용 확인(관리자 `GET usage`). 그 전: 행사 유형 테이블(V18~V20)은 2026-12-20 09:27 KST 운영 배포를 마쳤다(#220). 서퍼가 11:31 에 인턴십·수련 유형을 만들고 진행 중 행사 34건의 유형을 고쳤다. 웹·앱 반영은 아래 2026-12-20 행사 유형 항목의 "운영 반영". 그 전: 소셜 로그인 방식 확인(Google·Apple 만, 가입한 방식과 같아야 함), 관리자 계정별 비밀번호 실패 한도(V17), 업로드 이미지 형식 확인, 모니터링 포트를 서버 안으로 — #213 으로 2026-12-20 04:29 KST main 에 바로 내보냄. 운영 모니터링 설정(포트·promtail)은 아래 2026-12-20 항목의 "운영 반영". 그 전: 채용공고 위치 검색(가까운 순·반경)은 2026-12-20 02:39 KST 운영 배포했다 (#196 → #202). 활성 공고 860건 중 837건이 좌표를 찾았다. 앱 작업은 Linear P-19 (앱 출시일부터 1개월 안에 위치기반서비스사업 신고), 추후 과제 P-17·P-18. 주소 API `RestClient` 주입 문제는 #206 으로 03:36 배포해 병원·잡알리오 수집이 돌아왔다. 봉사 피드(DU-IT 봉사 행사 + 1365 + VMS)는 운영 배포했다 (#204 03:17, 수집 실패 기록 처리·V16 #212 04:09). 서퍼 AI 정리(`duit-surfer-volunteer-enrichment`, 서퍼 `f63ca478`)도 04:16 부터 돈다. 다음: 앱(봉사 페이지)은 사용자가 만든다. 1365·VMS 운영 계정(트래픽 상향)은 배포 뒤 신청
 **블로커**: 없음
 **미수정 CRITICAL**: 1건 (배포된 비밀 노출 사고 후 실제 비밀 rotation / GHCR 정리 필요)
 **미수정 HIGH**: 5건 (CORS, 외부 API 타임아웃/재시도, JWT Refresh Token, Discord fire-and-forget)
 **브랜치**: dev
 **신규 의존성**: quickjs4j-core 0.2.0 (AI 비서 스크립트 샌드박스, QuickJS→WASM→JVM 바이트코드, 네이티브 없음). 이전: jsoup 1.24.1 (VMS 모집글 페이지 읽기)
 **신규 env**: AI 비서 `ASSISTANT_ENABLED`, `OPENGATEWAY_API_KEY`, `ASSISTANT_USER_ID_SALT` (+ 선택 `OPENGATEWAY_BASE_URL`, `ASSISTANT_MODEL`, `ASSISTANT_FALLBACK_MODELS`, `ASSISTANT_REASONING_EFFORT`, `ASSISTANT_DAILY_MESSAGES`, `ASSISTANT_NEW_USER_DAILY_MESSAGES`, `ASSISTANT_DAILY_COST_PER_USER_USD`, `ASSISTANT_GLOBAL_DAILY_COST_USD`, `ASSISTANT_GLOBAL_MONTHLY_COST_USD`). 이전: `V1365_SERVICE_KEY`, `VMS_SERVICE_KEY` (공공데이터포털 일반 인증키 Decoding. 비어 있으면 그 출처 수집을 건너뛴다. 지금은 개발 계정 키 하나를 둘 다에 쓴다). 이전: `JUSO_SEARCH_KEY`·`JUSO_COORD_KEY` (#196)
 **신규 마이그레이션**: V30 `private_images` 새 테이블, `sync_documents.image_hash` (NULL 허용). 이전: V27 `sync_states`·`sync_documents`, V28 `duty_types`·`duty_days`, V29 `holidays`(2025~2027년 65행). 모두 새 테이블. 이전: V26 마감 알림 (`deadline_alarm_settings`·`deadline_alarm_runs` 새 테이블, `job_postings.application_start_on` 과 `alarms.title`·`body`·`link` NULL 열). 이전: V25 `login_devices` 새 테이블, `user_device_tokens.login_device_id` (NULL 허용). 이전: V24 `job_postings.posted_at_estimated` (BIT NOT NULL DEFAULT 0). 이전: V23 `job_postings` 에 `facility_type`·`career_bits`·`shift_bits` (NULL 허용). 이전: V22 AI 비서 위젯 입력 (`assistant_widget_inputs` 새 테이블, `assistant_turns.widget_note` NULL 열). 이전: V21 AI 비서 (`assistant_*` 7개 새 테이블, 기존 테이블 변경 없음). 이전: V18 `event_types` (기본 유형 11개) + `events.event_type` ENUM→VARCHAR(30) NOT NULL·외래키, `subscriptions.event_type` 외래키. V17 `admin_login_failures` (관리자 비밀번호 실패). V16 봉사 수집 기록 되돌리기(첫 수집 장애분). V15 봉사 피드 (`volunteer_*` 7개, `scheduler_leases`, `external_api_daily_usages`, `alarms.volunteer_program_id`, `subscriptions` 봉사 구독 칸). 운영: V13 `address_locations`·`job_posting_locations`, V14 `location_usage_logs` (#196)

## 2026-12-27 (꾸민 달력과 알람 설정)

**분류**: feat

### 작업 내용
- `POST /api/v1/sync` 에 꾸민 달력(`decorDays`, `decorMonths`, `decorSettings`, `dDays`)과 기상 알람 설정(`wakeAlarmSettings`, `wakeAlarmDays`)을 더했다. 모두 서버가 전해 주기만 하는 값이라 새 테이블이 없다
- 올린 사람만 볼 수 있는 그림 `PUT·GET /api/v1/my-images/{hash}`. 디데이 사진이 쓰고, 다음에 만들 내 소품도 쓴다

### 기술적 결정
- **그림을 파일이 아니라 DB 에 둔다**: 한 장이 수십 KB 다. 파일로 두면 행과 파일이 어긋나고, 탈퇴할 때 따로 지워야 하고, `/uploads` 는 누구나 볼 수 있어 새 볼륨이 있어야 한다. 백업에서 되살려도 그림만 빠지지 않는다
- **그림의 이름은 내용의 해시**: 두 기기가 서로 다른 사진을 올려도 덮어쓰지 않고, 앱은 한 번 받은 그림을 다시 받지 않는다. 대신 바꾸고 남은 그림을 찾아 지워야 해서 `sync_documents.image_hash` 를 둔다
- **남은 그림은 올린 날이 아니라 그만 쓴 날부터 7일 뒤에 지운다**: 다른 기기에서 바꾼 사진을 되돌리는 기기에는 그 그림 파일이 없을 수 있다
- **소품과 속지의 이름은 확인하지 않는다**: 앱이 소품을 더할 때마다 서버를 배포하지 않아도 된다

### 검증
- `SyncDocumentTypesTest`(종류마다 보낸 값이 그대로 돌아오는지, 한도), `PrivateImageIntegrationTest`, `PrivateImageMySqlTest`(운영 스키마에서 큰 그림, 동시에 올리기, 지우기)

### 남은 일
- 없음

## 2026-12-27 (근무표를 기기끼리 맞추기)

**분류**: feat

### 작업 내용
- 폰에서 바꾼 것을 보내고 다른 기기에서 바뀐 것을 받는 `POST /api/v1/sync`. 하루의 근무, 근무 종류, 달마다 적는 것(희망 오프 마감), 근무 공간 설정(역할, 첫 화면)을 맞춘다. 앞으로 꾸민 달력, 알람 설정, 지원 일정도 여기에 종류만 더한다
- 바뀐 것이 저장되면 다른 기기의 앱을 화면에 뜨지 않는 푸시(`type=sync`)로 깨운다
- 공휴일 `GET /api/v1/holidays`(공개)와 관리자 API. 2025~2027년이 들어 있다
- 요청을 거절할 때 로그에 어느 칸이 왜 걸렸는지만 남긴다. 예외 메시지를 그대로 적으면 메모나 이름 같은 보낸 글이 로그에 남는다
- 앱과의 약속은 `rules/duty-space.md`

### 기술적 결정
- **종류마다 주소를 만들지 않고 하나로**: 앱이 끊겼다 이어질 때 할 일이 요청 하나다. 순서, 겹침, 다시 보내기를 한 곳(`SyncLedger`)에서만 다룬다. 달력 옮겨 오기도 날마다의 변경으로 보낸다
- **시각이 아니라 번호로 "그 뒤에 바뀐 것" 을 찾는다**: 회원마다 변경에 번호를 매긴다. 시각으로 찾으면 늦게 커밋된 변경을 빠뜨린다
- **보낸 시각은 겹쳤을 때만 견준다**: 받아 본 값을 고친 것이면 기기 시계가 뒤로 가 있어도 고친 대로 남는다
- **처음부터 다시 줄 때도 지운 것을 함께 준다**: 빼면 다른 기기에서 지운 날이 이 기기에는 남는다. 무작위 시험(`SyncConvergenceTest`)을 짜다가 찾았다
- **받을 칸을 클래스로 적어 둔다**: JSON 을 그대로 저장하면 앱이 잘못 보낸 급여 같은 값까지 남는다
- **푸시는 10초 조용해지면 한 번**: 근무표를 넣는 동안에는 변경이 몇 초마다 온다. 자주 깨우면 폰이 푸시를 버린다. 기다리던 것은 메모리에만 있어 서버가 갑자기 꺼지면 빠지지만, 앱이 켜질 때 스스로 받아 간다
- **근무 종류를 지워도 내용은 남긴다**: 그 종류를 쓰던 지난 근무표가 이름과 시간을 잃지 않는다

### 검증
- `SyncConvergenceTest`: 시계가 다른 기기 셋이 무작위로 고치고, 끊기고, 응답을 잃고, 서버가 백업으로 돌아가도 마지막에는 모두 같아진다
- `SyncLedgerMySqlTest`: 운영 스키마의 MySQL 8.0 에서 한 사람의 기기 여섯이 한꺼번에 보내도 번호가 겹치거나 빠지지 않는다
- `SyncIntegrationTest`(겹침, 거절, 나눠 보내기, 다시 보내기), `SyncPushNotifierTest`, `HolidaySeedMigrationTest`, `RejectedRequestLogTest`

### 남은 일
- 2028년 공휴일은 월력요항이 나오면(2027년 6월쯤) 관리자 API 로 더한다

## 2026-12-27 (마감 알림)

**분류**: feat

### 작업 내용
- 북마크한 행사·채용공고·봉사의 마감을 7·3·1·0일 전 가운데 고른 날의 9·12·20시에, 접수 시작을 그날 아침 9시에 알린다. 설정을 저장한 적이 없으면 3일 전과 하루 전, 9시다. 설정 `GET`·`PUT /api/v1/deadline-alarms/settings`, 다음에 올 알림 `GET /api/v1/deadline-alarms/upcoming`
- 전부터 있던 행사 모집 시작·마감 하루 전 알림과 봉사 마감 하루 전 알림은 이 알림으로 합쳤다. 배포한 날부터 모두 새 규칙으로 받는다
- 북마크한 채용공고의 마감이나 지원 자격, 행사의 모집 마감일이 바뀌면 바로 알린다
- 알람마다 알림함에 보여 줄 글(`title`·`body`·`link`)을 남긴다. 행사·공고·봉사를 가리키지 않는 알림은 `MessageAlarmService` 로 보낸다
- 채용공고 응답에 접수 시작일(`applicationStartOn`), 상세에 마지막으로 확인한 때(`checkedAt`)를 더했다

### 기술적 결정
- **보내는 조건과 "다음에 올 알림" 이 같은 코드를 쓴다**: 조건을 두 곳에 적으면 화면에 보인 알림이 오지 않는다
- **끝낸 회차를 적어 둔다**: 알릴 시각에 서버가 꺼져 있거나 배포 중이어도 그날 안에 보낸다. 끝낸 회차가 없으면 지난 회차를 모두 보내므로, 낮에 배포하면 그날 이미 지난 회차의 알림이 한꺼번에 나간다
- **옛 앱의 알림함에는 하루 전 마감 알람만 준다**: 스토어 1.6.0 은 모집 시작·마감 알람에 늘 "내일" 이라고 적는다. 3일 전 알람을 그대로 주면 틀린 말이 된다. 푸시는 글을 서버가 쓰므로 그대로 간다
- **채용공고 마감·접수 시작·변경 알람은 배포된 앱의 알림함에 없다**: 앱이 모르는 종류를 받으면 업데이트 안내를 띄운다. 앱이 `includeAll=true` 를 보낼 때부터 보인다
- **읽은 결과가 달라진 것은 공고 변경으로 보지 않는다**: 한쪽이 비었거나, 한 출처의 공고가 한꺼번에 많이 바뀌었거나, 읽는 규칙을 고친 배포 뒤의 차이는 알리지 않는다

### 검증
- 운영 스키마의 MySQL 8.0: 회차가 겹치거나 한 묶음이 실패했을 때, 두 서버가 같은 공고 변경을 함께 반영할 때(`DeadlineAlarmMySqlTest`), 이전 버전 서버의 insert(`DeadlineAlarmMigrationTest`)
- `DeadlineAlarmRulesTest`(언제 보내는지), `DeadlineAlarmPlannerIntegrationTest`(누구에게 보내는지), `DeadlineAlarmQueryCountIntegrationTest`(사용자가 늘어도 SQL 수가 같은지), `JobPostingChangeDetectorTest`(무엇을 바뀐 것으로 보는지)

### 남은 일
- 앱이 `includeAll=true` 를 보내고, 모르는 `type` 이면 `title`·`body` 를 보여 준다
- 이전 이미지로 되돌리게 되면 먼저 지울 알람이 있다 (api-conventions "마감 알림")

## 2026-12-26 (기기별 로그인)

**분류**: feat

### 작업 내용
- 로그인할 때 기기를 함께 기록하는 `POST /api/v2/auth/social` 을 더했다. 토큰에 기기 ID 와 로그인 번호를 넣는다. 배포된 앱이 쓰는 v1 로그인은 그대로다
- 기기 목록 `GET /api/v1/devices`, 다른 기기 로그아웃 `DELETE /api/v1/devices/{deviceId}`, 지금 기기 로그아웃 `DELETE /api/v1/devices/current`. 로그아웃하면 그 기기의 토큰·푸시·AI 비서 실시간 연결이 끊긴다
- v2 로그인은 로그인이 정말 끝났을 때만 401(`LOGIN_EXPIRED`, `DEVICE_SIGNED_OUT`)이고 서버 사정은 5xx 다. 앱은 401 일 때만 로그인 화면을 띄운다
- 화면에 뜨지 않고 앱만 깨우는 푸시(`SilentPushSender`)를 더했다. 다른 기기에서 로그아웃시키면 그 기기에 바로 알린다
- 코드가 정해진 거절을 `ApiException` 으로 묶었다 (`AssistantException` 이 상속)

### 기술적 결정
- **로그아웃한 기기만 메모리에 둔다**: 토큰마다 DB 를 보면 요청마다 조회가 하나 늘고, DB 가 멈추면 로그인도 풀린다. 토큰 유효 기간 안에 로그아웃한 기기는 몇 되지 않아 `SignedOutDevices` 에 두고, 다른 서버에서 한 로그아웃은 10초마다 읽어 온다
- **로그아웃한 기기는 그 뒤에 새로 한 소셜 로그인만 받는다**: 앱은 저장해 둔 Firebase 로그인으로 토큰을 스스로 다시 받는다. 우리 토큰만 막으면 바로 되돌아오므로 Firebase 의 `auth_time` 을 함께 본다. v1 로그인에도 같은 확인을 넣었다
- **행을 만들 때 `INSERT IGNORE` 대신 `ON DUPLICATE KEY UPDATE`**: 같은 기기의 첫 로그인이 셋 이상 겹치면 `INSERT IGNORE` 뒤의 잠금 조회에서 교착이 났다. 규칙은 entities.md "행 잠금"
- **기기 이름은 앱이 보낸 대로**: 보여 주기만 하는 값이라 길거나 이상해도 로그인을 막지 않고 다듬어 저장한다

### 검증
- 운영 스키마의 MySQL 8.0: 같은 기기의 첫 로그인 6개, 여러 사람의 첫 로그인 8개, 로그아웃과 자동 로그인이 겹치는 경우(`LoginDeviceMySqlTest`). V25 는 이전 버전 서버의 insert 를 막지 않는다(`LoginDeviceMigrationTest`)
- `LoginDeviceIntegrationTest`(로그인·목록·로그아웃·푸시 토큰), `SignedOutDeviceLoaderTest`(DB 가 안 될 때), `AssistantLiveHubTest`(연결해 둔 기기의 로그아웃)

### 남은 일
- 앱이 `/api/v2/auth/social` 을 쓰고, 기기 값(`key`)을 기기 이전·백업으로 옮겨 가지 않는 곳에 저장한다

## 2026-12-26 (채용 공고를 낸 곳을 "회사"라고 부르지 않기)

**분류**: fix

### 작업 내용
- 새 공고 알림 푸시의 제목을 "구독한 회사의 새 채용공고" 에서 "구독한 곳의 새 채용공고" 로 바꿨다. 이름을 모를 때 본문에 쓰는 "구독 회사" 와 중복 구독 오류의 "해당 회사" 도 "곳" 으로 바꿨다
- 앱(duty-it 1.7.0)은 "회사 찾기" 를 "병원 찾기" 로 바꾼다. API 경로·필드·DB·코드 이름은 company 그대로다

### 기술적 결정
- **"병원" 이라고 하지 않는다**: 푸시는 어느 곳의 공고에나 같은 제목을 쓴다. 이날 운영에서 공고를 낸 629곳 중 234곳(37%)이 병원이 아니었다. 요양원·복지시설이 213곳, 공기업·건설사·산후조리원 같은 그 외가 21곳이다
- **"기관" 이라고도 하지 않는다**: 봉사 알림에서 봉사 기관을 뜻한다 ("구독한 기관의 봉사 모집")
- **앱보다 먼저 배포해도 된다**: 알림 설정에 아직 "회사" 라고 나오는 운영 앱(1.6.0)도 이 푸시를 받지만, "곳" 은 어느 쪽과도 어긋나지 않는다

### 검증
- `SubscriptionNotificationServiceUnitTest`: 회사 구독 푸시의 제목

## 2026-12-25 (긴 공고 글에서 정규식이 스택을 넘기던 문제)

**분류**: fix

### 작업 내용
- `JobTraitReaderTest` 의 긴 글 테스트가 Linux x64(스레드 스택 기본값 1MB)에서 늘 실패했다. Java 정규식은 묶음의 반복 `(…)+` 를 재귀로 돌아, 같은 말이 길게 이어지면 스택이 넘친다
- 요일 이름(`월~월~…`)·시각 앞의 말(`오전 오전 …`)·글머리표(`1) 1) …`)의 반복을 재귀하지 않는 `(…)++` 로 바꿨다
- 스택 1MB 에서는 같은 말이 490번쯤 이어져야 넘친다. 실제 공고에서 일어났을 가능성은 거의 없다

### 기술적 결정
- **읽는 결과는 그대로라 앱은 고치지 않는다**: `(…)++` 는 먹은 글자를 되돌려주지 않는다. 세 곳은 반복 뒤에 아무것도 없거나, 숫자가 와야 하는데 반복이 숫자를 먹지 않아 되돌려줘도 더 맞을 것이 없다

### 검증
- `JobTraitReaderTest`: 긴 글 테스트를 스택 512KB 인 스레드에서 돌려 스택 기본값이 큰 환경(ARM 은 2MB)에서도 잡게 하고 `1) `·`오전 ` 을 더했다. 고치기 전 코드로는 실패한다
- 바꾸기 전후 패턴을 무작위 글 2,300만 개와, 앱 규칙 테스트의 글을 뒤섞은 공고 2만 9천 건에 돌려 결과가 모두 같았다
- 짧은 말 114가지를 칸 14개에 3,000자씩 되풀이해 넣은 1,596가지 가운데 바꾸기 전에는 스택 1MB 에서 33가지가 넘쳤고, 바꾼 뒤에는 256KB 에서도 넘치지 않는다

## 2026-12-25 (이메일 저장 중단)

**분류**: refactor

### 작업 내용
- 이메일을 쓰는 기능이 없고, 2026-02-10 `cb7ca10` 뒤로 이메일이 없는 토큰으로 가입한 회원은 빈 값으로 저장되고 있었다. 이제 토큰의 이메일을 읽지 않고 `users.email` 도 매핑하지 않는다. 새 가입자는 NULL
- 사용자 응답의 `email` 은 항상 빈 문자열, 관리자 목록 응답에서는 뺐다
- 이름 없이 가입하면 닉네임을 이메일 앞부분으로 짓던 것을 `사용자` + 임의의 여섯 자리 숫자로 바꿨다

### 기술적 결정
- **예전에 저장한 이메일은 지우지 않았다**: 되돌릴 수 없고, 지우면 못 하게 되는 일이 있다. 이메일 앞부분이 닉네임이 된 회원을 찾거나 회원에게 따로 안내하려면 이메일이 있어야 한다
- **사용자 응답의 `email` 필드는 남긴다**: 배포된 앱은 필드가 없거나 null 이면 "?" 를 보여 준다. 관리자 목록을 읽는 서퍼는 없으면 "-" 로 보여 주므로 뺐다
- **닉네임 번호는 차례가 아니라 임의로**: `사용자1`, `사용자2` 로 붙이면 가입할 때마다 쓰는 번호를 처음부터 모두 조회한다
- **이메일이 필요해지면** Firebase Admin SDK 로 `users.provider_id` 의 계정을 찾는다. Firebase 에는 계속 저장된다

### 검증
- `AuthControllerIntegrationTest`(새 가입자 응답의 `email` 이 빈 문자열), `UserControllerIntegrationTest`, `UserServiceUnitTest`(이름 없는 가입)
- 운영 스키마의 MySQL 8.0 에서 확인: 새 가입자의 `users.email` 은 NULL, 이메일이 저장돼 있던 회원은 닉네임을 바꿔도 값이 그대로

### 남은 일
- 예전에 저장한 이메일을 지울지 정한다. 지운 뒤에 `users.email` 컬럼을 없앤다
- 개인정보처리방침(웹 `/privacy`): 예전 이메일까지 지운 뒤에 "이메일은 로그인을 맡은 Firebase 에만 저장된다"고 고칠 수 있다. 수집하지 않는다고 쓰면 안 된다

## 2026-12-25 (구독·북마크가 있는 회원의 탈퇴가 409 로 실패하던 문제)

**분류**: fix

### 작업 내용
- 구독, 채용공고 북마크, 회사 북마크 가운데 하나라도 있는 회원은 탈퇴가 `409 DATA_INTEGRITY_VIOLATION` 으로 실패했다. 이 세 테이블의 `user_id` 외래키에는 `ON DELETE CASCADE` 가 없고 `User` 에도 cascade 가 없어 회원 행을 지울 수 없었다. `UserService.withdraw` 가 먼저 지운다
- 탈퇴가 커밋되면 서버가 Firebase 계정도 지운다 (`FirebaseUtil.deleteUserAfterCommit`). 전에는 앱만 지웠는데, 로그인한 지 오래되면 Firebase 가 거부해 이메일이 든 계정이 남았다
- 회원을 가리키는 테이블이 늘어도 탈퇴가 다시 막히지 않게 `UserWithdrawalIntegrationTest` 가 외래키를 검사한다

### 기술적 결정
- **외래키를 바꾸지 않고 코드로 지운다**: 마이그레이션 없이 바로 배포할 수 있고, blue-green 전환 중 옛 서버에 영향이 없다
- **Firebase 는 5초까지만 기다린다**: Admin SDK 는 기본 제한 시간이 없고, 앱은 15초 안에 응답이 없으면 탈퇴가 실패한 줄 안다. 시간이 지나도 삭제 요청은 SDK 스레드에서 계속된다
- **Firebase 가 실패해도 204**: 커밋된 뒤라 탈퇴를 되돌릴 수 없다. 회원 행이 없어 남은 계정을 찾을 단서가 없으므로 uid 를 가리지 않고 error 로그에 남긴다
- **이미 탈퇴한 회원의 재요청은 204**: 응답을 받지 못한 앱이 다시 부른다. 앞의 탈퇴가 끝나기 전에 오면 500 이던 것도 회원 행을 먼저 잠가 204 로 끝난다
- 앱은 바꿀 것이 없다. 서버가 먼저 지우면 앱의 `currentUser.delete()` 가 실패하지만 잡아서 로그아웃까지 마친다

### 검증
- `UserWithdrawalIntegrationTest`(실제 커밋), `FirebaseUtilTest`, `UserServiceUnitTest`. 옛 탈퇴 코드에서는 통합 테스트가 409 로 실패한다
- 운영 스키마(V12)에 V13~V24 를 올린 MySQL 8.0 에서 확인: 회원을 가리키는 15개 테이블에 모두 행이 있는 회원이 탈퇴되고 남는 행이 없음, 다른 회원의 행은 그대로, 같은 계정으로 다시 가입됨, 동시에 두 번 요청해도 둘 다 204, 알림 3,000건인 회원은 약 3초

### 남은 일
- 배포 뒤 첫 탈퇴에서 "Firebase 계정 삭제를 확인하지 못했습니다" 로그가 없는지 본다. 있으면 서비스 계정에 Firebase 사용자 삭제 권한이 없는 것일 수 있다
- 이 수정 전에 탈퇴한 회원의 Firebase 계정은 남아 있을 수 있다. 회원 테이블에 없는 Firebase 계정을 찾아 정리해야 한다

## 2026-12-24 (병원 공고의 등록일이 추정값인지 표시)

**분류**: feat (Linear P-21)

### 작업 내용
- 몇 달에서 몇 년 지난 병원 공고 40건이 새 공고로 보였다. 병원 목록에서 등록일을 읽지 못하면 서퍼가 처음 본 날이 등록일이 되기 때문이다
- 등록일을 읽는 쪽은 서퍼에서 고쳤다(목록의 두 자리·생략된 연도, 공고 페이지의 등록일, 처음부터 있던 날짜 없는 공고는 내보내지 않기). 서퍼 `docs/operations/hospital-jobs-2026-12-15.md` 의 "Undated notices"
- 서버는 그래도 등록일을 모르는 공고를 `postedAtEstimated` 로 알린다. `job_postings.posted_at_estimated`(V24)에 저장하고, 등록일을 알게 되면 다음 동기화에서 내린다. AI 비서의 공고 상세에도 넣었다

### 기술적 결정
- **서퍼 응답은 그대로 둔다**: `postedOn` 과 `applicationStart` 가 둘 다 null 이면 추정값이라 서버가 스스로 안다. 서퍼를 먼저 배포하든 서버를 먼저 배포하든 된다
- **접수 시작일로 대신한 공고는 추정으로 보지 않는다**: 올린 날과 며칠 차이라 오래된 공고가 새 공고로 보일 일이 없다
- **45일 규칙은 그대로**: 마감일이 없는 공고는 올린 지 45일이 지나면 내린다("채용시까지" 포함). 40건 중 9건이 "채용시까지" 인데, 예외를 두면 몇 달에서 몇 년 지난 공고가 계속 떠 있게 된다

### 검증
- `HospitalJobFetcherTest`, `JobSyncWriterIntegrationTest`(표시했다가 내리기), `JobPostingPostedAtEstimatedMigrationTest`(MySQL 8)

## 2026-12-24 (채용공고를 기관 종류·경력·근무로 거르는 조건)

**분류**: feat (Linear P-24)

### 작업 내용
- 목록과 개수 API 에 `facilityTypes`·`careers`·`shifts` 를 더하고 응답에 `facilityType` 을 더했다. 앱은 이 세 조건을 폰에서 걸러 목록을 끝까지 받아야 했다. 보내지 않으면 전과 같다
- `domain.job.reading`: 앱이 공고 글을 읽는 규칙을 Kotlin 으로 옮겼다. 자격·우대 목록을 화면에 다듬는 부분처럼 필터에 영향이 없는 규칙은 옮기지 않았다
- `job_postings` 에 `facility_type`·`career_bits`·`shift_bits`(V23). 반영할 때 계산하고, 동기화를 시작할 때 진행 중인 공고를 다시 읽어 달라진 것만 고친다
- AI 비서 `search_jobs` 가 같은 조건을 받고, 공고 요약에 기관 종류를 준다

### 기술적 결정
- **앱 규칙을 그대로 옮긴다**: 카드에는 "나이트 전담" 이라고 나오는데 필터에서는 빠지는 식으로 어긋나면 안 된다. 앱 코드를 Dart 로 돌린 답과 비교하며 옮겼다
- **조회할 때 계산하지 않고 컬럼에 둔다**: 필터·개수·커서가 SQL 한 번으로 끝난다. 근무는 "고른 근무만으로 일할 자리가 있는가" 라 자리별 근무를 그대로 두면 SQL 로 거르기 어렵다. 고르는 경우가 7가지뿐이라 답을 비트로 저장했다
- **날짜에 따라 달라지는 값**: 졸업 연도는 1월 1일과 3월 1일에 지난 것이 된다. 따로 스케줄러를 두지 않고 3시간마다 도는 동기화(자정 포함)의 맨 앞에서 다시 읽는다. 진행 중 공고 934건에 1초 남짓 걸린다
- **칸마다 앞 3,000자만 읽는다**: 규칙이 정규식이라 글이 길면 시간이 제곱으로 늘어난다(같은 글자를 4,000자 되풀이한 글에 최대 4.7초). 진행 중인 공고에서 가장 긴 칸은 1,851자다
- **`bitand` 에 넘기는 정수는 식에 바로 적는다**: H2 가 바인딩 파라미터의 타입을 정하지 못한다

### 검증
- 앱 코드(duty-it develop 768816f)와 비교: 진행 중인 공고 934건, 그 공고들의 칸을 섞은 12,000건, 무작위로 이어 붙인 글 29,000건에서 세 특징이 모두 같음
- 934건 기준 기관 종류 527/160/225/22, 예비·신규 684/690, 연차 306/187/112/99, 나이트 빼고 477·데이만 413·나이트만 58, 근무 알 수 없음 232 (이슈에 적힌 919건 기준 수치와 비슷함)
- `JobTraitReaderTest`(앱 규칙 테스트의 글 351개와 뜻을 보는 사례), `JobPostingTraitFilterIntegrationTest`(H2)·`JobPostingTraitFilterMySqlTest`(MySQL 8), `JobPostingTraitsMigrationTest`, 동기화·개수·비서 도구 테스트

## 2026-12-24 (조건에 맞는 채용공고 개수 API)

**분류**: feat (Linear P-23)

### 작업 내용
- `GET /api/v1/job-postings/count`: 목록과 같은 조건(지역·고용 형태·학력·급여·마감·검색어·회사·북마크·위치)을 받아 공고 수를 숫자 하나로 준다. 앱의 필터 화면이 "N건 보기" 를 그리려고 목록을 끝까지 넘기지 않아도 된다. 로그인 없이 쓴다
- `JobPostingFilterParam` 을 새로 만들어 조건과 위치 검증을 옮기고, 목록 파라미터 `JobPostingCursorPaginationParam` 은 이를 물려받아 `cursor`·`size`·`field` 만 더한다. 파라미터 이름·기본값·검증은 전과 같다
- `JobPostingRepositoryImpl.matching`: 목록의 조인·조건을 떼어 내 목록과 개수가 함께 쓴다

### 기술적 결정
- **조건을 한곳에**: 개수가 목록과 1건이라도 다르면 쓸모가 없다. 조건을 두 번 적지 않게 하고, 목록 파라미터가 조건을 빠뜨리고 넘기지 않는지는 `JobPostingFilterParamTest` 가 본다
- **위치 이용사실을 남긴다**: 로그인한 사용자의 위치로 세는 것도 개인위치정보 이용이라 목록과 같은 목적으로 기록한다. 앱이 조건을 바꿀 때마다 부르면 기록이 그만큼 늘어난다 (6개월 뒤 지워진다)
- **캐시하지 않는다**: 활성 공고 약 천 건을 한 번 세는 쿼리로 목록 한 페이지와 같은 일을 한다. 조건 조합이 많아 적중률이 낮고, 마감 시각이 지나면 캐시한 값이 목록과 달라진다

### 검증
- `JobPostingCountIntegrationTest`: 조건 14가지에서 개수 = 목록을 2건씩 끝까지 넘긴 개수, 마감·비활성·다른 직종·겹친 공고 제외, 북마크(로그인), 위치 기록, 잘못된 조건 400

## 2026-12-24 (채용 파트타임 필터: 고용24 시간선택제)

**분류**: fix (Linear P-22)

### 작업 내용
- 앱에서 파트타임을 고르면 고용24 시간선택제 공고가 하나도 나오지 않았다. 고용24는 시간(선택)제를 `empTpCd` 11(정함이 없는 근로계약)·21(정함이 있는 근로계약)로 보내는데 필터는 이 둘을 정규직·계약직으로만 알았고, 이름 비교는 코드가 비어 있을 때만 한다
- `JobPostingRepositoryImpl.employmentTypeCodeValues`: PART_TIME 에 11·21 을 더했다. FULL_TIME 의 11, CONTRACT 의 21 은 그대로 둔다

### 기술적 결정
- **한 공고가 두 유형에 걸린다**: 시간선택제 정규직은 정규직이면서 파트타임이다. 정규직·계약직을 골라 보던 결과가 줄지 않게 옮기지 않고 더하기만 했다
- `Work24CodeMapper` 는 그대로 둔다. 코드 하나에 유형 하나를 주는 함수라 겹침을 나타낼 수 없고 필터가 쓰지 않는다

### 검증
- `JobPostingControllerIntegrationTest`: 10·11·20·21 네 공고로 파트타임은 11·21, 정규직은 10·11, 계약직은 20·21 만 나오고 유형을 함께 골라도 겹쳐 나오지 않음

## 2026-12-24 (채용 지역 필터: 전남광주통합특별시 코드)

**분류**: fix

### 작업 내용
- 앱에서 광주·전남을 고르면 공고가 대부분 빠졌다. 고용24가 통합된 전남광주통합특별시 공고에 12로 시작하는 `regionCd` 를 보내는데 필터는 29(광주)·46(전남)만 알았고, 주소 글자는 코드가 비어 있을 때만 봐서 어느 지역에도 걸리지 않았다
- `JobPostingRepositoryImpl`: 12210·12240·12270·12300·12330(옛 광주 자치구)은 GWANGJU, 나머지 12xxx 는 JEONNAM 으로 맞춘다. 29·46 은 그대로 둔다

### 기술적 결정
- **전남은 "12로 시작하고 광주 다섯 코드가 아닌 것"**: 전남 코드 전체를 공식 코드표로 확인하지 못했다. 목록으로 적으면 아직 공고가 없던 군의 코드가 또 빠진다. `VolunteerRegions` 의 "구면 광주, 시·군이면 전남" 과 같은 규칙이다
- `regionCd` 앞자리로 지역을 정하는 곳은 이 필터뿐이다 (AI 비서의 채용 찾기도 같은 쿼리를 쓴다). 병원 공고는 통합 뒤에도 29·46 으로 온다

### 검증
- 2026-12-24 운영 목록 913건: 고용24 12xxx 는 78건이고 주소와 대조하면 다섯 코드 29건은 모두 구, 나머지 49건은 모두 시·군이다
- `JobPostingControllerIntegrationTest`: 광주·전남 코드가 섞이지 않음, 목록에 없는 12xxx 는 전남, 우편번호 12760 인 경기도 광주시(41610)는 경기. 고치기 전 코드에서는 실패한다
- 전체 `gradle test` 1,685개 통과(건너뜀 39개: 대부분 Docker 가 필요한 MySQL 테스트, CI 에서 돈다)

### 남은 일
- 코드 없이 주소만 "전남광주통합특별시 ○○구" 인 공고는 주소 글자 비교에서 전남으로 걸린다 (2026-12-24 운영에는 코드 없는 공고가 없다)

## 2026-12-22 (AI 비서 위젯 입력 저장·다른 기기 실시간 알림)

**분류**: feat

### 작업 내용
- 앱에서 퀴즈를 풀고 "내가 틀린 거 해석 좀" 하고 물었더니 비서가 채점 결과를 볼 수 없다고 답했다. 고른 답이 앱에만 있었다
- 위젯 입력: `PUT api/v1/assistant/turns/{turnId}/widgets/{widgetId}/inputs` 로 위젯 하나의 값(`state` 와 퀴즈 경로별 `answers`·`index`·`finished`)을 통째로 저장한다. 값이 바뀌면 `revision` +1. 기록 API 의 차례마다 `widgetInputs`
- 비서: 질문을 받을 때 그 뒤로 바뀐 위젯 값을 `[위젯 입력]` 글로 질문 앞에 붙인다 (`WidgetInputs.describe`: 입력칸 이름·단위·선택지 이름, 퀴즈 푼 수·맞힌 수·틀린 문제의 고른 답과 정답, 화면의 계산 결과). 시스템 지시에 `[위젯 입력]` 을 앱이 붙인 정보로 읽으라고 더했다
- 실시간 알림: `GET api/v1/assistant/events`(SSE). 대화 화면을 연 기기들이 `hello` 뒤에 `turn`(어느 기기에서든 새 질문) · `widget_inputs`(위젯 값 바뀜)를 받는다. `AssistantLiveHub` 가 사용자별 연결(6개까지)을 들고 15초마다 ping 한다
- V22: `assistant_widget_inputs`(UNIQUE turn_id·widget_id, 회원·차례 삭제 시 함께 삭제), `assistant_turns.widget_note`

### 기술적 결정
- **위젯 하나 = 한 행, 통째로 바꾸기**: 부분 병합 대신 마지막 저장이 이긴다. 고칠 때 행을 잠가(`findForUpdate`) revision 이 하나씩 오르고, 기기는 가진 것보다 큰 revision 만 받는다. 첫 저장이 겹치면 UNIQUE 위반 뒤 새 트랜잭션에서 고친다
- **처음 저장할 때만 위젯을 확인**: 그 차례의 조각에 그 위젯이 있는지 본다(모델 메시지는 읽지 않는 `findPartsViews`). 다른 서버가 돌리는 차례(배포 중)는 확인할 수 없어 받아 둔다
- **캐시를 깨지 않는 [위젯 입력]**: 글을 그 차례의 `widget_note` 에 저장하고 지난 차례를 다시 만들 때 똑같이 쓴다. 차례가 대화에 남게 끝날 때만 `reported_revision` 을 올린다 — 실패한 차례에 붙인 값은 다음 질문에 다시 붙는다. 최근 위젯 5개·3,000자까지 (넘친 위젯은 다음 질문에)
- **알림은 보내기만**: 이 서버에 붙은 연결에만 간다. 배포로 끊기면 앱이 다시 붙어 `hello` 뒤 기록 API 로 맞춘다 (서버가 여러 대가 되면 Redis pub/sub). 알림은 커밋 뒤에 보낸다
- **새 env 없음**: `assistant.run.live-timeout`(30분)·`max-live-connections-per-user`(6)는 코드 기본값만 둔다 (compose 목록과 맞출 것이 없다)

### 검증
- `AssistantWidgetInputIntegrationTest`(5): 퀴즈 답 저장 → 기록·다른 기기 알림 → 다음 질문의 `[위젯 입력]`(틀린 문제·고른 답·정답) → 그다음 질문에서 지난 질문은 같은 글, 새 질문엔 없음 / 다시 고치면 revision 2·같은 값은 알림 없음 / 실패한 차례면 다시 붙음 / 남의 차례·없는 위젯·틀린 값·너무 큰 값·로그인 없음 거절 / 실시간 SSE 가 hello 먼저, 남의 알림은 안 옴
- `WidgetInputsTest`(9): 형식 검사, 퀴즈(문자·숫자 답, 탭·카드 속 경로, 경로가 틀리면 하나뿐인 퀴즈), 계산기 결과, 체크리스트·스위치·글(형식 토큰 지움), 자르기
- 일부러 고장 내 확인: 알린 표시를 안 하면 / 실패한 차례도 표시하면 / 새 질문을 알리지 않으면 각각 테스트가 실패한다
- 전체 `gradle test` 1,677개 통과(건너뜀 38개는 Docker 가 필요한 마이그레이션 테스트). `AssistantWidgetInputMigrationTest`(V22)는 CI(MySQL)에서 돈다

### 남은 일
- 앱: 위젯 값 조용히 보내기(0.7초 뒤, 위젯마다 하나씩, 실패하면 다시), 기록·알림의 값 그리기, 실시간 연결(화면을 연 동안, 백그라운드면 닫기) — 앱 브랜치 `claude/angry-swirles-cdb2e0`
- 배포: `dev` PR → 릴리스. V22 는 새 테이블과 NULL 열뿐이라 블루·그린 전환 중 이전 서버에 영향 없음

## 2026-12-20 (AI 비서 서버)

**분류**: feat

### 작업 내용
- 앱 어느 화면에서나 부르는 AI 비서 (`domain.assistant`, 구조·계약은 `rules/assistant.md`). 사용자당 대화 하나(초기화 없음), 기억, 오래된 대화 자동 요약, 하루 한도
- 모델: OpenGateway `deepseek/deepseek-v4.1-flash-eco` 스트리밍(생각 high), `infrastructure/external/llm`(OpenAI 호환 클라이언트, 재시도·오류 분류·취소)
- 도구 20개: 채용·병원·행사·봉사 찾기/상세, 내 북마크·구독·캘린더, 북마크·구독 바꾸기(해제·해지는 확인 버튼), 기억, 대화 검색, 위젯, 스크립트
- 생성형 위젯: 모델이 만든 JSON 을 `WidgetValidator` 가 검증·정규화하고 항목 값은 DB 로 채운다. 계산기·퀴즈(채점·오답 다시 풀기)·차트·표·SVG 그림·버튼(앱 화면 열기, 질문 보내기, 북마크·알림 구독)
- 스크립트: QuickJS(WASM) 샌드박스에서 읽기 도구를 묶어 계산 (3초·48MB·호스트 호출 40번)
- SSE: `POST api/v1/assistant/messages`, 다시 붙기·멈추기·기록·피드백·기억 관리·버튼 실행·상태(화면별 추천 질문). 관리자 사용량·중지 API
- V21: `assistant_threads`·`assistant_turns`·`assistant_memories`·`assistant_daily_usages`·`assistant_daily_budgets`·`assistant_actions`·`assistant_controls`
- `AssistantMaintenanceScheduler`(prod): 만료된 버튼 삭제

### 기술적 결정
- **격리는 구조로**: 도구 인자에 사용자 칸이 없고, 도구는 질문한 사용자의 일반 권한(`AssistantUserScope.run`)으로만 돈다. 비서 테이블은 저장소마다 userId 조건. 사용자의 것을 바꾸는 버튼은 서버가 만든 일회성 ID. 프롬프트 주입으로도 다른 사용자에 닿을 길이 없다
- **256K 아래**: 프롬프트 예산 = 창 − 최대 출력 − 여유 12K. 160K 를 넘으면 뒤에서 압축, 시작 때 넘으면 먼저 압축, 호출 전 넘으면 도구 결과 줄이기 → 모두 접기 → 답만 받기. 그래도 넘치면 경고만 남기고 보낸다 (오류보다 답). 압축 요청도 조각으로 나눠 창 안에 두고, 모델이 실패하면 기계적 요약으로 접는다
- **비용**: 시스템 지시·도구 정의를 모든 사용자에게 같은 앞부분으로 두어 공급자 캐시를 맞춘다. 지난 질문의 생각은 다시 보내지 않는다. 사용자 하루 30회(가입일 10회)·$0.05, 서비스 하루 $0.60·한 달 $10. 공급자 잔액·예산 오류면 30분 쉬고 Discord 로 알린다
- **친절한 거절**: 한도·점검·공급자 문제는 SSE `error` 이벤트(200)로 "앗.. 지금은 요청을 처리할 수 없어요" 같은 문구를 그대로 보여 준다. 보여 준 것 없이 실패한 질문은 한도에서 돌려준다
- **비밀 지키기**: 출력 검사(카나리, 지시문 조각 일치, 모델·공급자 이름, 자기소개)를 48자 늦춰 스트림에 건다. 글에서 이미지·외부 링크·HTML 을 지운다 (유출용 링크 차단)
- **블루·그린**: 차례 잠금은 하트비트로 늦추고 90초면 버려진 것으로 본다. 내려가는 서버는 20초 동안 마무리한다. 멈추기는 그 서버의 차례만 된다 (한계로 남김)

### 검증
- `AssistantConversationIntegrationTest`(16): 실제 빈 + 가짜 모델로 답·도구·위젯(항목 채우기, 북마크 버튼 한 번만)·스크립트(쓰기 도구 막힘)·멱등, 격리(서비스·도구·HTTP 로 남의 차례·기억·버튼 404, 주입 질문에도 남의 내용이 프롬프트에 안 들어감), 점검·한도·공급자 차단·환불, 바쁨·멈춤(본 데까지 남김), 시스템 지시 유출 차단, 압축·대체 요약, SSE·상태·관리자 API
- `AssistantContextBudgetIntegrationTest`(3): 창 40K 로 줄여 14차례 대화·큰 도구 결과 7번·긴 요약에서 모든 요청이 창 안 (최대 프롬프트 약 28K/예산 34K)
- `AssistantToolIsolationTest`(4), 위젯 239개, 샌드박스 35개, 출력 검사·글 다듬기·채널 단위 테스트
- 전체 `gradle test` 통과: 1,659개 (건너뜀 2개는 기존 행사 목록 테스트). MySQL(Testcontainers)에서 `AssistantMigrationTest`(V21 테이블·연쇄 삭제)와 `VolunteerFeedMigrationTest`(V13~V21 위에서 모든 엔티티 `ddl-auto: validate`, enum 칸 길이) 통과
- 테스트 JVM 힙을 1GB 로 늘림 (`build.gradle`). 기본 512MB 에서는 비서 테스트가 더해지며 기존 `FileStorageServiceTest` 가 OOM 으로 죽었다

### 남은 일
- 앱·웹: SSE 클라이언트, 위젯 렌더러(식 계산기는 `expression-cases.json` 으로 맞춤), 화면 문맥 전달, 기억 관리 화면
- 운영: 키·솔트 등록과 켜기는 2026-12-22 에 마쳤다. 남은 것은 관리자 사용량 API 로 첫 주 비용 확인

### 운영 배포 (2026-12-22)
- #229 를 `dev` 에 병합하고 릴리스 #230 을 냈다. `Test` 1,661개 통과·2개 건너뜀. 01:43 KST CD 로 green 에 올라갔다 (헬스체크 6번째에 성공)
- 배포 전에 서버 `.env` 에 `ASSISTANT_ENABLED=true`, `OPENGATEWAY_API_KEY`, `ASSISTANT_USER_ID_SALT`(서버에서 만든 64자 hex)를 넣었다. 백업 `.env.bak-20261222-assistant`(root 600). `.env` 는 그대로 root:root 644
- 운영 키는 DU-IT 전용 OpenGateway 키다. `GET /models` 에 `deepseek/deepseek-v4.1-flash-eco` 하나만 보인다. 다른 모델로 바꾸려면 게이트웨이에서 키 권한부터 넓혀야 한다
- 확인: Flyway V21 적용(`assistant_*` 7개, `assistant_controls` 의 `global` 행 paused=false), 컨테이너 env 의 비서 변수 12개, `StopTimeout` 45초, 시작 로그에 ERROR 없음. 비로그인 `GET api/v1/assistant/status` 401, 서비스 키로 `GET api/v1/admin/assistant/usage` 200(비용 0)
- 실제 대화는 아직 시험하지 않았다. 사용자 토큰으로 `POST api/v1/assistant/messages` 를 한 번 보내면 확인된다

## 2026-12-20 (봉사 기관 키에 지점 괄호 남기기, 상세를 처음 읽으면 잘못 묶인 카드 떼어 내기)

**분류**: fix

### 작업 내용
- 천안 다함께돌봄센터 VMS 공고들(12·14·15·16·19호점)이 같은 출처 회차로 한 카드에 묶이고, 떼어 낸 카드도 기관이 모두 "(11호점)" 으로 나왔다
  - `organizationKey` 가 괄호를 모두 지워 "천안시다함께돌봄센터(15호점)" 과 "(19호점)" 이 같은 키 → 같은 기관 행, 같은 회차 키가 됐다
  - 운영 공고 21,403건의 기관 이름 중 괄호가 있는 이름 467개. 뒤 괄호가 다른데 키가 같아진 것이 24묶음 (다함께돌봄센터(범어)·(복사골문화센터)…, 아름다운가게 지점들, 청주시 도서관평생학습본부(○○도서관) 등). 앞 괄호는 거의 법인 표시((사)·(재)·(주)·(의)·(복))
- `VolunteerText.organizationKey`: 앞 괄호만 지우고 뒤·가운데 괄호 내용은 남긴다. 이름 전체가 괄호면 괄호 안 글자를 쓴다 ("[구세군자선냄비본부]" → "구세군자선냄비본부")
- 키가 바뀐 공고는 목록 값이 같아도 다음 수집 때 `rekey()` 로 키만 고치고 카드를 다시 계산한다 (새 기관 행으로 옮겨짐). 1365 상세를 다시 읽거나 분류를 다시 하지 않는다
- 상세를 처음 읽으면 카드를 다시 본다 (`VolunteerSyncWriter.regroup`): 목록만 보고 다른 출처 공고와 묶였는데 회차 중 어느 것도 그 공고와 같은 곳이 아니면 회차째 떼어 내고(`misplacedPostings` → `VolunteerProgramRegrouper.split`), 그 뒤 다른 출처 짝을 찾는다. 회차 중 상세를 아직 안 읽은 공고가 있으면 기다린다 (그 공고 상세 때 다시 본다)
- `VolunteerProgramMerger` → `VolunteerProgramRegrouper` (합치기 + 떼어 내기). 관리자 떼어 내기도 이것을 쓴다

### 검증
- 운영 공고로 다시 돌려 봄: 새 기관 키로도 다른 출처 묶기 결과(잘못 묶임 2장, 놓친 짝 5쌍 — 위에서 정리한 것)는 그대로고 새로 틀리는 것이 없다
- `VolunteerSyncIntegrationTest`: 목록만 보고 묶인 VMS 공고가 상세에서 다른 지역이면 떼어 냄, 회차는 모두 다른 곳으로 나와야 함께 떼어 냄, 키 규칙이 바뀌면 목록 값이 같아도 키를 고쳐 다음 회차가 같은 카드를 찾음. `VolunteerTextTest`: 앞·뒤 괄호
- 전체 `./gradlew test` 통과

### 운영 배포
- #226 → 릴리스 #227 (CD 한 번에 성공, 12:22 KST)
- VMS·1365 목록 수집을 바로 돌려 키를 고침: 천안 다함께돌봄센터 16·19호점(모집 중)·15호점 카드가 각자 기관으로, 부천 복사골문화센터 카드(5359)가 "다함께돌봄센터(힐스테이트소사역)" 에서 제 기관으로 옮겨졌다. 마감된 공고는 목록에 다시 안 나와 옛 키로 남는다 (피드에는 안 보임)
- 처음 바로 돌린 VMS 목록 수집이 STATUS(분류 v2 마감 공고 다시 분류, 500건 단위)와 겹쳐 `refreshCounts` 에서 MySQL 교착으로 실패했다. 트랜잭션은 통째로 되돌려졌고 STATUS 가 끝난 뒤 다시 돌려 성공. 예약 작업은 스레드 하나에서 차례로 돌아 겹치지 않는다. 바로 돌리기(`POST sync/{task}`)는 STATUS 가 쉬는 동안에 한다
- 분류 v2: 모집 중 10,810건 모두 다시 분류됨. 피드의 병원·보건 현장 카드 400 → 336, 빵 나눔 카드(406)는 기타. 마감 공고는 STATUS 마다 5,000건씩 이어서 다시 분류한다

## 2026-12-20 (봉사 카드 묶기: 상세를 읽은 뒤 짝 다시 찾기, 지점·지역·주소로 가리기)

**분류**: fix

### 작업 내용
- 같은 공고가 1365·VMS 에서 카드 두 장이 되거나(빵 나눔), 다른 곳이 한 카드로 묶인(다함께돌봄센터 부천·부산, 천안 12·13·14·15·19호점) 것을 운영 데이터로 찾았다
  - 카드는 목록을 넣을 때 한 번만 정했다. VMS 목록에는 활동일·주소가 없고 지역(areaName)도 실제와 자주 다르다 (같은 복지관이 다른 시도로 나온다). 상세로 고친 뒤에는 짝을 다시 찾지 않았다
  - 기관 이름 비교는 한쪽이 다른 쪽을 품으면 같다고 봐서, 지점 번호만 다른 곳과 괄호 속 지점명을 지운 체인 이름이 묶였다
  - 기관이 다를 때 쓰던 "시군구·날짜가 가깝고 제목 8자 이상" 은 다른 곳을 묶을 수 있다 (같은 시군구 두 어린이집, 같은 제목·같은 날)
- `VolunteerProgramMatcher`: 다른 출처 같은 제목 공고는 (기관이 같고 + 지점 번호가 다르지 않고 + 믿을 수 있는 지역이 어긋나지 않고 + 날짜 45일 안) 또는 (도로명 주소·지역이 같고 + 날짜가 가깝다) 일 때 묶는다. VMS 지역은 상세를 읽은 뒤에만 쓴다
- 상세를 처음 읽은 공고의 카드가 그 출처 공고만으로 된 자동 카드면 다시 짝을 찾아 합친다 (`VolunteerSyncWriter.applyDetail` → `crossSourceProgramFor` → `VolunteerProgramMerger`). 다시 읽을 때는 찾지 않는다 (관리자가 떼어 낸 공고를 도로 합치지 않는다)
- `VolunteerProgramMerger`: 관리자 합치기와 자동 합치기가 같이 쓴다. 이미 알린 카드를 합치면 알림 시각을 옮겨 같은 봉사를 다시 알리지 않는다
- `VolunteerText.addressKey`(도로명 + 건물번호), `differentBranch`(n호점)

### 검증
- 운영 공고 21,403건으로 새 규칙을 돌려 봤다. 이미 묶인 1365+VMS 카드 중 새 규칙으로 묶이지 않는 것은 2장뿐이고 둘 다 실제로 다른 곳이다 (VMS 목록 지역을 그대로 믿으면 41장이 걸리는데 39장은 같은 기관이 맞다). 상세까지 읽었는데 못 묶은 짝은 5쌍 (빵 나눔, 안양관악장애인종합복지관, 오산종합사회복지관 배움놀이터, 여울직업재활센터, 충주 다누리주간보호센터)
- 이미 상세를 읽은 이 5쌍·2장은 자동으로 다시 보지 않는다. 배포 뒤 관리자 API(합치기·떼어 내기)로 고친다

### 운영 배포·데이터 정리
- #223 → 릴리스 #224 (CD 한 번에 성공)
- 관리자 API(서퍼 서비스 키)로 바로잡음: 합치기 7423→406(빵 나눔), 8311→671, 8248→3947, 8307→5885, 9016→5318. 떼어 내기 10113(부산 강서구 5호점 ← 부천 복사골), 천안 다함께돌봄센터 VMS 6건(12·14·15·16·19호점)을 13호점 카드에서 떼고 15호점 두 건은 다시 합침(14369)
- `VolunteerSyncIntegrationTest`: 상세를 처음 읽은 뒤 합침(알림 시각 이어받음, 빈 카드 지움), 다시 읽을 때는 안 합침, 지점 번호, VMS 목록 지역은 무시하고 상세 지역으로 가림, 기관이 다르면 주소가 같아야 묶음. `VolunteerTextTest`: 주소 키, 지점 번호
- 전체 `./gradlew test` 통과

## 2026-12-20 (봉사 분류 v2: 병원·보건 현장 판정 바로잡기)

**분류**: fix

### 작업 내용
- 운영 피드에 "※ 구병원과 함께하는 사랑의 빵 나눔 ※" 가 병원·보건 현장(MEDICAL_SITE)으로 나왔다. 제목의 후원 병원 이름이 `병원` 규칙에 걸렸다. 실제 활동은 나눔터에서 빵을 만드는 일이다
- 피드 기본 분류(간호 역량·병원·보건 현장·건강 캠페인) 활성 공고를 운영에서 내보내 근거별로 봤다. 기관 이름으로 걸린 것은 거의 맞고, 나머지 경로에 틀린 것이 몰려 있었다
  - 제목: 후원 기관("OO병원과 함께하는"), 병원 동행(어르신을 병원에 모셔다 드리는 돌봄)
  - 장소: 길 안내("경찰병원역 5분", "보건소 옆", "허병원 오른쪽"), 병원·보건소 건물을 빌린 무료급식소·장난감도서관
  - 봉사 분야: 1365 "보건ㆍ의료" 는 요양원·주간보호센터가 주로 골라 38장 중 34장이 돌봄 기관이었다. 돌봄보다 먼저 봐서 의료 현장이 됐다
  - `재활원`: 직업재활원·장애인 거주시설이 대부분이다 (병원은 국립재활원)
- `VolunteerClassifier` v2: 기관 이름(의료) → 기관 이름(돌봄) → 제목(후원·동행 제외) → 제목의 돌봄 시설 → 장소(길 안내 제외) → VMS 보건의료 센터 → VMS "의료지원" 분야 → 돌봄 일 순으로 본다. 제목이 급식·나눔·어린이집 같은 활동이면 기관 이름 말고는 의료 현장 근거로 쓰지 않는다. 데이케어·재가복지·노인복지센터·실버홈·공동생활가정을 돌봄 기관에, 병원 동행을 돌봄 일에 더했다
- 다시 분류: STATUS 작업이 마감 전 공고부터, 한 번에 500건 × 10조각까지 (전에는 id 순 500건, 전부 다시 분류하는 데 10시간 남짓)

### 검증
- 운영 활성 공고 10,810건을 v1·v2 로 다시 분류해 비교. v1 은 저장된 분류와 2건 빼고 같았다 (그 2건도 VMS 요청 센터로 잘못 의료 현장이 된 학습 멘토링). 바뀌는 것: 의료 현장 → 돌봄 54, 의료 현장 → 기타 18, 기타 → 돌봄 325. 피드 기본 분류로 새로 들어오는 공고는 없다. 의료 현장 카드 393 → 331. 바뀌는 72건을 모두 읽어 확인했다
- `VolunteerClassifierTest` 에 운영 사례(후원 병원, 병원 동행, 길 안내, 보건소 건물 급식소, 병원 건물의 주야간보호, 보건ㆍ의료 분야, 직업재활원)와 맞게 남아야 하는 사례(자원봉사센터가 올린 병원 로비 안내, 제목의 요양병원)
- `VolunteerSyncIntegrationTest`: 예전 버전 공고를 마감 전 것부터 다시 분류하고 카드 분류가 바뀐다

### 남은 것
- 같은 빵 나눔이 1365·VMS 에서 카드 두 장으로 나왔다 → 위 "카드 묶기" 작업에서 고침

### 운영 배포
- #221 → 릴리스 #222. CD 가 서버 SSH 핸드셰이크 끊김(connection reset)으로 두 번 실패해 다시 돌려 11:31 KST 배포

## 2026-12-20 (행사 유형을 관리자가 추가·삭제하는 테이블로)

**분류**: feature | db | api | test

### 작업 내용
- 행사 유형을 enum 에서 `event_types` 테이블로 옮겼다 (V18 표·기본 유형, V19 행사 외래키, V20 구독 외래키·`legacy_match`). 관리자·API 키가 `api/v1/admin/event-types` 로 추가·수정·순서 변경·삭제한다. 행사가 있는 유형, 기타, 다른 유형의 대체 유형인 기본 유형은 지울 수 없다 (대체 유형은 늘 있는 유형을 가리킨다)
- `GET /api/v1/event-types` (공개): 앱·웹·서퍼가 유형 이름을 받아 간다. ETag·304, 5분 캐시 + 하루 stale-while-revalidate. 새 유형이 생겨도 앱을 업데이트하지 않고 보인다
- 응답에 `eventTypeCode`·`eventTypeName` 을 더했다. `eventType` 은 옛 앱용 기본 유형(11개 중 하나)으로 남겼다. 요청은 `eventTypeCode`, 필터는 `typeCodes`(달력 `typeCode`), 구독은 `eventTypeCode`. 옛 값도 그대로 받는다
- 구독 알림·디스코드 새 행사 알림의 유형 이름도 테이블에서 읽는다
- 옛 앱의 유형 구독(`subscriptions.legacy_match`)은 대체 유형이 그 유형인 새 유형의 행사에도 울린다 (옛 앱으로 연수를 구독한 사람은 연수로 보이는 인턴십 행사 알림도 받는다). 새 클라이언트가 `eventTypeCode` 로 만든 구독은 그 유형에만
- 이전 이미지로 되돌릴 때 쓰는 `scripts/sql/rollback_dynamic_event_types.sql`(여러 번 돌려도 된다: 전환 전·직후. 백업 표에 남긴 행만 바꾼다)·`restore_dynamic_event_types.sql`(다른 유형의 대체 유형인 기본 유형은 남긴다. 되돌리지 못한 행을 확인 쿼리로 보여 준다)·`cleanup_dynamic_event_types_rollback.sql`
- 기본 유형 11개의 설명을 처음 적었다. 서퍼의 유형 판단과 웹의 유형 소개에 쓴다 (보수교육은 간호사 보수교육 인정이 있을 때만, 학술대회 초록 접수는 공모전이 아니라 학술대회 등. 2026-12-20 서퍼 유형 점검에서 틀린 34건의 원인)
- `CacheConfig.CACHE_SCHEMA_VERSION` v2 → v3 (`EventResponseV2` 필드 추가)

### 운영 반영 (2026-12-20)
- #219(dev) → #220(main) 을 CD 로 내보냈다. Flyway 가 09:27:23 KST 에 V18~V20 을 적용했다
- 서퍼 `npm run repair:duit-event-types` 가 11:31 에 `INTERNSHIP`(인턴십·수련, 대체 유형 연수)을 만들고 진행 중 행사 34건의 유형을 고쳤다. 고칠 때마다 서퍼 감사 기록을 남겼고, 끝난 뒤 새로 읽어 확인했다. 11:45 에는 서퍼 관리 화면에서 인턴십·수련 설명을 다듬었다
- 공개 목록은 12개다. `typeCodes=INTERNSHIP` 은 8건이고 이 8건의 `eventType` 은 `TRAINING` 이다. 옛 앱의 연수 필터(`types=TRAINING`)는 연수와 인턴십 16건을 함께 보여 준다
- 듀잇 웹(#56)은 운영에 나갔고 유형마다 페이지가 생겼다. 앱은 develop 에 머지했다(#160). 다음 앱 배포 전까지 앱은 새 유형을 대체 유형 이름으로 보인다

### 기술적 결정
- 옛 앱 호환: 앱 1.1.3 부터 모르는 유형을 기타로 보인다(1.1.0·1.1.1 은 모르는 값에서 멈춘다). 그래서 `eventType` 에는 언제나 기본 유형만 넣고, 새 유형은 관리자가 정한 `legacyCode` 로 보낸다. 옛 앱의 유형 필터는 `legacyCode` 까지 넓혀 같은 이름으로 보이는 행사가 함께 나오게 했다
- 옛 앱의 행사 수정은 받은 `eventType` 을 그대로 돌려보낸다. 지금 유형이 새 유형이면 옛 필드의 기본 유형 값으로는 바꾸지 않는다 (안 그러면 인턴십 행사가 수정 한 번에 연수로 바뀐다. `legacyCode` 가 바뀌기 전 값을 쥔 클라이언트도 마찬가지). 새 유형 행사의 유형은 `eventTypeCode` 로만 바꾼다
- 유형 구독 알림을 정확한 유형만으로 하면 옛 앱 구독자는 유형이 나뉜 뒤 목록에서는 보이는 행사(연수 필터의 인턴십)의 알림을 못 받는다. 그래서 구독이 어느 필드로 만들어졌는지(`legacy_match`)를 남겨 옛 앱 구독만 넓힌다. 새 앱 사용자는 고른 유형 그대로 받는다
- 유형 목록은 서버 메모리(`EventTypeCatalog`)에 둔다. Redis 를 쓰지 않는 이유: 11~20행이라 메모리가 더 빠르고, 행사 응답마다 읽어 D-027(커넥션을 쥔 채 Redis 를 기다리지 않기)과 부딪치지 않는다. TTL 이 지나면 뒤 스레드가 다시 읽어 요청은 DB 를 기다리지 않는다
- 행사 응답 캐시에는 유형 이름이 들어가므로 이름·legacyCode 를 바꾸면 행사 캐시를 커밋 뒤 비운다
- V18~V20 은 확장만 한다: blue-green 의 이전 서버(enum 매핑)는 같은 11개 코드를 VARCHAR 로 읽고 쓰고, 모르는 `legacy_match` 컬럼은 기본값(1)이 채운다. 새 유형은 이전 서버가 내려간 뒤에 만든다. `events.event_type` 은 NOT NULL 로 바꿨다 (운영에 NULL 0건 확인, 이전 서버도 늘 채운다). 형 변경과 외래키를 한 ALTER 로 묶어 표를 한 번만 다시 쓴다 (행사 ~950건)
- MySQL 의 DDL 은 트랜잭션으로 묶이지 않아 표 만들기(V18)와 두 ALTER(V19·V20)를 파일로 나눴다. ALTER 는 `lock_wait_timeout=10` 으로 잠금을 10초까지만 기다린다: 기본값(1년)이면 이전 서버의 긴 트랜잭션 뒤에서 ALTER 가 기다리는 동안 모든 행사 조회가 그 뒤에 줄 선다. 실패하면 flyway repair 뒤 다시 배포한다
- 행사 캐시는 유형을 바꾼 커밋 뒤에 비우고 35초 뒤 한 번 더 비운다. 바꾸기 전 목록으로 만든 응답이 비운 직후 다시 들어가는 경합을 막는다 (유형 목록 버전을 캐시 키에 넣는 방법은 키를 만들 때마다 목록을 읽어야 해서 쓰지 않았다). 두 번째 비우기까지의 시간은 `duit.event-types.second-eviction-delay`(기본 PT35S)이고, 테스트 설정은 0s 로 꺼 둔다 (같은 스프링 컨텍스트를 쓰는 다음 테스트 클래스가 도는 중에 캐시가 비워지지 않게)
- 유형 목록을 다시 읽는 일은 새 트랜잭션(커넥션 하나 더)이라, 기다림마다 끝을 두었다: 처음 읽기 5초, 바꾼 뒤·없는 코드 2초. 다시 읽기는 유형을 바꾼 직후 한 번과 상대 서버가 만든 유형을 처음 볼 때뿐이다
- 시드의 created_at 은 고정값이다 (`NOW()` 는 MySQL 세션 시간대를 따른다)

### 테스트
- 단위: `EventTypeCatalogTest`(TTL·뒤에서 다시 읽기·커밋 뒤 버리기·롤백·없는 코드·DB 실패·다른 요청의 읽기 기다리기·기다림 한도), `EventTypeResolverTest`(옛 값·새 코드·수정 왕복·새 유형 행사의 옛 값 수정·지워진 기본 유형·필터), `EventTypeSnapshotTest`(순서·대체 유형·ETag), `EventCursorPaginationParamTest`(유형 캐시 키, `ALL` 유형), `SubscriptionNotificationServiceUnitTest`(새 유형 행사 → 그 유형 구독 + 옛 앱 대체 유형 구독)
- 통합: `EventTypeControllerIntegrationTest`(공개 목록·ETag·304), `AdminEventTypeIntegrationTest`(테스트 트랜잭션 없이: 권한, 추가·수정·순서·삭제, 이름 정리·겹침, 순서의 중복 코드 400, 이름 변경이 행사 응답에 바로 반영, 옛 앱·새 클라이언트 호환, 달력 필터(v1 목록은 MySQL 전용 FIND_IN_SET 이라 H2 에서 못 돌리고, 같은 `EventTypeResolver.filter` 를 단위 테스트로 본다), 구독과 `legacy_match`)
- `EventTypesMigrationTest` (MySQL): 운영 V12 스키마에 11개 유형의 행사·구독을 넣고 마지막 마이그레이션까지. 시드가 단위 테스트 픽스처와 같은지, 값 보존·VARCHAR(30)·`legacy_match` 기본값·외래키·CHECK·이름 UNIQUE·인덱스, 되돌리기(두 번 실행, 지운 기본 유형 다시 넣기)·복원(다른 유형의 대체 유형인 기본 유형은 남김)·정리 스크립트 왕복
- 테스트 DB(H2)는 `TestEventTypeSeeder` 가 V18 의 INSERT 문을 그대로 실행해 같은 기본 유형을 넣는다

## 2026-12-20 (소셜 로그인 방식 확인, 관리자 계정별 비밀번호 실패 한도, 업로드 이미지 형식 확인, 모니터링 포트)

**분류**: fix | feat | config | test

### 작업 내용
- 소셜 로그인(`AuthService.socialLogin`)은 Firebase ID 토큰의 `firebase.sign_in_provider` 가 `google.com`·`apple.com` 일 때만 받는다. 방식은 사용자를 찾기 전에 정하고, 가입한 사용자는 가입할 때 방식(`users.provider_type`)과 같아야 한다. 어긋나면 400
  - 전에는 `provider_id` 로 사용자를 먼저 찾고, 없을 때(새 사용자)만 방식을 봤다. 가입한 사용자의 uid 로 된 토큰이면 커스텀 토큰(`custom`) 등 어떤 방식이어도 토큰을 줬다
  - 카카오(`oidc.kakao`·`oidc.kakao_rest`)도 받지 않는다. 앱은 2026-01 에 카카오 로그인을 내렸고(앱 bfe6874), 지금 앱(Google·Apple)과 웹(Google·Apple) 어디에도 카카오 로그인이나 로그인 방식 연결이 없다. 카카오 가입자 11명(provider_type 0)은 이미 로그인할 수단이 없어 달라지는 게 없다. 운영 사용자 중 provider_type 이 NULL 인 사람은 없다 (2026-12-20 확인)
  - 알 수 없는 방식은 전에 `RuntimeException`(500)이었고 이제 400 이다
- 관리자 로그인: 관리자 계정마다 비밀번호 실패를 `admin_login_failures` 에 남긴다 (V17). 최근 1시간 실패가 10번이면 신뢰 기기 토큰 없이 온 로그인은 비밀번호를 확인하지 않고 틀린 비밀번호와 같은 400 을 준다. 신뢰 기기에서는 비밀번호를 확인해 그대로 로그인한다. 10번째 실패에서 Discord 관리자 로그인 채널로 알린다
  - IP 별 실패(`banned_ips`, 5번이면 차단)는 그대로다. IP 만 세면 IP 를 바꿔 가며 계속 시도할 수 있었다
  - 한도 동안 거절한 요청은 IP 실패로만 센다. 계정 실패로 세면 계속 시도하는 쪽이 있는 한 관리자도 새 기기에서 로그인하지 못한다
- 업로드(`FileStorageService.uploadFile`): 파일 앞부분 서명(JPEG `FF D8 FF`, PNG `89 50 4E 47 0D 0A 1A 0A`, GIF `GIF87a`·`GIF89a`, WEBP `RIFF....WEBP`)으로 형식을 확인한다. 저장 이름은 `{epoch ms}_{UUID}.{서명으로 확인한 확장자}`. 형식·크기·확장자·Content-Type 이 틀리면 400 (전에는 모든 오류를 `RuntimeException` 으로 감싸 500)
  - 전에는 이름 확장자와 요청이 보낸 Content-Type 만 봐서, 이미지가 아닌 내용도 `.png` 등으로 올라가 `/uploads/**` 로 공개됐다. 저장 이름에 올린 파일 이름이 들어갔다
  - `/uploads/**` 응답에 `Content-Security-Policy: default-src 'none'; sandbox` 를 붙였다 (`SecurityConfig`, `DelegatingRequestMatcherHeaderWriter`)
- FCM 발송 실패 로그에서 토큰 앞 20자를 빼고 순번만 남긴다
- promtail: Loki 에 넣기 전에 로그 줄의 `/users/device/{token}` 과 FCM 등록 토큰 형식(`…:APA91…`)을 `***` 로 바꾼다 (docker·syslog 둘 다). cloudflared 가 syslog 에 요청 경로(`dest=`)를 남겨 기기 토큰이 Loki 에 그대로 들어가고 있었다
- docker-compose: Prometheus(9090)·Loki(3100)·node-exporter(9100)·cAdvisor(8081)는 `127.0.0.1` 에만 연다. 컨테이너끼리는 `duit-network-prod` 로 부르므로(Grafana 데이터소스·Prometheus scrape) 바뀌는 것이 없다. Grafana(3000)는 `GRAFANA_BIND_ADDRESS`(기본 127.0.0.1)로 정한다. `GF_SECURITY_ADMIN_PASSWORD=admin` 줄은 뺐다 (Grafana 가 처음 DB 를 만들 때만 쓰는 값)
  - 모니터링 컨테이너는 CD 가 다시 만들지 않는다 (`deploy.sh` 는 app-blue/green 만). `docker/monitoring/*` 도 CD 가 서버로 보내지 않으므로 서버의 `monitoring/promtail.yml` 은 따로 맞춘다

### 운영 반영 (2026-12-20, 서버에서 직접)
- 서버 `docker-compose.yml` 의 Prometheus·node-exporter·cAdvisor 포트를 `127.0.0.1` 로 바꾸고 그 셋만 다시 만들었다 (`docker compose --profile monitoring up -d --no-deps prometheus node-exporter cadvisor`, 백업 `docker-compose.yml.bak-20261220-ports`). Prometheus 데이터는 볼륨이라 남는다
- Loki 는 다시 만들지 않았다. 서버 `monitoring/loki.yml` 이 `path_prefix: /tmp/loki` 라 로그(5개월치)가 볼륨(`/loki`)이 아니라 컨테이너 안에 있어서, 다시 만들면 로그가 없어진다. 바깥에서 3100 으로 오는 접속은 호스트 방화벽(`DOCKER-USER`)으로 막았다 (재부팅하면 풀린다). 로그를 볼륨으로 옮긴 뒤 `127.0.0.1` 로 다시 띄울 예정
- 서버 `monitoring/promtail.yml` 에 기기 토큰 가림 stage 를 넣고 promtail 만 재시작했다 (`-check-syntax` 확인, 백업 `monitoring/promtail.yml.bak-20261220`). syslog 에 남긴 시험 줄이 `/users/device/***` 로 들어가는 것을 확인했다
- Grafana(3000)는 그대로 열어 두었다. Cloudflare Tunnel(`api server`)에 `grafana.dutyit.net` 을 붙이고 Cloudflare Access 로 막은 뒤 `GRAFANA_BIND_ADDRESS` 기본값(127.0.0.1)으로 다시 만들 예정
- 서버의 `monitoring/*` 는 CD 가 보내지 않아 저장소와 내용이 다르다. 저장소 파일을 그대로 덮어쓰지 말고 서버 파일에 필요한 부분만 넣는다

### 기술적 결정
- 소셜 로그인 방식은 허용 목록으로 둔다. 새 방식을 열 때만 `AuthService.SIGN_IN_PROVIDERS` 에 넣는다
- 관리자 계정 한도는 응답을 틀린 비밀번호와 같게 둔다. 다르게 주면 그 관리자 ID 가 있다는 것과 한도에 닿았다는 것이 드러난다. 관리자는 Discord 알림으로 알고, 신뢰 기기로 들어온다
- 업로드 형식은 내용(서명)으로 정하고 확장자도 그것을 따른다. 정적 리소스의 Content-Type 은 확장자로 정해지므로 내용과 Content-Type 이 늘 맞는다

### 테스트
- `AuthServiceUnitTest`: oidc.kakao·oidc.kakao_rest·custom·password·알 수 없는 방식·claims 없음 → 400 이고 사용자를 찾지도 만들지도 않음. 가입한 사용자의 custom 토큰·다른 방식·카카오 가입자 → 토큰 없음
- `AuthControllerIntegrationTest`: 카카오 400(사용자 안 만듦), 가입한 사용자 uid 의 custom 토큰 400, 다른 방식 400, 알 수 없는 방식 400
- `AdminAuthServiceUnitTest`: 계정 실패 기록(관리자·주소), 없는 ID 는 기록 안 함, 10번째에 알림 한 번, 한도면 비밀번호 확인 없이 같은 400(IP 실패만 셈), 신뢰 기기는 로그인, 한도 아래는 그대로
- `AdminAuthControllerIntegrationTest`: 다른 주소 10곳에서 틀린 뒤 새 주소에서 맞는 비밀번호 400, 신뢰 기기 토큰이면 200
- `AdminLoginFailureMigrationTest`(MySQL): V17 테이블·인덱스, 관리자 삭제 시 기록 삭제
- `FileStorageServiceTest`: PNG·JPEG(.jpg 로)·GIF·WEBP 저장, 내용 형식 우선, 파일 이름의 경로 무시, HTML·SVG·WAV·짧은 GIF·빈 파일 거절, 확장자·Content-Type·크기·폴더 400
- `HostControllerIntegrationTest`: 올린 로고를 `/uploads/**` 로 받으면 `image/png` + CSP, 저장 이름 형식, 이미지가 아닌 내용 400
- 전체 `./gradlew test` 1215개 통과 (Docker 필요한 27개는 이 서버에서 건너뜀, CI 에서 돈다)

## 2026-12-20 (봉사 수집: 다 읽지 못한 실행을 실패로, 첫 수집 기록 되돌리기)

**분류**: bugfix | db | test

### 작업 내용
- 운영 첫 봉사 수집(03:18)에서 1365·VMS 를 하나도 읽지 못했는데(위 RestClient 문제) 작업 기록은 성공이었다. 클라이언트가 호출 실패를 `complete=false` 로 넘기고, 수집은 그것을 성공으로 남겼기 때문이다
  - 그 결과: 다음 수집이 주기만큼 밀림(센터 7일, 모집완료 1일, 목록 6시간), VMS 모집완료가 1년치 대신 30일만 읽힘(`closedSince` 가 마지막 성공을 본다), 알림 기준선이 DU-IT 행사 188건만으로 잡힘
- 목록·센터를 다 읽지 못하면 읽은 만큼 반영하고 `VolunteerSyncIncompleteException` 으로 실패를 남긴다 (마감 처리 없음)
- 실패한 작업은 30분 뒤 다시 (`VolunteerSyncState.isDue`). 한도 초과 실패는 클라이언트가 외부를 부르지 않으므로 한도를 쓰지 않는다
- Discord 는 같은 작업이 잇달아 실패하면 처음 한 번만 알린다 (이후는 warn 로그)
- 상세 읽기: 오류가 3번 잇달아 나면 출처 장애로 보고 멈추고, 그 오류들은 공고의 실패 횟수(3번이면 상세 포기)로 세지 않는다. 띄엄띄엄 난 오류만 센다
- V16: 03:36(#206 배포) 전에 성공으로 남은 외부 수집 기록과, 목록 기록이 그 시간대면 알림 기록을 지운다. 배포 뒤 첫 실행이 처음 수집처럼 돈다 (1년치 모집완료, 목록을 다 읽은 뒤 알림 기준선)
- 구독·북마크·봉사 알림은 아직 0건이라(앱 전) 알림 영향은 없었다

### 테스트
- `VolunteerSyncServiceIntegrationTest` (H2, 테스트 트랜잭션 없이, 외부 클라이언트만 MockK, Discord 는 SpykBean): 다 읽지 못한 목록은 실패, Discord 는 연속 실패에 한 번, 알림 기준선은 두 목록을 다 읽은 뒤, 모집완료 1년치 유지, 상세 장애 멈춤. 고치기 전 코드에서 6개 중 5개 실패 확인
- `VolunteerSyncStateTest`: 성공·실패 뒤 다음 실행 때
- `VolunteerSyncStateResetMigrationTest` (MySQL): 운영 모양(03:18 기록 + 04:18 정상 기록) 위에서 V16 이 지울 것만 지운다

## 2026-12-20 (주소 API RestClient 를 이름 지정 주입 전용으로)

**분류**: fix | config | test

### 작업 내용
- `JusoClientConfig.jusoRestClient` 를 `@Bean(defaultCandidate = false)` 로 바꿨다. `@Qualifier(JusoClientConfig.REST_CLIENT)` 로 지정한 `JusoGeocoder` 에만 들어간다
- `RestClientInjectionTest`: `duit.server` 빈 중 `RestClient` 필드를 가진 것을 모두 훑어, `JusoGeocoder` 말고는 주소 API 클라이언트를 받지 않는지 본다

### 원인
- `HospitalJobFetcher`·`AlioJobFetcher`·`V1365Client`·`VmsClient`·`VmsRecruitPageClient`·`DiscordService` 는 생성자에 `restClient: RestClient = defaultRestClient(...)` 를 두고, 주입할 빈이 없을 때 기본값으로 자기 클라이언트를 만든다. #196(→ #202, 2026-12-20 02:33 KST 배포)이 앱의 첫 `RestClient` 빈을 등록하자 Spring 이 그 빈을 이 파라미터들에 넣었다
- 그 결과 병원 공고 요청은 `https://business.juso.go.kr/api/v1/hospital-job-postings` 로 나가 403(`병원 채용 공고 API 인증 실패: 403`), 잡알리오 목록 요청은 `business.juso.go.kr/list` 로 나가 HTML 응답(JSON 파싱 실패, snapshot 불완전)으로 실패했다 (02:39·03:01·03:18). 둘 다 반영을 건너뛰어 기존 공고는 남아 있다. #204(03:12 배포)의 1365·VMS 클라이언트도 같은 경로를 탔다. Discord 는 절대 URL 로 보내 목적지는 그대로였다
- 클래스마다 고치지 않고 빈 쪽에서 막았다

### 기술적 결정
- 외부 연동용 `RestClient` 빈을 새로 만들 때는 `defaultCandidate = false` + `@Qualifier` 로 둔다. 타입만으로 주입되는 `RestClient` 빈이 생기면 기본값 파라미터를 쓰는 클래스가 모두 그 빈을 받는다

### 테스트
- 수정 전 `RestClientInjectionTest` 가 "HospitalJobFetcher 가 주소 API 클라이언트를 받음" 으로 실패하고, 수정 후 통과하는 것을 확인했다

## 2026-12-20 (봉사 피드: DU-IT 봉사 행사 + 1365 + VMS)

**분류**: feature | api | db | test | docs

### 작업 내용
- 1365 자원봉사포털(공공데이터포털 15157582)과 VMS(15077681)의 봉사 공고를 서버가 모아 DB 에 두고, DU-IT 봉사 행사와 함께 카드 하나로 묶은 봉사 피드를 연다. 앱은 행사 경로가 아니라 봉사 페이지에서 따로 모아 본다
- 수집(`VolunteerSyncService`, 10분마다 깨어 때가 된 작업만): 1365 목록 1시간·상세 50분(하루 900건 몫), VMS 목록 6시간·모집완료 하루(처음 1년, 뒤로는 30일)·센터 7일·모집글 페이지 50분, DU-IT 행사 반영·상태·알림 10분. 여러 서버는 DB 임대로 한 곳만 돈다
- 카드 묶기: 같은 봉사의 회차(매주 올라오는 공고)와 출처 간 중복(1365·VMS·DU-IT)을 한 카드로. DU-IT 행사 링크가 1365·VMS 공고면 그 카드에 붙는다
- 규칙 분류 `VolunteerClassifier`: 간호 역량·의료 현장·건강 캠페인·돌봄·기타 + 자격 칩(면허 필요, 학생만, 청소년만, 간호사 우대, 학생 환영, 환자 접촉). 피드의 간호학생만/간호사만/모두 필터는 지원할 수 없는 봉사를 뺀다
- API: 피드(마감·최신·거리순, 커서), 상세(회차·신청 링크·AI 정리·DU-IT 행사), 기관 검색·상세, 북마크, 봉사 구독(키워드·기관·지역 + 자격), 알림(새 카드, 북마크 마감 전날·다시 열림), 운영(수집 상태·수동 실행·숨김·분류 고정·합치기·떼어 내기·서퍼 AI 정리 주고받기)

### 기술적 결정
- 외부 API 는 수집만 부른다. 피드·상세 요청은 DB 만 읽는다 (검색엔진 봇이 외부 호출·AI 비용을 일으키지 않게). 공공데이터포털 오퍼레이션별 일일 한도(1365 1,000·VMS 10,000)는 `external_api_daily_usages` 에서 부르기 전에 예약하고 90% 만 쓴다. 한도 초과 응답이면 그날은 더 부르지 않는다
- 1365 는 Content-Type 에 charset 이 없다 (`application/xml`). 문자열로 받으면 Spring 이 ISO-8859-1 로 읽어 한글이 깨진다 (실제 응답 헤더로 확인). 바이트로 받아 UTF-8 로 읽는다. 동시에 부르면 429 라 1초 간격으로 차례로, XML 에 쓸 수 없는 제어문자(\x01)는 지우고 읽는다
- VMS 목록에는 본문·날짜가 없어 모집글 페이지(`recruitView.do?seq=`)를 jsoup 으로 읽는다 (1초 간격). 담당자 이름·이메일은 읽지 않고 본문 이메일은 `[이메일]` 로 가린다. 연락처는 기관 대표 번호만
- 카드(`volunteer_programs`)는 공고에서 계산한 사본이다. 피드는 조인 없이 한 테이블을 `(listed, recruit_end_date, id)` 등 커서 인덱스로 읽는다. 기관 수는 일괄 UPDATE, 기관 엔티티는 `@DynamicUpdate`
- 애매하면 카드를 묶지 않는다. 잘못 묶여 신청 링크를 잃는 것보다 따로 보이는 것이 낫다. 고칠 때는 관리자 API(합치기·떼어 내기)
- 목록을 빠짐없이 읽었을 때만 빠진 공고를 마감하고, 읽은 수가 모집 중의 절반도 안 되면 마감하지 않고 Discord 로 알린다 (출처 장애로 피드가 비지 않게)
- 알림 폭주 방지: 두 출처 목록을 한 번씩 다 읽은 뒤 처음 한 번은 기준선(그때까지의 카드는 알린 것으로). 올라온 지 3일이 넘은 카드는 알리지 않고, 다시 열림은 7일에 한 번. 상세를 기다리는 카드는 분류가 정해질 때까지 최대 12시간(서버가 처음 본 때부터) 미룬다
- 옛 앱 호환: 앱은 모르는 구독 type·알람 대상을 만나면 목록을 버리거나 빈 칸을 그린다. 봉사 구독·알람은 `includeVolunteer=true` 일 때만 준다. 봉사 푸시는 `volunteerProgramId` 와 함께 DU-IT 행사면 `eventId` 도 실어 옛 앱도 행사로 연다
- AI 는 서버가 부르지 않는다. 서퍼 워커가 `contentKey`(회차 표현을 지운 본문 SHA-256) 단위로 대기열을 받아 정리를 넣는다. 같은 본문의 회차는 한 번만 정리한다 (캐시 적중). 프롬프트 버전이 바뀌면 다시 대기열에 오른다
- 요일·시간대는 아는 회차만 합친다. VMS 목록엔 요일이 없어 "하나라도 모르면 모름" 으로 두면 VMS 회차가 섞인 카드가 요일 필터에 영영 안 나온다
- 첫 수집은 뜬 지 1분 뒤 스케줄러 스레드에서 돈다 (ApplicationReady 에서 돌리면 메인 스레드가 수십 분 묶이고 채용 수집이 밀린다). 첫 바퀴가 임대 기한(40분)보다 길 수 있어 작업마다 임대를 늘린다

### 검증
- 단위: 제목·기관·본문 키, 지역, 분류·자격, 링크, 커서, 1365·VMS 클라이언트(MockRestServiceServer: 목록·상세·429 재시도·한도 초과·키 없음·부분 실패), VMS 모집글 페이지 파서(개인정보 없는 합성 픽스처)
- 통합(H2): 수집·카드 묶기·마감·다시 열림·상세·DU-IT 행사 합치기, 피드 API(필터·정렬·커서·거리순·400), 상세·숨김 404, 북마크, 기관, 운영 API(권한 403/API 키), AI 정리 주고받기, 합치기·떼어 내기, 알림(사유 우선순위·자격·시군구·기준선·상세 대기·마감 전날·다시 열림·푸시 문구), 구독·알람 API 의 includeVolunteer
- MySQL 8.0 (`VolunteerFeedMigrationTest`): 운영 V12 스키마(운영 DB 에서 뜬 DDL, 데이터 없음) 위에 V13~V15 를 Flyway 로 올리고 `ddl-auto: validate` 로 컨텍스트가 뜬다. 같은 DB 에서 피드·알림·AI 정리·합치기 쿼리를 돌리고, 모든 enum 컬럼 길이가 가장 긴 enum 이름을 받는지 본다
- 테스트로 잡은 문제: 1365 한글 깨짐, 회차 제목 키("토요반"·"외래 안내"), 상세 대기 시간 기준, 요일 합치기
- 릴리스 PR CI(UTC 러너)가 03시 KST 에 봉사 테스트 2개를 떨어뜨렸다. 테스트 인스턴스의 `LocalDateTime.now()` 는 `TimeZoneConfig` 가 기본 시간대를 KST 로 바꾸기 전(UTC)에, 픽스처의 `TODAY` 는 바꾼 뒤에 만들어져 0~9시 KST 에는 날짜가 하루 갈린다. 운영 JVM 처럼 테스트 JVM 도 `user.timezone=Asia/Seoul` 로 띄운다 (build.gradle). `TZ=UTC` 로 전체 테스트 통과 확인


### 운영 배포 (2026-12-20)
- #203 → 릴리스 #204 (03:17 KST). V15 적용, DU-IT 봉사 행사 188건이 카드가 됐다. 그런데 1365·VMS 요청이 모두 주소 API 서버로 나갔다 (#196 의 `RestClient` 빈). 다른 세션이 #206 으로 먼저 고쳐 03:36 배포했다. 같은 수정이었던 #207 은 #209 로 main 에 맞췄고, 릴리스 #208 은 닫았다
- 첫 수집이 하나도 못 읽었는데 성공으로 남아 주기·이력 범위·알림 기준선이 어긋났다. #211 → 릴리스 #212 로 고치고 V16 으로 그 기록을 지웠다. 첫 CD 는 이미지 빌드 중 Maven Central 429 로 실패해 다시 돌렸고, 04:09 에 배포했다
- 배포 뒤 첫 실행(04:10): 1365 목록 11회 호출로 8,897건(카드 5,975, 기관 4,136)을 만들고 742건은 버렸다(청소년만 등). 이어서 1365 상세, VMS 센터·목록·모집완료 1년치·모집글 페이지를 읽는다. 알림 기준선은 두 목록을 다 읽은 뒤에 잡는다
- 서퍼 AI 정리(04:16~): 첫 주기 50건 생성·전달, 04:21 까지 127건 0.0099달러(건당 약 0.00008달러, Flex, 입력 캐시 적중 77%). 카드 288 에 요약·정리·근거가 붙고 자격 칩이 AI 값으로 바뀐 것을 운영 API 로 확인했다
- 봉사 구독·북마크·알림은 아직 0건이다 (앱 전)
- VMS 모집글 페이지 읽기가 운영에서 두 번에 한 번 20초 제한 시간으로 실패했다. 컨테이너 안에서 재현: JDK HttpClient 가 vms.or.kr 과의 keep-alive 연결을 다시 쓰면 응답이 오지 않는다 (HTTP/1.1·2, 간격 0초·1초 모두). 같은 곳에서 HttpURLConnection 은 연결을 다시 쓰며 6/6 성공. `VmsRecruitPageClient` 만 `SimpleClientHttpRequestFactory` 로 바꿨다. 공공데이터포털 클라이언트는 같은 문제가 없다 (1365 상세 600/600)
---

## 2026-12-19 (채용공고 위치 검색: 가까운 순·반경, 작업 시작 2026-12-05)

**분류**: feature | api | db | scheduler | test | docs

### 작업 내용
- `GET /api/v1/job-postings` 에 선택 파라미터 추가: `latitude`·`longitude`, `radiusKm`, `field=DISTANCE`. 응답에 `distanceKm`(0.1km 단위, 기준 위치가 없으면 null)
- V13 마이그레이션: `address_locations`(정규화 주소 → UTM-K 정수 좌표, 상태·재시도 시각), `job_posting_locations`(공고 → 주소, 공고 삭제 시 CASCADE)
- `JobPostingLocationScheduler`(prod, 5분 간격): 활성 공고의 근무지를 주소로 매핑하고, 좌표가 없는 주소를 최대 50개씩 도로명주소 검색 API → 좌표제공 API 로 변환한다. 호출 간격 0.3초, 3번 연속 실패하거나 키 오류면 그 회차를 멈춘다
- `WorkAddressNormalizer`: 근무지 원문에서 우편번호·상세주소·참고항목을 떼고 "도로명 + 건물번호" 까지만 남긴다
- `UtmkProjection`: 클라이언트 위경도(WGS84) → UTM-K. pyproj 기준 1m 안
- V14 마이그레이션 + `LocationUsageLog`: 위치정보 이용사실 확인자료. 로그인한 사용자가 위치 조건으로 검색하면 사용자·일시·목적을 남기고(위치 값 제외) 6개월 뒤 지운다. 회원 삭제 시 외래키 CASCADE 로 함께 지워진다

### 기술적 결정
- 좌표 자료는 보안각서상 국외 반출과 인터넷·모바일 표시가 금지돼 있다. 그래서 응답에는 좌표를 넣지 않고 거리만 준다. 기준 위치는 100m 격자에 맞추고, 거리·정렬·커서·반경은 100m 구간으로 다룬다. 좌표는 로그에도 남기지 않는다 (좌표 타입의 `toString()` 이 값을 가림, 외부 호출 예외는 예외 종류만 남김)
- 범위: 지도 영역 검색(sw/ne 위경도)은 한 번 구현했다가 뺐다. 마커를 찍을 수 없어 지도 화면의 쓸모가 적다. 지도 마커(앱이 카카오 SDK 로 주소를 실시간 변환)와 이동 시간 도달권(Valhalla, R5 + KTDB GTFS)은 추후 과제
- 좌표를 미터 정수로 저장해 거리 제곱을 정수로 계산한다. `floor(sqrt(d²)/100)` 이 MySQL·H2·Kotlin 에서 같아 DB 정렬과 애플리케이션 커서가 일치한다
- `JobPosting` 엔티티와 `job_postings` 테이블은 건드리지 않았다. 새 테이블만 추가해 blue/green 전환 중 구 버전과 같이 떠도 문제가 없다
- 주소당 한 번만 API 를 부른다. 같은 주소의 공고는 `address_locations` 한 행을 같이 쓴다. 검색 결과는 건물번호가 같은 것만 받아 엉뚱한 건물로 매칭되는 것을 막는다. 건물번호가 없는 주소(잡알리오의 지역명 목록 등)는 API 를 부르지 않고 `NOT_FOUND` 로 둔다
- 재시도: 주소 없음은 7일 뒤, 일시 오류(E0007 호출 과다, -999)·네트워크 오류는 5분×2^(n-1)(최대 1일) 뒤. API 호출은 DB 트랜잭션 밖에서 한다
- 키가 없으면 스케줄러는 아무것도 하지 않고, 위치 조건 요청은 좌표가 있는 공고가 없어 빈 목록이 된다. 위치 조건이 없는 요청은 이전과 같다
- blue/green 전환 중에는 두 인스턴스의 스케줄러가 함께 돌 수 있다. 같은 주소를 동시에 넣다 유니크 제약에 걸리면 그 실행만 롤백하고 경고를 남긴다. 다음 실행에서 다시 맞추므로 분산 락은 두지 않았다
- 사용자 위치(요청의 위경도)는 저장하지 않는다. 앱 로그·Discord 오류 알림은 경로(`requestURI`)만 남겨 위경도가 들어가지 않는다. nginx 접근 로그는 쿼리 문자열까지 남겨서 위경도를 가리도록 운영 서버 설정을 바꿨다
- 위치정보법 검토(2026-12-19, 현행 조문 2025-10-01 시행본 + 방송통신위원회 해설서 2022.6): 기기 측위 위치는 위치정보이고, 로그인 토큰과 함께 오면 특정 개인을 알 수 있어 개인위치정보다 → 위치기반서비스사업 신고 대상(영리·비영리 불문, 제9조). 운영자가 소상공인·1인 창조기업이면 사업 개시 후 1개월 안에 신고하면 된다(제9조의2). 출시 첫날부터 약관·동의(제19조), 이용사실 확인자료 자동 기록·보존(제16조 제2항, 보호조치 기준 권고 6개월 이상), 목적 달성 시 즉시 파기(제23조)를 지킨다. 이용자가 입력한 주소는 위치정보가 아니다(해설서). 공고 근무지 좌표는 측위 정보도 개인 위치도 아니라 이 법의 대상이 아니다
- 확인자료 기록은 검색(읽기 트랜잭션) 전에 컨트롤러에서 별도 쓰기 트랜잭션으로 한다. 서비스 안에서 REQUIRES_NEW 로 하면 요청 하나가 커넥션 두 개를 잡는다

### 운영 확인 (읽기 전용, 좌표 값은 서버 밖으로 가져오지 않음)
- 2026-12-05 고용24: 활성 공고 주소 517개(중복 제거) 중 514개(99.4%)가 좌표로 바뀜. 나머지 3개는 주소 DB 에 없는 주소. Kotlin 정규화 결과가 측정에 쓴 정규화와 활성 공고 574건 모두 같다
- 2026-12-19 병원(`HOSPITAL`): 주소 125개 중 123개(98.4%). 실패 2개는 `팔용로 158-158`, `창이대로 45-45` 처럼 본번이 부번 자리에 반복된 원본 데이터 문제. 잡알리오(`ALIO`) 8개는 지역명 목록이라 대상이 아니다
- 호출을 몰아서 하면 E0007 이 나서 0.3초 간격을 두었다

### 영향 범위
- main: `JobPostingCursorPaginationParam`, `JobPostingCursor`, `JobPostingSortField`, `JobPostingResponse`, `JobPostingRepositoryImpl`, `JobPostingService`, 신규 `AddressLocation`·`JobPostingLocation`(+Status, Repository), `JobPostingLocationService`, `WorkAddressNormalizer`, `UtmkProjection`, `JobPostingLocationQuery`, `infrastructure/external/juso/*`, `JobPostingLocationScheduler`, `V13__create_job_posting_locations.sql`, 신규 `domain/location/*`(`LocationUsageLog`, `LocationUsagePurpose`, `LocationUsageService`), `LocationUsageRetentionScheduler`, `V14__create_location_usage_logs.sql`, `JobPostingController`, `application.yml`, `docker/docker-compose.yml`
- 테스트: 신규 정규화·투영·100m 처리·파라미터·Geocoder(MockRestServiceServer)·스케줄러·매핑 서비스·API 통합(H2)·MySQL(구간 일치, API)·V13·V14 마이그레이션·이용사실 기록(`LocationUsageLogIntegrationTest`). `EnumColumnLengthTest` 에 `AddressLocationStatus`·`LocationUsagePurpose`
- 문서: `rules/entities.md`, `rules/api-conventions.md`, `rules/work-log.md`

### 운영 배포 (2026-12-20)
- #196 → 릴리스 #202. 첫 CD 는 이미지 빌드 중 Maven Central 429(Too Many Requests)로 실패해 같은 실행을 다시 돌려 02:39 KST 에 배포했다. V13·V14 적용 확인
- 좌표 변환은 배포 직후부터 5분마다 50개씩 돌아 약 1시간 만에 끝났다. 주소 631개 중 618개(97.9%) 찾음, 13개 주소 없음. 도중의 E0007(호출 과다)은 재시도로 모두 풀렸다
- 활성 공고 기준: 고용24 558건 중 554건, 병원 290건 중 283건, 잡알리오 12건 중 0건(지역명만 있음). 합계 860건 중 837건
- 운영 API 확인: 서울시청 기준 반경 3km 8건(최대 0.9km), 반경 10km 42건(최대 9.9km), 가까운 순 정렬·다음 페이지 커서 정상, 잘못된 좌표 400, 응답에 좌표 필드 없음, nginx 로그는 `?[location-omitted]`

### 테스트
- CI 와 같은 조건(`CI=true`, Docker 있음): 1,073 tests, 0 failures, 건너뜀은 V1 목록 비활성 2개뿐 (2026-12-20, 최신 dev 기준)
- MySQL 8 Testcontainers: 거리 구간 계산이 애플리케이션과 같은지(구간 경계 ±1 값 6,000개 + 무작위 3,000개, 운영 쿼리처럼 바인딩 파라미터), API 가까운 순·커서·반경, V13 마이그레이션(FK CASCADE, 주소 유니크)
- 운영 스키마(V12 적용 상태 DDL·Flyway 이력, 데이터 없음)의 MySQL 8.0.43: Flyway 가 V13·V14 만 적용, `ddl-auto: validate` 로 기동, 채용공고·위치·회원 테스트 211개 통과
- 롤백: 운영 버전(main `de051f1`)을 V13 적용 DB 로 기동 → 채용공고 API 테스트 74개 통과 (Flyway 가 V13 를 미래 버전으로 무시)

---

## 2026-12-20 (DB 백업을 호스트 타이머로 옮기고 암호화해 저장)

**분류**: ops | docs

### 작업 내용
- compose 의 `db-backup` 서비스(`fradelg/mysql-cron-backup`)를 뺐다. 이 컨테이너는 `/home/vagom/backups/mysql` 에 평문 gzip 덤프를 남겼다
- 백업은 호스트의 `duit-mysql-backup.timer` 가 매일 04:00 KST 에 `scripts/backup/duit-mysql-backup` 을 돌린다. `mysqldump | gzip | age -R recipients.txt` 로 바로 암호화해 `/var/backups/duit-mysql/*.sql.gz.age` (root 700) 에 쓰고 최근 7개를 남긴다. 실패하면 Discord 에러 웹훅으로 알린다
- 설치·복원·키 교체 방법은 `scripts/backup/README.md`

### 기술적 결정
- 서버에는 age 공개키만 두고 복호화 키는 서버 밖에 둔다. 서버의 파일만으로는 백업을 열 수 없다
- 이미지가 암호화를 지원하지 않아 컨테이너를 고치는 대신 호스트 타이머로 옮겼다. 덤프가 파이프로 바로 암호화되어 평문이 디스크에 닿지 않는다
- DB 접속 정보는 앱과 같은 `.env` 에서 읽는다. 컨테이너의 `MYSQL_ROOT_PASSWORD` 는 처음 만들 때 값이라 비밀번호를 바꾸면 어긋난다. 비밀번호는 `docker exec -e MYSQL_PWD` 로 넘겨 명령줄에 나타나지 않는다
- CD 는 `scripts/deploy.sh`, `scripts/switch-traffic.sh`, compose 만 복사한다. 백업 파일은 서버에 직접 설치한다 (`deploy.sh` 는 blue/green 프로필만 다뤄 컨테이너 제거와는 무관)

### 배포 (2026-12-20)
1. 서버에 `age` 를 설치하고 스크립트·유닛·공개키를 넣었다. 첫 실행 백업(`202612191659`, 파일 이름은 호스트 시간대 UTC)을 서버 밖에서 복호화해 gzip 무결성, `Dump completed`, 21개 테이블을 확인했다
2. 기존 평문 덤프 7개는 암호화해 같은 디렉터리로 옮겼다 (원본 해시와 복호화 해시 일치 확인, 보관 개수를 넘은 12-13 덤프는 첫 실행 때 지워졌다). 평문은 지웠고 `db-backup` 컨테이너는 내렸다
3. #199 → #200 머지, CD 02:25 KST (green). 서버의 compose 에서 `db-backup` 이 빠진 것과, 설치한 스크립트·유닛·공개키가 main 과 같은 것을 해시로 확인했다. 헬스체크 UP

---

## 2026-12-19 (관리자 로그인 2단계 인증, 관리자 토큰 분리)

**분류**: feature | security | api | test | docs

### 작업 내용
- 관리자 토큰 분리: 관리자 로그인으로 주는 JWT 에 `admin: true` 를 담아 `ROLE_ADMIN` 을 준다. 관리자 API(`@RequireAdmin`, `AdminAccess`)는 이 토큰만 받는다. 전에는 관리자인 사용자의 소셜 로그인 토큰으로도 관리자 API 를 쓸 수 있어서, 관리자 로그인에 2단계 인증을 붙여도 소셜 로그인으로 돌아갈 수 있었다
- 2단계 인증: 비밀번호가 맞아도 신뢰 기기가 아니면 관리자 전용 Discord 채널(웹훅)로 6자리 인증 코드를 보내고, `POST /api/v1/admin/auth/login/verify` 로 코드를 확인해야 관리자 토큰을 준다. 확인한 브라우저에는 기기 토큰을 줘서 30일 동안 코드를 건너뛴다. 규칙은 `api-conventions.md` "관리자 로그인 (2단계 인증)"
- 관리자 로그인 알림은 관리자 토큰을 줄 때마다 방식(비밀번호만·신뢰 기기·인증 코드 확인)과 함께 보낸다. 2026-12-18 에 넣은 관리자 사용자의 소셜 로그인 알림은 소셜 로그인이 관리자 권한을 주지 않게 되어 뺐다 (`AuthService`·`AuthController` 를 그 전으로 되돌림)
- 개발용 토큰 발급(`DevAuthController`, prod 제외)은 사용자 토큰만 준다. 로컬에서 관리자 API 를 쓰려면 관리자 로그인을 한다 (local 프로필은 인증 코드가 기본으로 꺼져 있다)

### 기술적 결정
- 처음 안은 새 IP 에서 로그인하면 Discord 메시지의 예/아니오/차단 버튼으로 승인하는 방식이었다. 버튼 클릭을 받으려면 상호작용을 받는 Discord 앱(서명을 검증하는 공개 엔드포인트나 상시 게이트웨이 연결)이 있어야 한다. 채널에 코드를 보내고 로그인 화면에 입력하게 하면 지금 쓰는 웹훅으로 충분하다 (운영자 결정). 공격자가 로그인한 순간 관리자가 무심코 승인하는 일도 없다
- 신뢰 단위는 IP 가 아니라 브라우저(기기 토큰)다. 관리자의 IP 는 자주 바뀌고, 같은 IP 라고 같은 사람인 것도 아니다
- 기기 토큰은 쿠키가 아니라 localStorage 와 요청 본문으로 주고받는다. duit-admin(`duit-admin.vercel.app`)과 API 가 다른 사이트라 SameSite 쿠키는 보내지지 않고, `SameSite=None` 쿠키를 쓰려면 CORS credentials 설정까지 바꿔야 한다
- 코드 확인은 요청 행을 `PESSIMISTIC_WRITE` 로 잠근다. 같은 확인 토큰으로 코드를 동시에 여러 번 보내도 시도 제한(5번)을 넘지 못한다. 틀린 코드는 `noRollbackFor` 로 시도 수를 남기고 IP 로그인 실패로도 센다 (차단 버튼 대신)
- 인증 코드는 커밋 뒤 비동기로 보낸다 (D-023 과 같은 방식). 요청 행이 저장되기 전에 코드가 도착하지 않고, 로그인 응답이 Discord 를 기다리지 않는다
- 인증 코드를 켠 채 웹훅이 없으면 앱이 뜨지 않게 했다. 뜨더라도 아무도 관리자 로그인을 못 한다. 배포 스크립트는 새 컨테이너가 헬스체크에 실패하면 이전 컨테이너를 그대로 두므로 운영은 멈추지 않는다
- Discord 장애 대비(예비 코드 등)는 운영자 결정으로 두지 않았다. 장애 때는 `ADMIN_LOGIN_CODE_ENABLED=false` 로 잠시 끈다
- 배포 전에 받은 관리자 토큰(`admin` claim 없음)은 배포 뒤 관리자 API 에서 403 이다. 관리자는 한 번 다시 로그인한다

### 배포 (2026-12-19)
1. 운영 `.env` 에 `DISCORD_ADMIN_LOGIN_CODE_WEBHOOK_URL` 을 넣었다 (백업 `.env.bak-20261219-132409`, 파일 권한 `root:root 644` 그대로). 웹훅 이름은 `로그인코드`
2. 서퍼: 행사 작업(등록·수정·승인·철회·동기화)은 API 키를 먼저 써서 그대로다. 서퍼 웹의 DU-IT 관리자 화면(목록·해제)만 화면을 열 때마다 관리자 로그인을 했다. 그대로 두면 배포 뒤 이 화면이 토큰을 받지 못하고, 열 때마다 인증 코드가 가며 코드 요청 한도도 줄어든다. `secrets-duit` 는 서퍼 운영자 로그인이기도 해서 뺄 수 없다. 그래서 서퍼를 고쳤다: 화면을 열기만 해서는 코드를 요청하지 않고, "인증 코드 받기" 를 누르면 요청한 뒤 코드를 입력받는다. 관리자 토큰과 기기 토큰은 서퍼 웹 프로세스 메모리에만 두고, 웹을 다시 시작하면 코드를 다시 받는다. 지금 서버와도 동작해서 서버보다 먼저 배포했다 (2026-12-19 23:41 KST, 서퍼 `0d02b671`, 기록은 서퍼 `docs/operations/duit-admin-login-code-2026-12-19.md`)
3. 서버: #197 머지, CD 23:45 KST (blue). V12 적용, 컨테이너에 웹훅 env 가 있는 것과 시작 로그에 오류가 없는 것을 확인했다. 서퍼 API 키로 승인 대기 행사 목록 200, 관리자 계정 API 403 (API 키를 받지 않는 곳), 서퍼 큐 작업도 401/403 없이 돌았다
4. duit-admin 은 klaus9267/duit-admin PR #2 가 배포될 때까지 로그인할 수 없다. 문제가 생기면 `ADMIN_LOGIN_CODE_ENABLED=false` 로 비밀번호만 받게 되돌릴 수 있다 (관리자 토큰 분리는 그대로)

### 검증
- `AdminAuthServiceUnitTest`: 인증 코드 요청과 발송 내용(DB 에는 원문 없음), 코드를 끈 경우, 신뢰 기기(유효·만료·다른 관리자·모르는 토큰), 비밀번호가 틀리면 기기 토큰을 보지 않음, 요청 수 제한, 코드 확인 성공·틀림(남은 횟수, IP 실패)·마지막 시도·소진·만료·재사용·모르는 토큰·차단 IP, 웹훅 없이 시작 거부
- `AdminAuthControllerIntegrationTest`: 로그인 → 코드 확인 → 관리자 API 200, 기기 토큰으로 코드 생략, 틀린 코드 400 뒤 맞는 코드 통과, 재사용 400, 형식이 틀린 코드는 시도로 세지 않음, 확인 토큰으로는 관리자 API 401, 관리자 사용자의 소셜 로그인 토큰으로는 관리자 API 403
- `JwtTokenProviderTest`(관리자 토큰의 `ROLE_ADMIN`·별도 유효 시간), `AdminAccessTest`, `AdminAuthorizationInterceptorTest`(사용자 토큰 403), `AdminLoginCodeSenderTest`(커밋 뒤 전송, 롤백이면 보내지 않음)
- 관리자 API 를 부르는 통합 테스트는 `adminAuthHeader` 로 바꿨다
- 전체 테스트 1013개 통과 (건너뜀 20개는 기존과 같음)
- V12 를 MySQL 8.0.46 에서 확인했다: Hibernate 가 만든 기존 스키마에 V12 를 적용한 뒤 `ddl-auto: validate` 로 앱 컨텍스트가 뜬다 (컬럼 타입을 일부러 틀리면 실패하는 것도 확인). `admins` 행을 지우면 두 테이블의 행도 지워진다

---

## 2026-12-19 (행사가 남지 않은 주최 자동 삭제, 운영 테스트 데이터 정리)

**분류**: feature | test | docs | ops

### 작업 내용
- 행사 일괄 삭제(`DELETE /api/v1/events/batch`)와 행사 수정(`PUT /api/v1/events/{eventId}`)에서 빠진 주최에 남은 행사가 없으면 그 주최를 지운다 (`HostService.deleteHostsWithoutEvents`). 로고 파일도 지우고, 주최 목록 캐시(`hosts`)는 실제로 지운 주최가 있을 때만 비운다
- 구독자가 있는 주최는 남긴다. 지우면 사용자의 주최 구독이 사라지고, `subscriptions.host_id` 외래키에 걸려 행사 삭제까지 함께 실패한다
- 주최 API(`POST /api/v1/hosts`)로 따로 만든 주최는 행사가 없어도 그대로 둔다. 정리 대상은 행사에서 연결이 끊긴 주최뿐이다

### 기술적 결정
- 정리는 행사 삭제·수정과 같은 트랜잭션에서 한다. 행사 없는 주최를 주기적으로 쓸어 담으면 행사 등록 전에 미리 만든 주최까지 지운다
- 남은 행사·구독 확인은 `HostRepository.findAllWithoutEventsAndSubscriptions` 쿼리 하나로 한다. JPQL 이라 Hibernate 가 조회 전에 방금 지운 `event_hosts` 를 flush 한다 (통합 테스트로 확인)
- 서퍼는 AI 가 고른 주최 id 를 저장해 두었다가 나중에 행사를 등록하므로, 그사이 주최가 정리되면 그 id 로 등록할 때 404 가 난다. 서퍼가 기존 주최를 보낼 때는 `hostId` 와 `hostName` 을 같이 보낸다 (분류 결과 자동 등록, 검토 화면 등록). 그래서 레거시 입력에서 `hostId` 의 주최가 없으면 `hostName` 으로 찾거나 만들게 했다. 서퍼는 고치지 않았다. 서퍼가 `hostId` 만 보내는 곳(기존 행사의 주최 유지, 근거 갱신)은 방금 읽은 행사의 주최라 정리될 수 없다

### 운영
- 운영 DB 에 남아 있던 테스트 행사 47건(id 1108~1154, PENDING)과 테스트 주최 8개(id 403~410)를 관리자 API 로 지웠다. 삭제 전 행·파일 백업은 운영 서버 `/home/vagom/test-data-backup-20261219` (700)
- 정리 뒤 운영 주최 297개는 모두 행사가 하나 이상 있다
- 배포 (2026-12-19 20:51~20:57): #190 머지 후 CD 의 `Sync deployment assets to server` 가 `connection reset by peer`(운영 sshd `MaxStartups`)로 한 번 실패해 실패한 job 만 다시 돌렸다. 배포 뒤 blue 가 healthy, Swagger 에 새 설명이 보이고, 행사 없는 주최 0개, 기동 뒤 ERROR 로그 없음
- 이름 대체 배포 (2026-12-19 21:32~21:36, #193): CD 한 번에 성공. 배포 뒤 green 이 healthy, Swagger 의 `hostName` 설명 갱신, 기동 뒤 ERROR 로그 없음. 서퍼는 바꾸지 않았다

### 검증
- `HostServiceUnitTest`: 행사·구독이 없는 주최만 로고와 함께 지우고 지운 수를 돌려준다, 빈 입력이면 조회하지 않는다
- `EventServiceUnitTest`: 행사 삭제 뒤 그 행사들의 주최를 정리에 넘긴다, 수정에서는 빠진 주최만 넘긴다
- `EventControllerIntegrationTest`: 마지막 행사를 지우면 주최도 삭제, 구독자가 있는 주최는 유지, 다른 행사가 남은 주최는 유지, 수정으로 빠진 주최는 삭제
- 이름 대체: `EventServiceUnitTest`(없는 `hostId` + 이름이면 이름으로, 있는 `hostId` 면 이름을 보지 않음), `EventControllerIntegrationTest`(없는 `hostId` + 이름이면 201, 없는 `hostId` 만이면 404). 전체 테스트 978개 통과 (건너뜀 20개는 기존과 같음)
- 전체 테스트 974개 통과 (건너뜀 20개는 기존과 같음)

---

## 2026-12-18 (운영 도구 API 키, 관리자 로그인 알림, 승인 대기 행사 조회 정리)

**분류**: feature | api | ops | test | docs

### 작업 내용
- 운영 도구 API 키: 듀잇 서퍼가 관리자 계정으로 로그인해 토큰을 받아 쓰던 것을 API 키로 바꾼다. `ApiKeyAuthenticator` 가 `SERVICE_API_KEYS` 의 해시와 맞춰 `ServiceClient` 로 인증하고, 관리자 기능 가운데 `@RequireAdmin(allowApiKey = true)` 만 연다 (행사 등록·승인·수정·삭제). 회원·관리자·주최 관리는 관리자 로그인 전용으로 남긴다. 관리자 판단은 `AdminAccess` 로 모았다 (`AdminAuthorizationInterceptor`, 행사 조회)
- 관리자 로그인 알림: 관리자 ID 로그인, 그리고 관리자인 사용자의 소셜 로그인이 성공하면 Discord 로 관리자 ID·사용자·방식·접속 주소·User-Agent·시각을 보낸다. 로그인 응답을 기다리게 하지 않도록 비동기로 보낸다
- 승인 대기 행사: v2 목록의 `PENDING` 필터와 v2 상세의 승인 대기 행사를 관리자·API 키 전용으로 했다. 앱(ACTIVE·FINISHED 만 씀)과 웹은 영향이 없다. 서퍼의 중복 확인·승인 전 조회는 API 키를 붙여 계속 본다
- v1 목록 북마크 필터: `isBookmarked=true` 의 북마크 조인 조건을 현재 사용자로만 묶었다. 비로그인이면 빈 목록이다. 비로그인 전체 목록에서 행이 북마크 수만큼 불어나던 조인도 함께 줄었다 (운영 기준 2118행 → 874행, 결과는 DISTINCT 라 같음)
- 접속 주소: 관리자 로그인 실패 집계와 로그인 알림은 `ClientIpResolver` 로 구한 주소를 쓴다. 운영 앞단(Cloudflare Tunnel → nginx) 구성에 맞췄다 (규칙은 `api-conventions.md` 인증 패턴)
- 운영 compose 의 앱 포트(8080·8082)를 `127.0.0.1` 에만 열었다. 앞단 nginx 만 앱에 붙는다. CD 가 저장소의 `docker/docker-compose.yml` 을 배포마다 복사하므로 저장소도 같이 바꿨다

### 기술적 결정
- API 키는 JWT 와 같은 `Authorization: Bearer` 로 받는다. 서퍼의 기존 요청 코드를 그대로 쓰고, JWT 검증에 실패한 값만 키 해시와 비교한다. 서버 설정에는 SHA-256 해시만 두어 env 가 새도 키 원문은 드러나지 않는다. 비교는 `MessageDigest.isEqual`
- 키 하나에 기능 목록을 붙이는 권한 모델은 두지 않았다. 쓰는 쪽이 서퍼 하나라 `allowApiKey` 플래그로 충분하다. 쓰는 쪽이 늘면 `ServiceClient` 에 범위를 둔다
- Tomcat `RemoteIpValve`(`server.forward-headers-strategy`)는 쓰지 않았다. `X-Forwarded-Host`·`X-Forwarded-Proto` 까지 믿게 되어 주소 생성(`BASE_URL` 대신 요청 기반)에 번질 수 있다. 접속 주소가 필요한 곳(관리자 로그인 두 곳)만 `ClientIpResolver` 를 부른다
- 승인 대기 상세는 403 대신 404 로 답한다. 앱 딥링크가 이미 승인 대기 상세를 없는 행사로 처리하고 있어 그 동작에 맞췄다

### 운영
- 운영 nginx 를 `127.0.0.1:80`/`[::1]:80` 에만 열고(cloudflared 가 로컬로 붙음), `CF-Connecting-IP` 를 실제 주소로 삼아 `X-Forwarded-For` 를 `$remote_addr` 하나로 넘기게 했다 (백업 `/etc/nginx/nginx.conf.bak-20261218`). `nginx -s reload` 는 listen 주소가 바뀌면 bind 에 실패하므로 `systemctl restart nginx` 로 바꾼다
- 배포 (2026-12-18 02:18~02:26): 운영 `.env` 에 `SERVICE_API_KEYS`(서퍼 키 해시)·`DISCORD_ADMIN_LOGIN_WEBHOOK_URL` 을 먼저 넣고 (백업 `.env.bak-20261218-keys`), 서퍼 워커를 멈춘 채 #187 을 배포한 뒤 서퍼에 키를 넣어 새 릴리스로 띄웠다. 키 없이 읽으면 승인 대기 행사가 404 라서, 서퍼가 방금 제보한 행사를 지워진 것으로 볼 수 있기 때문이다
- 운영 `.env` 는 `root:root 644` 로 둔다. `deploy.sh` 가 sudo 없이 `docker compose` 를 실행해 vagom 이 읽어야 한다
- CD 의 scp 단계가 두 번 `connection reset by peer` 로 실패했다. 운영 sshd 가 인터넷 스캔 때문에 `MaxStartups` 제한에 걸린 동안이었다 (journal 의 `exited MaxStartups throttling`). 실패한 job 만 다시 돌리면 된다
- 배포 뒤 확인: 비로그인 승인 대기 목록 401·상세 404, 서퍼 키로는 200, 키로 회원·관리자·본인 정보는 403, 비로그인 `isBookmarked=true` 0건, 앱 포트는 `127.0.0.1` 에만 열림

### 검증
- `ClientIpResolverTest`, `ApiKeyAuthenticatorTest`, `AdminLoginAlertTest`, `JwtAuthenticationFilterTest`(API 키), `AdminAuthorizationInterceptorTest`(API 키 허용·거부)
- `EventPendingAccessIntegrationTest`: 승인 대기 목록·상세의 비로그인·일반 사용자·관리자·API 키 응답, API 키로 승인 가능, 회원 목록·관리자 해제·본인 정보 403
- `AdminAuthControllerIntegrationTest`: 프록시를 거친 요청은 프록시가 붙인 주소로 실패를 세고, 프록시를 거치지 않은 요청은 접속 주소로 센다
- 기존 v2 승인 대기 필터 테스트는 API 키를 붙여 부른다. 전체 테스트 966개 통과 (건너뜀 20, 기존과 같음)

---

## 2026-12-16 (병원 공고 노출 시작, 부서별 공고 중복 판정)

**분류**: bugfix | ops | test | docs

### 작업 내용
- 운영 `.env` 에 `HOSPITAL_JOBS_API_TOKEN` 을 넣고 다시 띄웠다 (백업 `.env.bak-20261216`). 첫 수집에서 병원 공고 207건을 받아 활성 203건 중 189건이 목록에 보이고, 14건은 고용24·잡알리오와 겹쳐 숨었다
- 첫 수집은 모든 공고가 새 공고라 "간호사" 키워드 구독자 4명에게 알림이 한꺼번에 쌓였다. 푸시는 조용한 시간 뒤 사용자당 1건이다. 새 출처를 켤 때는 첫 수집 알림을 어떻게 할지 먼저 정한다
- 같은 병원의 부서별 공고가 잘못 숨던 문제: "동군산병원 간호부 간호사(경력직)" 이 고용24 "QPS부 간호사" 와 묶였다. 병원명과 마감일이 같아 제목 유사도만으로 기준을 넘었다. 수집 출처가 다른 공고의 짝으로 알려 준 원본은 제목 규칙에서 뺀다 (`JobSyncWriter.refreshDuplicates`)
- 한 병원의 여러 목록에 올라온 같은 공고 14건이 따로 보이던 문제는 서퍼에서 고쳤다

### 검증
- `JobSyncWriterTest` 에 부서별 공고 사례 추가 (수정 전 코드에서 실패 확인), `domain.job` 테스트 통과

---

## 2026-12-15 (병원 채용 페이지 공고 수집)

**분류**: feature | api | db | test | docs

### 작업 내용
- 세 번째 채용 출처 `SourceType.HOSPITAL`(병원 채용 페이지). 듀잇 서퍼가 대학병원·종합병원 채용 페이지에서 간호사 공고를 읽고 모델 검토를 거쳐 `GET /api/v1/hospital-job-postings` 로 내준다. `HospitalJobFetcher` 가 이 API 를 Bearer 토큰으로 읽어 기존 동기화 흐름(고용24 → 잡알리오 → 병원)에 태운다. 앱·웹은 기존 채용공고 API 로 그대로 받는다
- 응답 검사: 스키마 버전(`hospital-job-postings-api.v1`)이 다르면 실패로 알린다 (Discord). 401·403 은 재시도 없이 실패, 그 밖의 4xx 는 경고만 남기고 건너뛰고, 5xx·네트워크 오류는 두 번 더 시도한다. 받은 ETag 를 기억해 `If-None-Match` 로 묻고 304 면 직전 응답을 다시 쓴다. 토큰이 비어 있으면 경고만 남기고 건너뛴다
- snapshot 완전성: 서퍼가 `complete=false`(목록이 잘렸거나 12시간 넘게 수집이 없음)를 주거나, ID 가 형식에 맞지 않거나 겹치면 불완전 snapshot 으로 보고 누락 공고 비활성화를 건너뛴다. ID 는 맞는데 다른 값(제목·주소·병원 이름·`visibleUntil`)을 읽지 못한 공고는 이번에 갱신하지 않되 활성 ID 로 남겨 내리지 않는다. 그 공고 하나 때문에 나머지 공고의 정합화가 멈추지 않게 하려는 것이다. 다만 `visibleUntil` 이 읽히고 오늘보다 앞이면 내려간 공고라 활성 ID 로 남기지 않는다
- 게시 중단: 병원이나 저작권자가 게시 중단을 요청하면 서퍼 운영자가 공고(또는 병원 전체)를 내리고, 서퍼 응답의 `withdrawn`(공고 ID 목록)에 실린다. `HospitalJobFetcher` 가 이를 `JobFetchBatch.removedExternalIds` 로 넘기고, `JobSyncWriter` 가 snapshot 완전성과 상관없이 해당 공고를 지운다. 공고를 가리키는 알람은 먼저 지우고(외래 키), 북마크·첨부·키워드는 공고와 함께 지워진다. 같은 ID 가 공고 목록에도 오면 지우는 쪽을 따른다. 지우기는 급감 감지보다 먼저 해서, 한 병원의 공고가 한꺼번에 내려가도 급감 알림이 울리지 않는다
- 서퍼는 최근 30일 안에 내려간 공고도 `visibleUntil` 을 내려간 전날로 해서 함께 보낸다. 비활성화 가드(불완전 snapshot, 절반 넘게 빠짐)와 상관없이 upsert 만으로 내려간다
- 길이: 길이를 정하지 않은 VARCHAR(255) 컬럼(`emp_tp_nm`·`collect_psncnt`·`sal_tp_nm`·`enter_tp_nm`·`corp_nm`)에 들어갈 값은 255자로 자른다. 한 공고가 길면 MySQL 이 동기화 트랜잭션 전체를 되돌리기 때문이다. 주소(`dtl_recr_cont_url`·`home_pg`)는 1000자를 넘으면 버리고, 공고 주소가 없으면 목록 주소를 쓴다
- 모집인원: 웹은 `collectPsncnt` 뒤에 "명"을 붙이고 앱은 숫자일 때만 붙인다. 병원 공고 원문("8명: 촉탁 6명, 단시간 2명", "0명")을 그대로 넘기면 웹에 "명명"이나 "0명"이 보여서, 잡알리오처럼 1 이상의 숫자만 넘긴다. 처음 나오는 "N명"을 쓰고, 0명·00명·O명·○명 같은 자리표시는 null 로 둔다 (웹은 "원문 확인 필요")
- 주소: `java.net.URI` 가 받지 않는 문자(`|`·`{`·`}`·`[`·`]`·공백·짝 없는 `%` 등)가 경로나 쿼리에 있으면 퍼센트 인코딩해 받는다. 서퍼도 RFC 3986 형식으로 보내지만 서버에서 한 번 더 맞춘다
- 중복 판정 일반화: 출처마다 앞선 출처 전부와 비교한다 (잡알리오 → 고용24, 병원 → 고용24·잡알리오). 병원 공고가 잡알리오 공고와 겹치고 그 잡알리오 공고가 고용24 공고와 겹치면 `duplicateOfId` 는 고용24 공고를 가리킨다. 비교 대상은 목록에 보일 수 있는 간호 공고로 한정했다 (`JobPostingListing.nurseTarget`). 고용24 간호조무사 공고와 겹쳤다고 병원 공고가 숨는 일을 막는다
- 서퍼가 알려 주는 같은 공고 후보(`sameAsDuitPostingIds`)를 `duplicate_hint_ids`(V11)에 저장해 판정에 먼저 쓴다. 기간(마감일 차이 7일, 마감일이 없으면 등록일 차이 30일)과 시도가 맞을 때만 따른다
- 규칙 판정(`JobPostingDuplicateMatcher`)에 시도 조건을 더했다. 두 공고의 근무지 시도를 모두 알 때 다르면 같은 공고가 아니다 (`Province`. 광주·전남은 한 묶음, 잡알리오의 여러 지역 목록은 모름으로 본다)
- 회사: 이름이 같은 병원이 지역마다 있다 (예: 중앙병원). 주소를 아는 프로필은 같은 시도이거나 주소를 모르는 동명 회사에만 잇고, 없으면 새 회사를 만든다. 사업자번호 없이 이름으로 이은 프로필(잡알리오·병원)은 사업자번호로 확인된 회사 정보를 덮지 않고 빈 칸만 채운다
- 고용형태 필터에서 임시직을 계약직(CONTRACT)으로 본다. 병원 공고는 `empTpCd` 가 없어 이름으로 맞춘다
- Swagger 설명, `rules/entities.md`·`rules/api-conventions.md` 에 병원 공고 필드 매핑과 노출 규칙을 적었다

### 기술적 결정
- 서버가 병원 사이트를 직접 긁지 않고 서퍼를 거친다. 병원마다 목록 구조가 달라 파싱 규칙을 모델이 만들고 검토하는 과정이 필요하고, robots.txt·요청 간격·재시도 같은 수집 정책을 한곳에서 지키기 위해서다. 서버는 서퍼 API 를 공공 API 와 같은 출처 하나로 다룬다
- 우선순위는 고용24 > 잡알리오 > 병원. 고용24·잡알리오는 기관이 직접 올린 구조화 데이터라 필드가 더 정확하다. 이미 있는 공고와 같은 병원 공고는 숨기고, 병원 페이지에만 있는 공고만 새로 보여 준다
- 서퍼의 힌트를 그대로 믿지 않는다. 대조는 모델 판단이라 틀릴 수 있고, 틀리면 멀쩡한 공고가 목록에서 사라진다. 힌트 공고가 우선 출처의 활성 간호 공고가 아니거나 기간·시도 조건을 넘지 못하면 버리고 규칙 판정으로 간다
- `duplicate_hint_ids` 는 별도 테이블 대신 VARCHAR(500) 컬럼에 쉼표로 둔다 (`LongSetConverter`, 최대 20개). 공고당 몇 개뿐이고, 판정할 때 후보와 함께 한 번에 읽기만 한다
- 병원 공고의 `regionCd` 는 시도 코드 2자리다. 근무지역 필터가 고용24 시군구 코드의 앞자리로 고르므로 따로 분기하지 않아도 걸린다
- 배포를 두 단계로 나눈다. HOSPITAL 공고가 DB 에 들어간 뒤 이전 버전 서버가 그 행을 읽으면 enum 변환에 실패한다. 그래서 1단계는 토큰 없이 배포해 blue-green 전환을 끝내고, 2단계에서 토큰을 넣고 다시 배포한다
- 마감을 모르는 병원 공고(`receiptCloseDt` null)는 마감 필터(`closeTypes`)에 걸리지 않는다. 고정 마감 공고로 보이게 하지 않기 위해서다
- 게시 중단 공고는 비활성이 아니라 삭제한다. 비활성 공고도 상세 조회·북마크 목록에서는 보이므로, 복제·전송을 멈추려면 행을 지워야 한다. 듀잇에서 직접 지워도 다음 동기화에 서퍼가 다시 보내므로 중단은 서퍼에서 한다 (서퍼 `docs/operations/hospital-jobs-2026-12-15.md`). 서퍼가 되살리면 새 공고로 다시 들어온다
- 회사 이름은 심평원 요양기관명이라 고용24 회사명(예: 법인명이 붙은 이름)과 다를 수 있다. 다르면 회사가 따로 생겨, 고용24 회사를 구독한 사용자는 그 병원 공고 알림을 받지 못한다. 이름을 억지로 맞추면 다른 병원을 잇는 위험이 더 커서 두었다

### 구버전 클라이언트 호환
- 앱(1.5.0~)은 모르는 `sourceType` 이면 고용24 링크를 만들지 않고 `dtlRecrContUrl` 로 원문을 연다. 병원 공고는 병원 사이트의 공고 주소로 열린다. 기존 필드의 타입과 null 여부는 그대로다 (`company` 는 객체, `collectPsncnt` 는 문자열)
- 웹은 모르는 `sourceType` 을 null 로 읽고 중립 문구("공고 원문에서 지원하기")를 쓴다. 병원 출처 문구는 duty-it-web PR 에서 더한다
- V11 컬럼은 NULL 허용이라 전환 중 이전 버전 서버의 insert 를 막지 않는다 (`JobPostingDuplicateHintMigrationTest`)

### 검증
- 전체 테스트 932개 통과 (실패 0, 건너뜀 2, MySQL Testcontainers 포함)
- 새 테스트: `HospitalJobFetcherTest`(매핑, 마감·활성, 게시일 보정, 잘못된 항목·`complete=false` 의 불완전 처리, 기한이 지난 읽지 못한 공고, 게시 중단 목록, ETag/304, 토큰 없음, 401 재시도 없음, 5xx 재시도, 스키마 불일치), `JobSyncWriterIntegrationTest` 게시 중단(북마크·알람과 함께 삭제, 급감 감지 제외, 불완전 snapshot 에서도 삭제), `ProvinceTest`, `JobPostingDuplicateMatcherTest`(힌트 기간·시도·순서), `JobSyncWriterTest`(병원 → 잡알리오 → 고용24 루트, 기간 밖 힌트 무시), `JobSyncWriterIntegrationTest`(힌트·규칙 판정 후 목록, 제주·서울 동명 병원, 사업자번호 회사는 빈 칸만 채움), `JobPostingRepositoryIntegrationTest`(비간호 대상 제외, 힌트 조회), `JobPostingControllerIntegrationTest`(병원 공고 응답·숨김, 지역·고용형태 필터), `JobPostingDuplicateHintMigrationTest`(V11, MySQL)
- 서퍼를 실제 병원 사이트 대상으로 테스트 DB 에 50분 돌려 간호사 공고 29건이 공개 상태가 됐다 (삼성서울·서울대·아주대·중앙대·한림대·이화여대 등). 같은 병원 이름으로 듀잇 운영 API 를 검색하면 고용24·잡알리오 공고는 거의 없어(건양대부여 1건), 대부분 듀잇에 없던 공고다
- 1단계 운영 배포(#182): CD 성공. 운영 `/v3/api-docs` 에 `HOSPITAL` 이 보이고 health 는 UP 이다. 토큰이 없어 병원 공고는 아직 받지 않는다. 서퍼는 같은 날 18:05 부터 수집해 8분 만에 서울아산·세브란스·길병원 간호사 공고 7건을 API 에 올렸다

---

## 2026-12-12 (구독 알림 정비 + 회사 찾기·북마크 API)

**분류**: bugfix | feature | api | performance | test | docs

### 작업 내용
- 구독 푸시가 사용자의 푸시 설정을 보지 않던 문제: 푸시를 켠 사용자(`alarmSettings.push = true`)에게만 보낸다 (`AlarmSettings.allowsPush()`). 끈 사용자도 알림함에는 쌓인다
- 공고마다 푸시하던 문제: 한 번의 수집에서 새로 들어온 공고를 모아(`JobSyncWriter.notifyCreated`) 한 번에 매칭하고(`JobSubscriptionMatcher.findMatches`), 사용자당 푸시 1건을 보낸다. 여러 건이면 "새 맞춤 채용공고 N건" 묶음(`type=subscription_digest`, `count`, `tab`). 한 사용자에게 같은 행사·공고 알람은 한 건이다. 여러 구독에 걸리면 사유 하나를 고른다 (주최 > 키워드 > 유형, 회사 > 키워드)
- 조용한 시간 21:00~08:00 (`PushQuietHours`): 알림함에만 쌓고 푸시는 미뤄 둔다 (`alarms.push_pending`, V9). `SubscriptionDigestScheduler`(prod 프로필)가 08:01 부터 20:51 까지 10분마다 미뤄 둔 알람을 사용자당 1건으로 보내고 표시를 지운다 (`SubscriptionDigestService.sendPending`). 공고 수집이 0·3·6시에도 돌기 때문이다
- 키워드 매칭(`KeywordMatcher`): NFKC 정규화 → 소문자 → 글자·숫자만 비교. 띄어 쓴 단어가 모두 있어야 하고, 단어 하나는 필드 하나 안에서 찾는다. 채용은 제목·회사명·모집직종·근무지역·고용24 검색 키워드, 행사는 제목·주최명을 본다. 예전에는 제목 부분일치뿐이라 "중환자 실"·"(주)한빛"처럼 띄어쓰기·기호가 다르면 놓쳤다
- 키워드 구독 입력(`KeywordSubscriptionRules`, 행사·채용 공통): 앞뒤 공백 제거·연속 공백 하나로 저장, 50자 초과·글자 없는 키워드 거절, 같은 단어 묶음("간호사 서울" = "서울 간호사") 중복 거절
- 푸시를 눌렀을 때 열 화면: 단건 푸시 data 에 `eventId`|`jobPostingId`, `alarmId`, `subscriptionId`(바로 보낸 푸시만. 아침 푸시에는 없다). 알람에 알림을 울린 구독 대상 이름을 남기고(`alarms.subscription_label`, V9) V2 알람 응답 `subscriptionLabel` 로 준다. 구독을 지운 뒤에도 사유가 남는다
- 회사 API: `GET /api/v1/companies` (공개, 키워드 없으면 진행 중 공고 많은 순, 있으면 이름 일치 → 앞부분 일치 → 공고 많은 순), 상세에 `activeJobPostingCount`·`bookmarkCount`·`subscriptionId`, 북마크한 회사 목록 응답을 `CompanySummaryResponse` 로, `GET /api/v1/job-postings?companyId=`, 공고 상세의 `company.isBookmarked` 를 로그인 사용자 기준으로 채움. 자세한 계약은 `api-conventions.md` 회사·구독 알림 절
- 매칭 조회 N+1 제거: 구독 조회에 `@EntityGraph`(user, user.admin, host, company), 공고는 company·keywordList 를 묶어서 한 번에 읽고, 받는 사람 기기 토큰은 IN 조회 한 번(`SubscriptionPushSender`). `User.admin` 과 `Event.view` 는 1:1 의 반대편이라 지연 로딩이 되지 않아, 빼면 사용자·행사마다 SELECT 가 하나씩 더 나간다 (아침 푸시 조회는 user.admin·event.view 까지 함께 읽는다). 푸시는 이전처럼 커밋 뒤 푸시 스레드에서 보낸다 (D-023)
- 알림 설정이 아예 없는 예전 사용자: 네 칸이 모두 NULL 이면 Hibernate 가 `@Embedded` 를 null 로 읽는데 `User.alarmSettings` 가 non-null 타입이라 구독 알림·아침 푸시에서 NPE 가 났다 (행사 승인·공고 수집 트랜잭션이 통째로 실패). nullable 로 바꾸고 `User.allowsPush()` 로 판단한다 (꺼짐). `GET /users/me` 는 네 값을 null 로 준다

### 기술적 결정
- 푸시 설정 null 은 꺼짐: 북마크 알림 쿼리(`BookmarkRepository` 의 `u.alarmSettings.push = true`)와 앱 설정 화면(`@Default(false)`)이 null 을 꺼짐으로 다룬다. 앱에서 꺼짐으로 보이는 사용자에게 구독 푸시만 가면 이번에 고치는 문제와 같다. 새 사용자는 엔티티 기본값(true)이라 영향은 값이 비어 있는 예전 사용자뿐이다
- 아침 푸시는 알람에 남긴 표시(`push_pending`)로 한다. 처음에는 08:01 에 한 번, 생성 시각 범위(전날 21:00 ~ 당일 08:00)로 찾았는데, 보냈다는 기록이 없어 blue-green 전환 중 두 서버가 함께 돌면 두 번 가고, 08:01 에 서버가 내려가 있으면 빠지고, 08:00 직전에 시작한 수집이 08:01 뒤에 커밋하면 놓쳤다. 지금은 표시가 남은 알람을 잠그고(`SELECT … FOR UPDATE`) 같은 트랜잭션에서 지우므로 두 서버가 함께 돌아도 한쪽만 보내고, 10분마다 돌아 놓친 알람도 곧 나간다. READ COMMITTED 로 돌려 갭 잠금 없이 찾은 행만 잠근다 (그동안 새 알람 insert 를 막지 않는다). 이 서버의 커넥션 반납 모드에서는 `@Transactional(isolation = …)` 이 `InvalidIsolationLevelException` 을 던지므로, 첫 SQL 전에 커넥션에 직접 정하고 Hikari 가 반납받을 때 원래 수준으로 되돌린다 (`SubscriptionDigestMySqlTest` 가 MySQL 에서 확인). 푸시는 커밋 뒤에 나가므로, 트랜잭션이 실패하면 표시가 남아 다음 실행에서 다시 보낸다
- 만든 지 24시간이 지나도록 보내지 못한 알람(서버가 하루 넘게 내려가 있던 경우)은 "밤사이" 소식이 아니므로 푸시하지 않고 알림함에만 둔다
- V9 는 두 컬럼을 한 문장으로 더하고 인덱스는 V10 으로 나눴다. MySQL DDL 은 문장마다 커밋되므로, 한 파일에 두 문장을 두면 두 번째가 실패했을 때 반만 적용된 스키마를 손으로 되돌려야 한다
- 키워드는 상세 본문(우대사항 등)을 보지 않는다. 본문에 스치듯 나온 단어로 알림이 울리면 알림이 소음이 된다
- 묶음 푸시의 대표 공고는 회사 구독으로 걸린 공고 중 최신(공고 ID 가 가장 큰 것)이다. 사용자가 회사를 직접 고른 쪽이 더 관심 있는 공고다. 회사 구독이 없으면 키워드로 걸린 공고 중 최신이다 (먼저 만든 구독의 공고가 아니다)
- 회사의 "진행 중 공고" 수는 채용 목록과 같은 노출 기준(`JobPostingListing`: 활성, 간호 직종, 겹친 잡알리오 숨김, 마감 전)으로 센다. 회사 화면의 숫자와 `companyId` 로 거른 목록이 어긋나지 않게 하기 위해서다
- 회사 검색은 공백(띄어쓰기, 탭, 줄바꿈, 줄바꿈 없는 공백 U+00A0, 전각 공백 U+3000)을 `replace` 로 뺀 이름을 소문자로 부분일치시키고, 키워드에서도 같은 문자를 뺀다 (`CompanyQueryRepository.NAME_SPACES`). 그래서 인덱스를 쓰지 못하고 companies 를 훑는다. 공고를 올린 회사만 들어 있는 테이블이라 지금 규모에서는 문제가 아니다. 회사가 크게 늘면 정규화한 이름 컬럼과 ngram 전문 인덱스를 검토한다
- 회사 북마크와 새 공고 알림은 따로 둔다. 북마크는 모아 보기, 알림은 `JOB_COMPANY` 구독이다. 앱은 북마크할 때 알림도 받을지 묻는다

### 구버전 클라이언트 호환
- 스토어 앱(1.6.0)은 푸시를 눌러도 앱만 열므로 data 가 늘어도 영향이 없다. 묶음 푸시는 알림 한 건으로 보인다
- `GET /api/v1/companies/bookmarked` 는 예전 응답의 `id`·`corpNm`·`isBookmarked` 를 그대로 준다 (앱 알림 조건 화면이 읽는다)
- 키워드 중복 판정이 넓어져, 예전에 띄어쓰기만 다른 키워드로 만들던 구독은 400 이 된다. 앱은 서버 메시지를 그대로 보여 준다. 이미 있는 그런 중복 구독은 둘 다 걸려도 대상당 알람 한 건이라 알림이 두 번 가지 않는다
- V9 의 두 컬럼은 NULL·기본값 0 이라 blue-green 전환 중 이전 버전 서버가 insert 해도 NULL·FALSE 로 남는다. 이전 서버는 밤에도 바로 푸시하므로, 그 알람을 아침에 다시 보내지 않는다

### 검증
- 전체 테스트 899개 통과 (실패 0, 건너뜀 2, MySQL Testcontainers 포함). 새 테스트: `KeywordMatcherTest`, `SubscriptionKeywordIntegrationTest`(키워드 구독 입력 규칙), `PushQuietHoursTest`, 구독 알림 단위·통합(사용자당 푸시 1건과 묶음 문구·data, 사유 우선순위, 대표 공고, 푸시 설정, 알림 설정이 없는 예전 사용자, 조용한 시간에 미룬 푸시), `SubscriptionDigestServiceIntegrationTest`(미룬 푸시를 사용자당 1건, 한 번만), `SubscriptionDigestMySqlTest`(서버 두 대가 함께 돌 때 한쪽만 보내고 알람 저장을 막지 않음), `SubscriptionPushQueryCountIntegrationTest`(구독자·알람 수와 상관없는 SELECT 수), 회사 기능 통합(`CompanyFeatureIntegrationTest`), `CompanySearchMySqlTest`(MySQL 에서 검색 정렬·집계·공백), `AlarmSubscriptionLabelMigrationTest`(V9·V10)
- 리뷰에서 나온 문제(예전 사용자 NPE, 1:1 반대편 N+1, 아침 푸시 중복·누락, 대표 공고, 회사 이름 공백)는 고친 코드를 되돌리면 새 테스트가 실패하는 것을 확인했다. MySQL 테스트는 격리 수준을 그대로 두면 알람 저장이 앞 서버의 커밋을 기다리고, 잠금을 빼면 두 번 보내는 것을 잡는다
- 앱(duty-it 1.7.0)에서 회사 찾기·상세·북마크 탭, 푸시 탭 이동, 알림 사유 표시를 이 API 로 붙였다

---

## 2026-12-05 (달력 확장: 전체 행사·채용공고 일정)

**분류**: feature | api | test | docs

### 작업 내용
- `GET /api/v1/events/calendar` 에 `bookmarked`(기본 true) 추가. `false` 면 승인된 행사 전체를 로그인 없이도 준다. 로그인하면 `isBookmarked` 를 북마크 ID 캐시로 덧입힌다
- 행사 달력 포함 조건을 "행사 시작일이 그 달" 에서 "행사 기간이나 모집 기간이 그 달에 걸침" 으로 바꿨다. 여러 달에 걸친 행사(예: 11/28~12/3)가 12월 달력에서 빠지던 문제도 같이 고쳐진다. 쿼리를 JPQL(`findEvents4Calendar`)에서 QueryDSL(`findCalendarEvents`)로 옮겨 v2 목록 날짜 필터의 행사 기간 겹침 조건(`overlapsEventPeriod`)을 같이 쓴다
- `GET /api/v1/job-postings/calendar` 신설: 등록일이나 마감일이 그 달에 있는 공고. 달력 전용 DTO `JobPostingCalendarResponse`
- 공고 목록·달력 공통 노출 조건(활성, 간호사 공고, 겹친 잡알리오 숨김)을 `listedConditions` 로 뺐다. 목록 쿼리 조건은 그대로다
- `SecurityConfig`: 두 달력 경로를 GET permitAll 로 열었다. `bookmarked=true` 를 로그인 없이 부르면 서비스가 401 을 낸다
- 캐시 2개 추가: `event-calendar`(TTL 5분, 행사 캐시와 함께 `evictAll` 로 비움), `job-calendar`(TTL 10분, `JobSyncService.syncAll` 끝에 비움). 조회 서비스는 `EventQueryService`·`JobPostingQueryService`, 바깥 메서드는 `Propagation.SUPPORTS` (D-027)

### 기술적 결정
- 공고 달력 날짜는 등록일·마감일 둘 다 (사용자 결정). 활성 공고 1,354건 중 마감일 있는 공고는 319건, 채용시까지 1,035건이라 마감일만 쓰면 대부분이 달력에 안 나온다
- 행사 달력의 모집 기간은 알려진 날짜만 쓴다(한쪽만 있으면 그 날 하루). v2 목록 필터 규칙(시작이 없으면 열림, 마감이 없으면 행사 시작)을 그대로 쓰면 모집 시작일이 없는 행사가 지난 모든 달에 나온다
- 행사 `bookmarked` 기본값이 true 인 이유: 스토어 앱(release)이 year·month 만 보내므로 그 요청은 계속 북마크한 행사만 받아야 한다. 공고는 새 API 라 목록 API 와 같은 false
- 행사 달력은 달마다 캐시 하나: 그 달 승인된 행사 전체를 캐시하고, 유형 필터·북마크 달력·`isBookmarked` 는 캐시한 목록과 `BookmarkedEventIdsCache` 로 메모리에서 만든다. 처음에는 유형까지 캐시 키에 넣었는데, 유형 탭(11개)마다 events 를 따로 훑게 돼 뺐다. 북마크 달력도 예전처럼 북마크 조인으로 따로 읽지 않으니, 캐시가 맞으면 어느 달력이든 DB 를 보지 않는다
- 행사 SQL 은 주최·조회수를 fetch join 한 1개다. DISTINCT 를 쓰지 않는다 (Hibernate 6 이 컬렉션 fetch join 중복을 메모리에서 합친다). 조회수는 목록·상세와 같이 left join. 기간 겹침(행사 기간 OR 모집 기간)을 묻는 조건이라 어느 인덱스로도 범위를 좁힐 수 없어 events 를 전부 읽는다. 운영 규모(1천 건)에서 3ms 라 캐시 미스 비용으로 충분하다. 행사가 1만 건을 넘어 캐시 미스가 문제가 되면 "달력 마지막 날짜"(행사 종료·모집 마감 중 가장 늦은 날) 컬럼과 인덱스를 두고 `>= 달 시작` 범위로 좁힌다. 지금 하지 않은 이유: 마이그레이션이 필요하고, 행사 기간이 없는 행사(`start_at` null)까지 계산에 넣어야 해서 지금 규모에서는 얻는 것보다 복잡해진다
- 공고 전체 달력도 달마다 캐시한다. 공고는 3시간마다 도는 수집으로만 바뀌어 수집 뒤 비우고, TTL 10분은 비우기가 실패했을 때의 상한이다. SQL 은 `(is_active, posted_at DESC, id DESC)` 인덱스로 활성 공고만 역순으로 읽어 정렬 없이 등록일 순으로 나온다. 비활성 공고가 쌓여도 읽는 양이 늘지 않는다
- 공고 `isBookmarked` 는 사용자의 공고 북마크 ID 전체를 `uq_job_bookmark_user_job` 커버링 인덱스로 읽어 덧입힌다. 목록처럼 결과 ID 를 IN 으로 넘기면 한 달 수백 개가 된다
- 공고 북마크 달력은 캐시하지 않는다. 목록과 같이 겹친 잡알리오 공고도 보여 줘서 전체 달력(캐시)으로 만들 수 없다. 대신 `job_bookmarks(user_id)` 에서 출발해 공고를 PK 로 찾는 조인이라 북마크 수에만 비례한다
- 공고 달력은 마감이 지난 공고도 보여 준다(달력은 지난 날짜도 그린다). 비활성 공고는 빼므로 지난 달일수록 적게 나온다

### 구버전 클라이언트 호환
- 앱 release·develop 모두 `/v1/events/calendar` 를 year·month(·type)로 부르고 `List<Event>` 로 파싱한다. 응답 모양은 그대로이고, 여러 달에 걸친 행사와 모집 기간만 그 달에 걸친 행사가 더 나온다. 앱은 행사 기간 막대만 그리므로 모집 기간만 걸친 행사는 지금 앱 화면에는 보이지 않는다
- 웹(duty-it-web)은 달력 API 를 쓰지 않는다

### 행사 기간 선택 입력(#174)과 합친 내용
- #174 가 먼저 dev·main 에 들어가 이 작업을 그 위로 다시 얹었다. #174 가 고친 북마크 달력 JPQL(`findEvents4Calendar`)은 지우고 `findCalendarEvents` 로 대신한다
- 행사 기간이 없는 행사는 모집 기간이 그 달에 걸치면 나온다. #174 의 북마크 달력 규칙과 같은 결과이고, 정렬도 #174 와 같은 COALESCE(행사 시작, 모집 시작, 모집 마감), id 를 SQL 에서 한다 (`EventWithoutPeriodIntegrationTest` 의 달력 테스트가 그대로 통과)
- #174 의 MySQL 테스트(북마크 달력의 DISTINCT + COALESCE 정렬)는 `findCalendarEvents` 를 MySQL 에서 돌리는 테스트로 바꿨다. 새 쿼리에는 DISTINCT 가 없다

### 검증
- #174 위로 다시 얹은 뒤 전체 테스트 835개 통과 (MySQL Testcontainers 포함, skip 2개는 원래 skip 되는 v1 목록 테스트). 새로 고친 테스트: 행사·공고 달력 통합 테스트, `EventServiceUnitTest`, `CacheIoOutsideTransactionIntegrationTest`(행사 전체·북마크 달력, 공고 달력의 캐시 I/O 가 커넥션 없이), `CacheConfigTest`(캐시 6개)
- 테스트 캐시는 직렬화를 하지 않으므로, 두 달력 캐시 값을 운영 Redis 직렬화기(`CacheConfig`)로 썼다 읽어 같은 값이 나오는 것을 일회성 테스트로 확인했다 (커밋 안 함)
- MySQL 8.0 컨테이너에 엔티티 스키마(ddl-auto)를 만들고 운영 모양 데이터를 넣어 Hibernate 가 실제로 보내는 SQL 을 general log 로 떠서 `EXPLAIN ANALYZE` 했다 (2026-12월, 서버 실행 시간). 측정용 테스트·컨테이너는 지웠다
  - 운영 규모(행사 1천, 공고 6천 중 활성 1.4천, 공고 본문 약 5KB): 행사 달력 3.2ms(전체 스캔, 50행), 공고 전체 5.8ms(활성 1.4천 행 인덱스 역순, 정렬 없음), 공고 북마크 0.17ms(북마크 30개에서 출발), 북마크 ID 0.02ms(커버링 인덱스)
  - 50배 규모(행사 5만, 공고 6만 중 활성 1.5천): 행사 달력 130ms(전체 스캔이라 행사 수에 비례), 공고 전체 5.3ms·북마크 0.15ms(활성 공고·북마크 수에만 비례)
  - 응답 크기(운영 규모): 행사 한 달 약 30KB, 공고 한 달 약 110KB JSON. 운영은 Cloudflare 가 gzip 으로 보낸다(응답 헤더 확인)

---

## 2026-12-05 (행사 기간 선택 입력: 공모전·서포터즈)

**분류**: feature | api | test | docs

### 작업 내용
- 행사 기간(`startAt`·`endAt`)을 모집 기간처럼 선택으로 바꿨다. 공모전·서포터즈는 행사 기간 없이 모집(접수) 기간만 있다. 지금 운영 데이터의 공모전은 접수 기간을 행사 기간 칸에 넣어 두었다 (예: 1017·1023). 기존 데이터는 그대로 두고, 운영자가 고칠지 정한다
- 요청 검증(`@ValidDateRange`): 행사 기간이 없으면 모집 마감 필수, 행사 종료만 있으면 거절. 생성·수정 검증 함수가 같은 규칙을 두 번 쓰던 것을 `EventScheduleSource` 하나로 합쳤다
- 상태: 행사 기간이 없으면 RECRUITMENT_WAITING → RECRUITING → 모집 마감 시각에 FINISHED. 엔티티(`Event.updateStatus`)와 상태 보정 쿼리(`findEventsWithIncorrectStatus`)를 같은 규칙으로 고쳤다. 보정 쿼리를 안 고치면 관리자 등록 직후의 RECRUITMENT_WAITING 이 영원히 안 바뀐다 (기존 조건이 모두 `start_at > now` 를 요구)
- 캘린더(`/api/v1/events/calendar`): 행사 기간이 없으면 모집 기간이 그 달과 겹칠 때 넣는다. 앱 캘린더가 이런 행사를 모집 기간으로 그리기 때문이다 (`calendar_view_controller` 의 startAt ?? recruitmentStartAt ?? recruitmentEndAt). 정렬도 같은 순서
- v1 목록 native 쿼리: 행사일 자리에 COALESCE(start_at, recruitment_end_at), 시작일 정렬은 맨 뒤. 기존 행은 결과가 같다
- 행사 시작 알림: 알림 예약 뒤 행사 기간을 지운 행사는 보내지 않는다. 디스코드 새 행사 알림은 '행사 기간: 없음'과, 마감만 있는 모집 기간도 적는다 (전에는 모집 시작이 없으면 모집 기간 줄이 빠졌다)
- 검증 오류 응답: 클래스 단위 검증 위반(`globalErrors`)도 `fieldErrors` 에 담는다. 전에는 빠져서 날짜 순서 오류의 사유가 응답에 하나도 없었다

### 기술적 결정
- 마이그레이션 없음: 운영 `events.start_at` 은 ddl-auto 시절부터 `datetime(6) DEFAULT NULL` 이다 (2026-12-05 확인, NULL 행 0건)
- 목록 쿼리 모양은 그대로라 인덱스 사용이 같다. START_DATE 정렬은 `start_at IS NOT NULL` 조건이 이미 있었고 범위 조건이 NULL 을 거른다. 운영 EXPLAIN: 시작일순 `idx_status_group_start_at_asc_id` range, 최신순 `idx_status_group_id`, 캘린더는 북마크 `(user_id, event_id)` 유니크 인덱스로 사용자 행부터 좁힌 뒤 PK 조인 (OR 조건은 그 몇 행에만 적용), 상태 보정은 전과 같은 전체 스캔(846행, 하루 1번)
- START_DATE 정렬과 행사일 필터는 행사 기간 없는 행사를 뺀다. 모집 마감순이 마감 없는 행사를 빼는 것과 같은 규칙이고, 앱 기본 정렬은 최신순이라 기본 목록에는 나온다
- 끝나는 시점이 없는 입력(행사 기간도 모집 마감도 없음)은 받지 않는다. 받으면 상태를 정할 수 없어(`updateStatus` 가 예외) 승인 API 가 409 를 내고, 목록에 영원히 남는다
- 관리자 등록이 상태를 RECRUITMENT_WAITING 으로 고정하고 다음 04:00 보정(또는 재시작)에서 맞추는 기존 동작, 수정 시 상태를 다시 계산하지 않는 기존 동작은 그대로 뒀다
- 클라이언트: 앱 출시 버전(1.6.0)·develop 모두 `DateTime? startAt` 이라 null 을 처리한다 (출시 버전은 북마크 시 '캘린더 자동 추가'를 켠 사용자에게 지금 시각으로 일정을 넣는 버그가 있고 develop 은 고쳐져 있다). 웹은 zod `startAt` 이 non-null(null 이면 1970-01-01 로 바뀜)이고 더보기 응답 검사가 문자열을 요구해 목록이 실패하므로 웹 수정을 먼저 배포한다. duit-surfer 는 읽기는 null 을 견디지만 등록·검수 폼이 시작일을 필수로 받는다

### 확인
- 전체 테스트 817개 통과 (실패 0, 건너뜀 2, MySQL Testcontainers 포함). 새 테스트: 엔티티 상태 7, 상태 보정 쿼리 5 (상태×일정 조합에서 쿼리 결과와 엔티티 계산이 같은지 포함), 요청 검증 9, API 통합 10, MySQL 3 (조회수 정렬 native 경로의 날짜 필터, 캘린더의 DISTINCT + COALESCE 정렬, v1 목록)
- H2·MySQL 8 모두 `SELECT DISTINCT ... ORDER BY COALESCE(...)` 를 받는다 (MySQL 은 정렬식 컬럼이 SELECT 목록에 있어야 하는데 엔티티 조회라 모두 들어 있다)

---

## 2026-12-05 (잡알리오 간호사 공고 수집, 작업 시작 2026-11-16)

**분류**: feature | db | api | perf | test | docs

### 작업 내용
- 공공데이터포털 15125273(재정경제부 공공기관 채용정보, 잡알리오)을 두 번째 채용 출처로 붙였다. `AlioJobFetcher` 가 진행 중 공고를 목록 API 한 번(1,000건/페이지)으로 받고, 간호사 공고만 골라 고용24와 같은 필드 구조로 저장한다
- 간호사 공고 판정(`AlioNurseClassifier`): 잡알리오에는 간호사 직종 코드가 없어 제목과 신청자격 문장으로 고른다. 2025-11~2026-11 공고 약 11,700건으로 기준을 맞췄고, 2026-11-15 진행 중 497건 중 30건이 걸린다 (제목으로 24건, 신청자격으로 6건)
- `job_postings.source_type`(WORK24, ALIO)·`duplicate_of_id` 추가 (V8). `job_sync_states.source_type` 은 ddl-auto 시절 ENUM('WORK24') 일 수 있어 VARCHAR 로 바꿨다 (V3 alarms.type 과 같은 문제)
- 출처 간 중복: 동기화 끝에 활성 잡알리오 공고마다 같은 고용24 공고가 있는지 판정해(`JobPostingDuplicateMatcher`) `duplicate_of_id` 에 고용24 공고 ID 를 적는다. 목록에서는 숨기고, 북마크 목록과 상세는 그대로 보여 준다. 고용24 공고가 내려가면 표시를 지워 다시 보이게 한다
- 판정 기준: 마감일이 같고(고용24가 채용시까지면 등록일 3일 이내), 기관명이 같거나 한쪽 기관명이 다른 쪽 기관명·제목에 들어 있고, 제목 2-gram 유사도 0.4 이상. 2026-11-15 데이터에서 실제 중복 1쌍은 0.59, 기관만 같은 다른 공고는 최대 0.35, 마감일만 같은 다른 공고는 최대 0.37 이었다
- 구독 알림은 중복 판정 뒤에 보낸다. 고용24와 겹치는 잡알리오 공고, 이전 동기화에서 이미 알린 잡알리오 공고와 겹치는 새 고용24 공고는 알리지 않는다
- 응답에 `sourceType` 을 더했다. 잡알리오 공고의 `dtlRecrContUrl` 은 잡알리오 공고 페이지(`job.alio.go.kr/recruitview.do?idx=`)다
- 목록 필터에 잡알리오 지역·고용유형 코드를 대응시켰다. R3027 전남광주는 광주·전남 둘 다에 걸리고, 무기계약직은 정규직으로 본다

### 기술적 결정
- 동기화 구조를 나눴다. `JobSyncService` 는 트랜잭션 없이(NOT_SUPPORTED) 출처별로 외부 API 를 부르고, DB 반영은 `JobSyncWriter` 가 출처마다 트랜잭션 하나로 한다. 예전처럼 `syncAll` 전체를 트랜잭션 하나로 두면 두 번째 출처의 API 를 기다리는 동안 첫 출처가 잡은 커넥션을 계속 쥔다 (풀 10개). Discord 알림도 트랜잭션이 끝난 뒤 보낸다
- 출처가 둘 이상이면 건너뛰던 누락 공고 비활성화를 출처마다 한다. 개수 세기·비활성화 모두 `source_type` 조건을 건다
- 묶음 조회: 공고는 `wanted_auth_no IN`, 회사는 사업자번호·회사명 `IN` 으로 한 번에 읽는다 (1,000개 단위). 예전에는 공고마다 공고 1번, 회사 1~2번을 따로 읽어 고용24 541건 동기화에 SELECT 가 1,000개를 넘었다
- 첨부·키워드 목록은 내용이 바뀔 때만 교체한다. 같은 값으로 clear/addAll 해도 Hibernate 는 행을 지우고 다시 넣는다
- 사업자번호가 있는 공고는 사업자번호가 없는 동명 회사만 이어 받는다. 예전 코드는 이름만 같은 다른 회사의 사업자번호를 덮어썼고, 동명 회사가 둘이면 단건 조회 예외로 그 출처 동기화 전체가 실패했다
- 잡알리오 상세 API 는 부르지 않는다. 목록에 본문이 다 있고, 상세에만 있는 첨부파일 목록은 지금 앱·웹이 쓰지 않는다 (잡알리오 공고 페이지에서 받을 수 있다). 동기화 한 번에 호출 1회라 개발계정 일일 한도(1,000회) 안이다
- 식별자는 컬럼을 늘리지 않고 `wanted_auth_no` 에 `ALIO-{채용공시일련번호}` 를 넣었다. 고용24 구인인증번호(K로 시작)와 겹치지 않고 응답 스키마도 그대로다
- `duplicate_of_id` 에는 FK 를 두지 않았다. 공고는 지우지 않고, 컬럼 추가만으로 끝나 MySQL 이 테이블을 다시 쓰지 않는다. 중복 표시는 JPQL 일괄 update 로 하고 `updated_at` 은 건드리지 않는다
- 새 인덱스는 없다. 목록에 더한 조건(`duplicate_of_id IS NULL`, 출처별 직종 조건)은 기존 `(is_active, 정렬 컬럼, id)` 인덱스로 읽은 행에 거는 조건이다. 중복 판정은 `(is_active, expires_at)` 인덱스로 마감일이 같은 고용24 공고의 판정용 컬럼만 읽는다
- 잡알리오 인증키는 URI 변수로 넣어 `+`·`/` 같은 문자도 인코딩되게 했고, 실패 로그에서는 가린다. 연결 5초, 읽기 30초 타임아웃

### 구버전 클라이언트 호환
- 응답 필드는 추가만 했다. 앱(1.5.0 이후)은 `sourceType` 을 읽고, 모르는 값이면 고용24 링크를 만들지 않고 `dtlRecrContUrl` 로 원문을 연다. 지금까지는 `sourceType` 이 없어 WORK24 로 읽었다
- 웹은 `company` 가 객체여야 해서 잡알리오 공고도 기관을 회사로 저장한다. 웹 상세의 출처 로고는 고용24 로 고정이라 잡알리오 공고에도 고용24 로고가 보인다 (웹 수정 필요)
- 앱은 `attachFileUrl` 을 이미지로 그리므로 잡알리오 공고는 비워 둔다. `collectPsncnt` 는 문자열 그대로다
- 배포 전환 중 이전 버전 서버는 직종코드 조건 때문에 잡알리오 공고를 목록에 보여 주지 않는다. 그 사이 이전 버전 서버가 동기화를 돌리면 잡알리오 공고를 비활성화할 수 있지만 다음 동기화(3시간)에서 다시 살아난다. `source_type` 기본값 덕에 이전 버전 서버의 insert 는 고용24 로 남는다

### 배포 준비
- 운영 서버 `/home/vagom/duit-server/.env` 에 `ALIO_SERVICE_KEY`(공공데이터포털 일반 인증키) 추가 완료 (2026-12-05, 원본은 `.env.bak-20261205`). compose 는 CD 가 복사한다. 키가 없으면 잡알리오 수집만 건너뛰고 경고 로그를 남긴다
- 운영 DB 는 V7 이고 `job_sync_states.source_type` 이 실제로 `ENUM('WORK24')` 였다 (2026-12-05 확인). V8 없이 잡알리오를 저장하면 동기화 상태 저장에서 실패한다
- 배포 직후(ApplicationReady) 첫 동기화에서 진행 중인 잡알리오 간호사 공고(30건 안팎)가 새 공고로 들어온다. 고용24와 겹치지 않는 공고는 구독 알림이 나간다

### 영향 범위
- main: `SourceType`, `JobPosting`, `JobPostingResponse`, `JobPostingDuplicateCandidate`(신규), `JobPostingRepository`, `JobPostingRepositoryCustom`, `JobPostingRepositoryImpl`, `JobCompanyRepository`, `JobSyncService`, `JobSyncWriter`(신규), `JobPostingDuplicateMatcher`(신규), `infrastructure/external/job/alio/*`(신규), `V8__add_job_posting_source.sql`, `application.yml`, `docker/docker-compose.yml`
- 테스트: `JobSyncServiceTest`(재작성), `JobSyncWriterTest`·`JobSyncWriterIntegrationTest`·`JobSyncQueryCountIntegrationTest`·`JobPostingDuplicateMatcherTest`·`AlioJobFetcherTest`·`AlioNurseClassifierTest`·`JobPostingSourceMigrationTest`(신규), `JobPostingRepositoryIntegrationTest`, `JobPostingControllerIntegrationTest`, `EnumColumnLengthTest`, `TestFixtures`, `EventHostIdDeprecationMigrationTest`(V7 테스트를 `target("7")` 로 고정. 마지막 버전까지 올리면 V8 이 이 테스트에 없는 `job_postings` 를 찾는다)
- 문서: `rules/entities.md`, `rules/api-conventions.md`, `rules/work-log.md`

### 검증
- JDK 17, Docker(MySQL 8.0 Testcontainers) 있는 상태로 `./gradlew test`: 783 tests, 실패 0, 건너뜀 2 (V1 목록 비활성 테스트)
- V8 마이그레이션: ENUM('WORK24') 인 `job_sync_states` 에 ALIO 저장, 기존 공고와 `source_type` 없이 넣은 공고가 WORK24 로 남는지 실제 MySQL 에서 확인 (`JobPostingSourceMigrationTest`)
- SQL 수: 바뀐 것 없는 재동기화가 공고 20건, 80건 모두 SQL 9개 (`JobSyncQueryCountIntegrationTest`). 처음 측정에서는 80건이 168개였다. 테스트 프로필에는 `default_batch_fetch_size` 가 없어 첨부·키워드 목록을 공고마다 따로 읽었기 때문이다. 동기화 반영에서 두 목록을 미리 채우도록(첨부는 EntityGraph, 키워드는 fetch join 한 번) 바꿔 설정과 상관없이 일정하게 했다
- 실제 잡알리오 API(2026-11-16): 호출 1회 0.9초, 진행 중 공고 중 간호사 공고 30건, 완전한 snapshot. 2026-11-15 수동 분석 결과(전용 24, 복합 6)와 같다
- 2026-12-05 배포 전 재확인: 전체 테스트 783개 통과(실패 0, 건너뜀 2, MySQL 마이그레이션 테스트 포함). 실제 잡알리오 API 호출 1회 0.6초, 진행 중 공고 579건
- 앱(duty-it release·develop)·웹(duty-it-web) 코드에서 공고 응답을 읽는 부분을 확인했다: 앱 `JobSourceType`(unknownEnumValue), 원문 링크 분기, `attachFileUrl` 이미지 렌더링, 웹 zod 스키마의 필수 `company`

### 발견한 제약 조건
- 잡알리오 목록 API 에 날짜 조건(`pbancBgngYmd`, `pbancEndYmd`)을 넣으면 진행 중 공고가 응답에서 빠진다. 진행 중 공고는 `ongoingYn=Y` 만으로 받는다
- 학력 필터(`educationLevel`)는 표시 이름(`4년제졸` 등)으로 `eduNm` 을 찾는데, 고용24·잡알리오 모두 `대졸(4년)` 같은 원문이라 학력무관 말고는 거의 맞지 않는다. 이번 변경 전부터 있던 문제

---

## 2026-11-10 (행사 목록 행사일·모집일 범위 필터)

**분류**: feature | api | test | docs

### 작업 내용
- `GET /api/v2/events` 에 선택 파라미터 4개 추가: `eventDateFrom`·`eventDateTo`(행사일), `recruitmentDateFrom`·`recruitmentDateTo`(모집일). `yyyy-MM-dd`, 양 끝 날짜 포함, 한쪽만 줄 수 있다. 시작이 끝보다 늦으면 400
- 행사일: 행사 기간(시작일~종료일, 종료일이 없으면 시작일)이 범위와 겹치는 행사
- 모집일: 모집 기간이 범위와 겹치는 행사. 모집 시작이 없으면 시작은 제한하지 않고, 모집 마감이 없으면 행사 시작 시각을 마감으로 포함한다. 모집 일정이 모두 없어도 같은 fallback을 쓴다. 이 필터 규칙은 `Event.isRecruiting` 상태 판정과 다르다
- QueryDSL 경로와 조회수 정렬 native SQL 에 같은 조건을 넣음
- 캐시 키: 날짜 필터가 있을 때만 `e{from}~{to}:`·`r{from}~{to}:` 를 붙인다. 필터 없는 요청의 키는 이전과 같아 배포해도 기존 캐시가 그대로 맞는다

### 기술적 결정
- 구 버전 클라이언트 호환: 파라미터를 보내지 않으면 SQL·캐시 키가 이전과 같다. V1 목록(`/api/v1/events`, 삭제 예정)에는 넣지 않음
- 컬럼을 함수로 감싸지 않고 COALESCE 대신 OR와 범위 비교를 사용한다. OR 조건이 인덱스 사용을 보장하지는 않으며 선택도와 정렬에 따라 실행계획이 달라진다. 새 인덱스는 추가하지 않았다
- 조회수 정렬 경로는 H2 에서 돌지 않아(FORCE INDEX) Testcontainers MySQL 테스트로 QueryDSL 경로와 결과가 같은지 고정

### 기존 변경에서 기록된 성능 측정 (fallback 변경 전, MySQL 8.0, 합성 행사 30만 개 중 ACTIVE 5.9만)
- ID·등록일 정렬: 필터 없음 0.15ms, 날짜 필터 0.2~4ms
- 시작일·모집마감 정렬: 흔한 범위(앞으로 7일, 모집 15일) 0.2~13ms. 가장 나쁜 경우는 300일 뒤 하루만 고른 시작일 정렬 128ms — 오늘부터 그날까지 시작일 인덱스를 훑는다
- 조회수 정렬은 필터 없이도 약 1초 (기존 쿼리의 규모 문제, 이번 변경과 무관). 운영 규모에서는 모두 1ms 미만

### 모집 마감 fallback 후 검증 (2026-11-10)
- H2 날짜 필터 통합 테스트 8개와 DTO 테스트 4개, MySQL 8 Testcontainers 테스트 4개 통과. MySQL에서 ID·조회수 정렬을 비교하고 자정 경계를 확인했다.
- 별도 MySQL 8 합성 데이터 1만 건, ID 정렬 한 사례의 `EXPLAIN ANALYZE`: OR와 COALESCE 모두 `idx_status_group_id`로 ACTIVE 행 152건을 읽어 21건을 반환했다. 각 0.83ms, 0.58ms는 단일 실행으로 성능 우열이나 다른 정렬의 계획을 일반화할 수 없다. 기존 성능 수치는 fallback 변경 전 수치다.

### 영향 범위
- main: `EventCursorPaginationParam`, `DateRangeFilter`(신규), `EventRepositoryImpl`
- 테스트: `EventCursorPaginationParamTest`(신규), `EventDateRangeFilterMySqlTest`(신규), `EventControllerV2IntegrationTest`
- 문서: `rules/work-log.md`

### 기존 변경에서 기록된 테스트 (fallback 변경 전)
- CI 와 같은 조건(`CI=true`, Docker 있음): 742 tests, 0 failures, 건너뜀은 V1 목록 비활성 2개뿐
- 신규: 파라미터 검증·캐시 키 4개, API 통합(H2) 7개, MySQL 조회수 정렬 3개

---

## 2026-11-10 (행사 다중 주최 3단계: events.host_id 컬럼 삭제, P-14)

**분류**: refactor | db | test | docs

### 작업 내용
- V7 마이그레이션: `ALTER TABLE events DROP COLUMN host_id`. 컬럼에 남아 있던 인덱스(`FKdqkiykj89a9gdfh6cepo057o6`, FK 는 V6 에서 삭제)도 같이 사라진다
- `EventHostIdDeprecationMigrationTest`: V6 테스트는 `target("6")` 으로 고정, V7 테스트 추가

### 기술적 결정
- 배포 순서: P-13(V6) 버전이 운영에 나간 뒤라(2026-11-10, #167) 전환 중·롤백 시 돌아가는 구 버전도 `host_id` 를 매핑하지 않는다. 이 배포 뒤로는 P-13 이전 버전(#156)으로 롤백할 수 없다
- 컬럼이 없는 DB 를 위한 분기는 넣지 않았다. 적용 대상은 운영뿐이고, 없으면 마이그레이션이 실패해 배포가 멈추는 쪽이 안전하다

### 배포 전 확인 (2026-11-10, 읽기 전용)
- 클라이언트: 앱(duty-it)·관리자 웹(duit-admin)·수집기(duit-surfer)는 API 로만 접근한다. 응답의 `host` 필드는 그대로라(P-15 에서 정리) API 변화 없음
- 운영 MySQL 에 붙는 것은 서버 앱과 백업 컨테이너뿐. Grafana 에 MySQL 데이터소스 없음. `host_id` 를 참조하는 뷰·트리거·루틴 없음(P-13 때 확인)

### 영향 범위
- `src/main/resources/db/migration/V7__drop_events_host_id.sql`(신규), `EventHostIdDeprecationMigrationTest`, `rules/work-log.md`

### 테스트
- CI 와 같은 조건(`CI=true`, Docker 있음): 728 tests, 0 failures, 건너뜀은 V1 목록 비활성 2개뿐. 마이그레이션 테스트 4개(V4, V6×2, V7) 실제 MySQL 에서 통과
- 운영 스키마(V6 적용 상태 DDL·Flyway 이력, 데이터는 합성)의 MySQL 8.0: V7 적용 후 `ddl-auto: validate` 로 기동, 행사·주최·사용자·구독 테스트 209개 통과
- 롤백: 운영 버전(main `baf726b`)을 V7 적용 DB 로 기동 → 행사 상세·V1/V2 목록·VIEW_COUNT+hostId 조회, 주최 변경 정상

---

## 2026-11-10 (FCM 디바이스 토큰: 무효 토큰 정리, 계정 전환, 다중 기기 보완)

**분류**: fix | refactor | test | docs

### 배경
- iOS 에서 구독 푸시가 오지 않는다는 제보로 운영 DB·로그를 확인(읽기 전용). 서버 발송은 정상이고 원인은 앱이다: iOS 1.6.0부터 FCM 토큰이 등록되지 않는다 → Linear P-16
- 같이 드러난 서버 쪽 문제: 무효 토큰이 지워지지 않고 쌓인다(토큰 5개 중 4개가 무효인 계정), 다른 계정에 등록된 토큰은 409 로 거부한다, 테스트 푸시는 레거시 단일 필드(`users.device_token`)로만 보낸다, 여러 사용자 토큰을 한 번에 보낼 때 500개를 넘으면 `sendEach` 예외로 전부 실패한다

### 작업 내용
- `FCMService`: `FirebaseMessaging` 빈을 주입받아 500개씩 나눠 보내고 중복 토큰은 한 번만 보낸다. `UNREGISTERED`·`SENDER_ID_MISMATCH` 로 거부된 토큰은 `UserDeviceTokenService.deleteTokens` 로 지운다. 실패 로그에 오류 코드를 남긴다
- 토큰 등록(`PATCH /api/v1/users/device/{token}`): 다른 사용자에 등록된 토큰이면 현재 사용자로 옮긴다(409 없앰). 같은 토큰을 다시 등록하면 `updated_at`(마지막 등록 시각)을 하루 한 번 갱신한다. 사용자당 10개를 넘으면 오래된 것부터 지운다
- `User.deviceToken` 매핑 제거. 컬럼은 남는다. 테스트 푸시 API 는 `user_device_tokens` 전체로 보내고, 토큰이 없으면 500 대신 409
- 운영에 유니크 제약이 있으므로 `findAllByToken`(중복 행 방어)을 `findByToken` 으로 되돌림

### 기술적 결정
- 2026-04-11 의 "토큰 자동 이전 안 함" 결정을 뒤집음. 같은 기기에서 계정을 바꾸면 새 계정은 푸시를 못 받고, 이전 계정의 알림은 그 기기로 계속 갔다. 토큰은 기기만 아는 값이라, 남의 토큰을 가져가도 그 사람의 알림을 받지는 못한다
- 오래된 토큰을 시간 기준으로 지우지는 않음. iOS 1.6.0 사용자는 재등록을 못 해 `updated_at` 이 멈춰 있지만, 그 전에 등록한 토큰은 아직 푸시를 받는다. P-16 배포 뒤에 검토
- 삭제는 기본 전파(REQUIRED). 행사 알림은 `AlarmService` 트랜잭션 안에서 보내므로 거기에 합류하고, 구독 푸시는 트랜잭션 밖(푸시 스레드)이라 새 트랜잭션이 열린다. auto-commit=false 에서도 커밋되는지 통합 테스트로 고정
- 운영 로그의 실패 메시지(`NotRegistered`, `Device unregistered.`, `APNs device token is disabled.`)가 `UNREGISTERED` 코드로 오는지는 배포 후 실패 로그의 code 로 확인한다. 다른 코드면 지우지 않고 남는다(안전한 쪽)

### 운영 DB 확인 (2026-11-10, 읽기 전용)
- `uk_user_device_tokens_token` 적용, 토큰 2,368개 중 중복 0 → 스냅샷의 블로커(중복 정리·유니크 제약) 해소
- 2대 이상 등록한 사용자 97명. 최근 구독 알림을 받은 6명 중 3명은 토큰이 0개(P-16)

### 후속
- `users.device_token` 컬럼 삭제: 이 버전이 배포되고 구 버전이 내려간 뒤 별도 마이그레이션
- P-16 배포 후 오래 등록되지 않은 토큰 정리 검토
- `AlarmService` 는 FCM 을 트랜잭션 안에서 보내 그동안 커넥션을 잡는다. 구독 푸시(D-023)처럼 커밋 뒤로 옮길지 검토

### 영향 범위
- main: `FCMService`, `FirebaseConfig`, `User`, `UserDeviceToken`, `UserDeviceTokenRepository`, `UserDeviceTokenService`(신규), `UserService`, `AlarmController`, `DummyDataGenerator`
- 테스트: `FCMServiceTest`·`FCMInvalidTokenCleanupIntegrationTest`(신규), `UserServiceUnitTest`, `UserControllerIntegrationTest`, `AlarmServiceUnitTest`, `TestFixtures`, `TestFirebaseConfig`
- 문서: `rules/entities.md`, `rules/work-log.md`

### 테스트
- 전체: 726 tests, 0 failures (기존 비활성 3개 건너뜀)
- `FCMServiceTest`: 500개 분할, 중복 제거, 무효 토큰만 삭제, 발송·삭제 실패 시 예외 없음
- `FCMInvalidTokenCleanupIntegrationTest`: 트랜잭션 밖에서 보내도 무효 토큰 삭제가 커밋됨

---

## 2026-11-10 (행사 다중 주최 2단계: events.host_id 사용 중단, P-13)

**분류**: refactor | db | test | docs

### 작업 내용
- V6 마이그레이션: `event_hosts` 가 없는 행사 백필, `events.host_id` FK 제거, NULL 허용. 컬럼은 남긴다 (P-14 에서 삭제)
- `Event.host` 매핑과 `hosts` 의 fallback 제거. 주최는 `event_hosts` 로만 읽고 쓴다
- 목록 쿼리(V1 native, V2 QueryDSL·VIEW_COUNT native, 캘린더 JPQL)의 주최 존재 조건을 `event_hosts` 존재만으로 바꿈. main 코드의 `events.host_id` 참조 0건 (마이그레이션 제외)
- `DummyDataGenerator`: CSV 에서 host_id 를 빼고 `event_hosts` 를 직접 만든다. 컬럼 목록에 남아 있던 `is_approved`(운영 스키마에 없는 컬럼)도 빼서 CSV 필드와 맞춤
- V6 마이그레이션 테스트 추가 (Testcontainers). `JobPostingSortMigrationTest` 에 `target("4")` 추가 — V5 부터 `events` 테이블이 필요해져 실제 MySQL 에서는 실패하던 테스트

### 기술적 결정
- FK 를 지우는 이유: 이 버전은 주최를 바꿔도 host_id 를 갱신하지 않는다. FK 가 남으면 행사에서 빠진 주최를 삭제할 때 남은 host_id 참조가 삭제를 막는다
- FK 는 Flyway 도입 전 Hibernate 가 자동 이름으로 만들어서 `information_schema` 에서 이름을 찾아 PREPARE 로 지운다. 못 찾으면 `DO 0` 으로 건너뛴다 (FK 가 없는 DB 대비)
- 컬럼을 남기는 이유: 배포 전환 중과 롤백 시 V5 버전 서버가 이 컬럼을 매핑한다. V5 버전은 `Event.host` 를 fallback 에서만 읽고, 이 버전이 만든 행사는 `event_hosts` 가 있으므로 host_id 가 NULL 이어도 동작한다 (아래 롤백 확인)

### 운영 DB 확인 (2026-11-09, 읽기 전용)
- 이슈의 배포 전 확인 쿼리 2개 모두 0건. 행사 756개 모두 `event_hosts` 가 정확히 1개이고 첫 주최가 host_id 와 같다 → V6 백필 대상 0건
- host_id FK 는 `FKdqkiykj89a9gdfh6cepo057o6` 1개. FK 를 지워도 같은 이름의 인덱스는 남고 P-14 에서 컬럼과 함께 사라진다. host_id 는 이미 NULL 허용
- host_id 를 참조하는 뷰·트리거·루틴 없음. `lower_case_table_names=0` 이라 마이그레이션의 테이블 이름은 소문자로 쓴다

### 한계 / 후속
- Testcontainers 테스트가 Docker 29 에서 건너뛰어지던 문제는 #166 에서 해결. dev 를 합치면서 V6 테스트도 `@RequiresDocker` 로 바꿨다
- `DummyDataGenerator` 는 local 프로파일 전용이지만 local 의 DB 는 SSH 터널 너머 운영 MySQL 이다. 그대로 호출하면 운영 `events` 인덱스를 지우고 100만 건을 넣는다 → 대상 DB 를 확인하는 가드가 필요 (별도 작업). 지우고 다시 만드는 인덱스 목록도 현재 스키마와 다르다 (없는 `idx_status_created_at_id`·`idx_status_group_created_at_id`, 빠진 `idx_status_group_id`)

### 영향 범위
- main: `Event`, `EventRepository`, `EventRepositoryImpl`, `DummyDataGenerator`, `V6__stop_using_events_host_id.sql`
- 테스트: `EventHostIdDeprecationMigrationTest`(신규), `JobPostingSortMigrationTest`, `EventUnitTest`, `EventControllerIntegrationTest`, `EventControllerV2IntegrationTest`, `AlarmServiceUnitTest`
- 문서: `rules/entities.md`, `rules/work-log.md`

### 테스트
- 전체(H2): 722 tests, 0 failures (5개 건너뜀: 기존 비활성 3개 + 새 V6 테스트 2개)
- 실제 MySQL 에서 마이그레이션 테스트 3개(V4 1개, V6 2개) 통과
- 운영 스키마(DDL·Flyway 이력만 복제, 데이터는 합성)의 MySQL 8.0: V6 적용(백필 1건, FK 제거) 후 `ddl-auto: validate` 로 기동. 이벤트·주최 테스트 185개 통과 — H2 에서 비활성인 V1 목록 테스트와 VIEW_COUNT 경로를 임시로 켜서 포함. `@DataJpaTest` 2개 클래스는 내장 H2 로 바뀌어 대상에서 뺌
- 롤백: 운영 버전(main)을 V6 적용 DB 로 기동 → host_id 가 NULL 인 행사의 상세·V1/V2 목록·VIEW_COUNT+hostId 조회 정상, 주최 변경 정상

---

## 2026-11-10 (Testcontainers 1.21.4 — Docker 29 에서 마이그레이션 테스트가 건너뛰어지던 문제)

**분류**: test | build | docs

### 배경
- Testcontainers 1.21.3 은 Docker API 1.32 로 요청한다. Docker 29 는 1.44 미만을 거부해서 Testcontainers 가 Docker 를 못 찾고, `@Testcontainers(disabledWithoutDocker = true)` 테스트는 실패 대신 건너뛰어졌다
- CI 러너(ubuntu-26.04 이미지)도 Docker 29.4.2 라 같은 이유로 건너뛰었다. CI 결과의 skipped 3개 = V1 목록 비활성 2개 + `JobPostingSortMigrationTest`
- 그 사이 V5 가 추가되면서 `JobPostingSortMigrationTest` 는 실제 MySQL 에서 실패하는 상태였는데(V5 가 이 테스트에 없는 `events` 를 참조) 아무도 몰랐다

### 작업 내용
- `ext['testcontainers.version'] = '1.21.4'`. Spring Boot 의존성 관리가 core 를 1.21.3 으로 고정하므로 모듈 버전만 올리면 core 가 그대로 남는다. 1.21.4 는 1.21.x 를 최근 Docker 엔진에 맞춘 릴리스
- `@RequiresDocker` 추가: Docker 가 없으면 로컬에서는 건너뛰고, CI(`CI=true`)에서는 실행해서 실패시킨다. `JobPostingSortMigrationTest` 에 적용
- `JobPostingSortMigrationTest` 에 `target("4")`: V4 까지만 적용
- `AGENTS.md` Testing 에 실제 MySQL 테스트 규칙 추가

### 후속
- P-13 PR(#164)의 `EventHostIdDeprecationMigrationTest` 는 #164 에 dev 를 합치면서 `@RequiresDocker` 로 바꿨다

### 영향 범위
- `build.gradle`, `src/test/kotlin/duit/server/support/RequiresDocker.kt`(신규), `JobPostingSortMigrationTest`, `AGENTS.md`, `rules/work-log.md`

### 테스트
- 같은 Docker 29 환경에서 비교: 1.21.3(dev)은 `JobPostingSortMigrationTest` 건너뜀, 1.21.4 는 MySQL 8.4 컨테이너를 띄워 통과
- Docker 가 없을 때: `CI=true` 면 실패("Could not find a valid Docker environment"), 로컬이면 건너뜀
- CI 와 같은 조건(`CI=true`, Docker 있음, `test jacocoTestReport`): 721 tests, 0 failures, 건너뜀은 V1 목록 비활성 2개뿐

---

## 2026-11-04 (main 코드의 JDBC 직접 사용 가드 테스트)

**분류**: test | docs

### 작업 내용
- `DirectJdbcUsageGuardTest` 추가: main 의 컴파일된 클래스(Kotlin·Java 출력)에서 JDBC 직접 사용(Spring JDBC 실행 API `core`·`datasource`·`object`, `javax.sql`, `java.sql` 의 Connection·Statement 류)을 찾아 허용 목록 밖이면 실패. 허용 목록은 `DummyDataGenerator` 하나
- 허용 목록의 클래스가 더 이상 JDBC 를 직접 쓰지 않아도 실패 — 목록이 낡지 않게 하고, 탐지가 실제로 동작하는지도 함께 확인
- `AGENTS.md` 의 트랜잭션 규칙에 이 테스트를 연결

### 기술적 결정
- 풀이 `auto-commit=false`(#158)라서 트랜잭션 밖의 JDBC 쓰기는 예외 없이 롤백되고 응답은 성공으로 나간다 (이 설정 전에는 커밋됐다). JPA 의 `save`·`@Modifying` 은 스스로 트랜잭션을 열거나 트랜잭션이 없으면 예외가 나서 이 설정의 영향을 받지 않으므로 JDBC 직접 사용만 제한. 트랜잭션 밖 변경 감지(dirty checking) 유실은 이 설정과 무관한 기존 동작이라 범위 밖
- 소스가 아니라 바이트코드(상수 풀)를 검사: 완전한 이름으로 쓰거나 `Session.doWork { }` 람다 인자로 `Connection` 을 받으면 import 가 없어 소스 검색으로는 못 잡는다. 람다 경우는 테스트 픽스처로 고정
- 대상은 SQL 을 실행할 수 있는 타입만: Spring JDBC 는 실행 API(`core`·`datasource`·`object`)만 보고 예외 타입(`CannotGetJdbcConnectionException` 등)은 제외, `java.sql` 은 커넥션·문장 타입만 (`Timestamp` 같은 값 타입은 제외)
- 새 의존성(ArchUnit 등) 없이 구현

### 한계
- 허용은 클래스 단위라, 허용된 클래스(`DummyDataGenerator`)에 새로 넣는 JDBC 코드는 잡지 못한다 → 리뷰에서 확인
- main 바이트코드의 직접 참조만 본다. 라이브러리가 `DataSource` 빈을 받아 쓰는 경우 등 간접 경로는 대상 밖. 런타임에 "트랜잭션 밖에서 미커밋 상태로 반납되는 커넥션"을 감지하는 DataSource 래퍼가 더 근본적인 대안이지만 이번 범위에서는 하지 않음
- 클래스 파일 바이트에 정규식을 적용하므로 문자열 상수에 `org/springframework/jdbc/core/...` 같은 `/` 표기 경로가 있으면 오탐한다 (실패로 드러나므로 조용히 놓치지는 않음)
- `DummyDataGenerator` 의 `ALTER TABLE`(이벤트 인덱스 삭제·재생성)은 MySQL 에서 암묵적 커밋을 일으키고(`LOAD DATA` 는 InnoDB 에서 일으키지 않음), `SET FOREIGN_KEY_CHECKS = 0` 은 실패 후 인덱스 복구까지 실패하면 풀 커넥션에 남는다. local 프로파일 전용 도구라 이번 범위에서는 손대지 않음

### 영향 범위
- 테스트: `src/test/kotlin/duit/server/application/config/DirectJdbcUsageGuardTest.kt`
- 문서: `AGENTS.md`, `rules/work-log.md`
- main 코드 변경 없음

### 테스트
- 전체: 721 tests, 0 failures (기존 비활성 3개 건너뜀)
- 임시 위반 코드로 실패를 확인한 뒤 원복: Kotlin 에서 완전한 이름으로 쓴 `JdbcTemplate`, Java 소스의 `DataSource`, 낡은 허용 목록 각각 실패. `CannotGetJdbcConnectionException` 만 참조하는 클래스는 통과(오탐 없음)

---

## 2026-11-04 (관리자 계정 관리: 목록 조회·해제, 등록 API 삭제)

**분류**: feature | api | test | docs

### 작업 내용
- `GET /api/v1/admins` 관리자 목록 조회 추가. `AdminController` + `AdminService`(목록·해제) 신설
- `DELETE /api/v1/admins/{id}` 관리자 해제 추가. 사용자 계정은 유지하고 그 사용자의 `admins` 행을 모두 삭제. 본인 해제는 400
- `POST /api/v1/admin/auth/register` 삭제. 관련 서비스 로직, `AdminRegisterRequest`, 쓰지 않게 된 `existsByAdminId`·`AdminResponse.from()` 도 제거. 이제 `AdminAuthController` 는 로그인만 제공한다. 삭제를 고정하는 테스트(`RegisterRemovedTests`: 로그인 사용자 404, 무인증 401) 추가
- `AdminAuthService` 는 로그인 전용. 같은 `adminId` 행이 둘 이상이면 500 대신 400 으로 거부
- `AdminRepository.existsByUserId` 를 `@Query` 로 교체 — 파생 쿼리가 `LEFT JOIN users` 를 만들던 것을 `admins.user_id` 단일 조건으로 변경 (모든 `@RequireAdmin` 요청의 가드 쿼리)
- `AdminEndpointAccessTest` 추가 — `/api/v1/admin*` 핸들러는 로그인 외 전부 `@RequireAdmin` 인지 검증

### 기술적 결정
- 기존 `GET /api/v1/users` 에 필터를 넣지 않고 새 API 로 분리: 관리자 수는 극소수라 `admins` 에서 시작해 `users` 를 PK 조인하는 쪽이 users 전체를 대상으로 하는 필터보다 항상 작고, 응답(관리자 ID·등록일)도 사용자 응답과 달라 한 DTO 로 합치기 어렵다
- 목록은 JPQL 생성자 표현식으로 필요한 컬럼만 조회 — 엔티티 하이드레이션·lazy `user` N+1 이 없고 `password` 컬럼을 읽지 않는다. `countQuery` 는 조인 없는 `COUNT(a)`. 첫 페이지가 `size` 보다 적으면 Spring Data 가 count 를 생략한다
- 목록 정렬은 `id` 고정 (`AdminPaginationParam`). `PaginationParam.field` 를 그대로 받으면 `field=NAME` 같은 값이 `Sort` 로 흘러 엔티티에 없는 속성이라 500 이 난다 (`GET /api/v1/users` 도 같은 구조). 기존 users 쪽은 이번 범위에서 건드리지 않음
- 상세 API 는 만들지 않음: 목록 응답이 해제에 필요한 식별 정보(관리자 ID, 사용자 ID, 닉네임, 이메일, 등록일)를 모두 포함
- 해제는 `admins` 전체 행을 `ORDER BY id FOR UPDATE` 로 잠가 직렬화하고, 락을 얻은 뒤 요청자가 아직 관리자인지 재확인한다. 관리자 A·B 가 서로를 동시에 해제하면 락 없이는 둘 다 통과해 관리자가 0명이 된다. 관리자 수가 극소수라 전체 행 잠금 비용이 거의 없고, 모든 변경이 같은 순서로 잠그므로 데드락이 없다. `@Lock` 을 빼면 `AdminRevokeConcurrencyTest` 와 `AdminLegacySchemaTest` 의 동시성 테스트가 모두 실패하는 것을 확인
- 본인 해제 금지 + 락 후 재검증으로 "요청자는 항상 남는다" 가 보장되어 마지막 관리자는 해제되지 않는다 (사용자 기준 비교라 본인 행이 중복돼도 같다)
- 운영 `admins` 의 unique 제약(`user_id`, `admin_id`)을 확인할 수 없어 제약에 기대지 않게 만들었다. 사용자 식별은 admins PK 가 아니라 `user.id` 로 하고(해제는 그 사용자의 행을 일괄 삭제), 로그인은 `findAllByAdminId().singleOrNull()` 로 중복 행에서 500 대신 거부한다. 제약이 없는 스키마를 `AdminLegacySchemaTest` 가 재현한다
- Flyway 로 unique 제약을 추가하지 않았다: V6·V7 이 P-13·P-14 에 예약되어 번호가 겹치고, 운영에 중복 행이 있으면 마이그레이션이 실패해 배포가 막힌다
- 해제가 즉시 반영되는 이유: `AdminAuthorizationInterceptor` 가 요청마다 `admins` 를 조회하므로 이미 발급된 JWT 로도 권한이 바로 사라진다 (JWT 에 권한 정보 없음)
- 관리자 계정 생성 API 는 제공하지 않기로 했다. 관리자는 몇 명 안 되고 추가가 드물어 운영자가 DB 에서 직접 처리한다

### 영향 범위
- API: 신규 `GET /api/v1/admins`, `DELETE /api/v1/admins/{id}`. `POST /api/v1/admin/auth/register` 삭제
- 스키마 변경 없음 (Flyway 마이그레이션 없음)
- 파일: `domain/admin/{controller,service,dto,repository}`, 테스트 `AdminControllerIntegrationTest`·`AdminServiceUnitTest`·`AdminRevokeConcurrencyTest`·`AdminLegacySchemaTest`·`AdminEndpointAccessTest`, `rules/api-conventions.md`

### 테스트
- 관리자 관련 단위·통합·동시성 테스트와 구조 가드 테스트 추가/갱신 (임시 JDK 17 사용). 전체 결과는 PR 본문 참조
- Hibernate SQL 로그(H2)로 쿼리 형태 확인: 목록 `admins JOIN users ... ORDER BY a.id`, 가드 `WHERE a.user_id = ?`, 해제 `ORDER BY id FOR UPDATE` 후 `DELETE ... WHERE user_id = ?` (`users` 조회·N+1 없음). **MySQL EXPLAIN 은 실행하지 않음** (로컬에 MySQL 없음)
- `AdminLegacySchemaTest`: 별도 H2 DB 에서 unique 제약을 지우고 중복 행(같은 사용자·같은 adminId)을 만든 뒤 목록·해제·로그인과 동시 해제를 검증. 락·`FOR UPDATE` 의 실제 InnoDB 동작(next-key 락)은 H2 로 검증되지 않음

### 발견한 제약 조건
- 관리자 추가는 `admins` 에 직접 insert 해야 한다 (등록 API 없음). `password` 는 BCrypt 해시여야 함
- 풀이 `auto-commit=false` 라서(main 의 #158) 테스트에서 `JdbcTemplate` 로 직접 쓰는 정리·DDL 은 트랜잭션 안에서 실행해야 커밋된다. `AdminLegacySchemaTest` 가 `TransactionTemplate` 을 쓰는 이유. dev 에는 #158 이 없어서 dev 단독 테스트에서는 드러나지 않았고, main 대상 PR 의 CI 에서 처음 실패했다
- `DELETE /api/v1/users`(회원 탈퇴)는 `User.admin` cascade 로 관리자 행도 함께 지운다 — 관리자가 탈퇴하면 관리자가 0명이 될 수 있음. 이번 범위에서는 변경하지 않음

---

## 2026-11-04 (Actuator 노출 범위 축소)

**분류**: infra | config | test | docs

### 작업 내용
- `management.endpoints.web.exposure.include` 를 `"*"` 에서 `health,prometheus` 로 변경
- `SecurityConfig` 의 permitAll 을 `/actuator/**` 전체에서 `/actuator/health/**`, `/actuator/prometheus` 두 경로로 축소 (중복 선언 제거)
- `ActuatorExposureTest` 추가: 메인 `application.yml` 의 노출 값, health·prometheus 의 비인증 접근, 그 밖의 엔드포인트가 비인증 401 / 로그인 사용자 404 인지 검증

### 기술적 결정
- 코드베이스에서 쓰는 Actuator 경로는 `/actuator/health`(`scripts/deploy.sh`, `docker/docker-compose.yml` 헬스체크)와 `/actuator/prometheus`(`docker/monitoring/prometheus.yml`)뿐이라 두 개만 남김. `info`·`metrics` 등 나머지는 사용처가 없다
- 관리 포트 분리(`management.server.port`)는 하지 않음: 배포 스크립트·compose 헬스체크·Prometheus 대상이 모두 8080 을 쓰고, 배포 흐름은 로컬에서 검증할 수 없다
- 테스트 리소스의 `application.yml` 이 메인 `application.yml` 을 가려서 테스트는 메인의 `management` 설정을 읽지 않는다. `ActuatorExposureTest` 는 메인 파일을 직접 읽어 `DynamicPropertySource` 로 컨텍스트에 적용한다. 메트릭 내보내기는 `@SpringBootTest` 에서 기본 비활성이라 `@AutoConfigureObservability` 를 붙인다
- 변경 전 설정으로 되돌리면 3건(노출 값, 비인증 접근, 로그인 사용자 노출)이 실패하는 것을 확인

### 영향 범위
- 배포 헬스체크·compose 헬스체크·Prometheus 수집 경로는 그대로 동작한다. `/actuator` 아래의 나머지 경로는 웹에서 404(비인증은 401)
- 파일: `application.yml`, `SecurityConfig.kt`, `ActuatorExposureTest.kt`, `rules/api-conventions.md`

### 발견한 제약 조건
- 앞단 nginx 설정(`/etc/nginx/nginx.conf`)은 저장소 밖이라 `/actuator` 경로를 어떻게 프록시하는지 확인할 수 없다
- Prometheus 가 인증 없이 수집하므로 `/actuator/prometheus` 는 앱에서 열려 있다. 수집이 docker 네트워크 안에서만 이뤄지므로 외부 프록시에서는 막아도 된다

---

## 2026-11-02 (행사 다중 주최 1단계: event_hosts 도입)

**분류**: feature | db | test | docs

### 작업 내용
- `event_hosts` 테이블(V5) + `EventHost` 엔티티 추가. 기존 `events.host_id` 를 `sort_order=0` 으로 이관
- `Event.hosts` 가 진실의 원천. `Event.host`(events.host_id)는 첫 번째 주최 미러로만 유지 (`replaceHosts()` 가 함께 갱신)
- 요청: `hosts: [{hostId} | {hostName, thumbnailIndex}]` + multipart `hostThumbnails` 추가. 레거시 `hostId/hostName/hostThumbnail` 유지, 혼용 시 400 (`EventHostResolver`)
- 응답(EventResponse/V2 → 행사 목록·상세·캘린더, 알람 V1/V2): `hosts` 추가, `host` 는 첫 번째 주최로 유지
- 조회: V2 목록 `hostId` 필터를 event_hosts EXISTS 로 변경(QueryDSL·VIEW_COUNT 네이티브 모두), 페이지 쿼리의 host fetch join 제거(batch fetch), 미사용 `searchEvents()` 삭제
- 주최 삭제 차단 / EVENT_HOST 구독 매칭을 모든 주최 기준으로 변경. 구독 알림 본문은 구독한 주최 이름 사용
- `findOrCreateHost(name) { thumbnailUrl }` — 주최가 실제로 생성될 때만 로고 업로드 (기존 주최 재사용 시 고아 파일 생성 버그 수정). `HostRequest` 삭제
- dev←main 병합 후 #153 주최명 검색(`searchKeyword`)을 event_hosts 기준 EXISTS 로 재작성 (QueryDSL·VIEW_COUNT 네이티브 모두, 여러 주최 중 하나라도 일치)
- Redis 캐시 키 prefix `v2:` (`CacheConfig.CACHE_SCHEMA_VERSION`) — blue-green 중 구/신 서버가 서로의 EventResponseV2 캐시를 역직렬화하지 않도록

### 테스트
- 전체: 615 tests, 0 failures (dev 582 + 신규 33), 임시 JDK 17 사용
- MySQL 8.0.40 (일회용 로컬 인스턴스): dev 코드로 스키마 생성(운영과 동일하게 V4 까지) → 데이터 시드 → 신규 코드에서 Flyway baseline 4 → V5 적용 → `ddl-auto: validate` 통과 → 행사/주최/구독 통합 테스트 실행 (시드 데이터로 인한 건수 단정 3건 외 통과). H2 가 실행하지 못하는 VIEW_COUNT 네이티브 경로(주최명 검색·hostId 필터)는 임시 테스트로 MySQL 에서 확인

### 결정 사항
- blue-green 배포라 V5 적용 후에도 구 서버가 같은 DB 를 쓴다 → 이번 릴리스에서 `events.host_id` 를 지우지 않고 새 서버가 첫 번째 주최로 계속 기록
- 목록 쿼리(v1 목록·v2 커서/조회수·캘린더)는 `(host_id IS NOT NULL OR event_hosts 존재)` 로 주최 없는 행사를 제외 — 기존 hosts inner join 과 같은 결과. 운영에 host_id NULL 행이 있는지 확인할 수 없어 둔 조건. host_id 만 비고 event_hosts 가 있는 행(P-13 이후 생성)은 포함하므로 P-13 배포 후 #156 으로 롤백해도 목록에서 빠지지 않음. P-13 에서 event_hosts 존재 조건만 남김
- 전환 구간에 구 서버가 만든 행사는 event_hosts 행이 없을 수 있음 → `Event.hosts` 가 `host` 로 fallback, 캘린더 쿼리는 LEFT JOIN FETCH. (해당 행은 P-13 의 V6 백필 전까지 `hostId` 필터·주최 삭제 차단 조회에서 누락될 수 있음 — 삭제는 events.host_id FK 가 막음)
- `Event.createdAt` 을 `var` 로 변경 — 생성자 파라미터 `hosts` 때문에 Spring Data auditing 재인스턴스화가 실패 (entities.md 안티패턴 5)
- 마이그레이션 번호 V5: main 의 `V4__add_job_posting_sort_columns.sql` 이 V4 를 선점 (main 에 머지됨 — push 시 운영 배포 대상)
- 주최 수 상한 20 (`MAX_EVENT_HOSTS`) — 비로그인 행사 등록 API 남용 방지용 임의 상한

### 후속 작업 (Linear P-7 하위 이슈, 코드에서 `TODO(P-13)` / `TODO(P-15)` 검색)
- P-13: host_id 사용 중단 (V6 백필·FK 제거·NULL 허용 + `Event.host`·fallback 제거). **#156 이 운영에 배포된 뒤에 PR 을 연다** — 같은 배포에 섞이면 전환 중 구 서버가 만든 행사가 주최 없이 남아 500
- P-14: host_id 컬럼 삭제 (V7). P-13 이 운영에 배포된 뒤. 컬럼 삭제와 매핑 제거를 한 배포에 넣으면 전환 중 구 서버가 `Unknown column` 으로 실패하므로 두 단계로 나눔
- P-15: 레거시 요청 필드·응답 `host` 제거. 클라이언트 전환 후
- `CACHE_SCHEMA_VERSION` 규칙은 `api-conventions.md` Response DTO 체크리스트로 이동

## 2026-09-11 (듀잇 앱인토스 CORS)

**분류**: fix | test | docs

- 앱인토스 운영·테스트 WebView의 기존 공개 API 호출이 CORS 403으로 차단되는 문제를 해결한다.
- `dutyit.web.tossmini.com`, `dutyit.private-web.tossmini.com` 두 HTTPS Origin만 추가한다. 다른 미니앱 전체를 허용하는 와일드카드는 사용하지 않는다.
- 행사·채용 조회와 행사 조회수 PATCH에 기존 API를 직접 쓰며 새 API나 중간 서버는 만들지 않는다. 조회수 실제 변경 없이 OPTIONS 요청으로 검증한다.
- 허용 Origin 추가이므로 별도 CORS 테스트 클래스를 두지 않고 기존 `SecurityConfigTest`의 허용 도메인 목록을 확장한다. 병합 후 서버 배포와 실제 두 Origin의 CORS 재확인이 필요하다.
- 검증: JDK 17에서 `./gradlew test --tests 'duit.server.application.config.SecurityConfigTest'` 2개 통과, 실패 0.

## 2026-09-05 (행사 V2 주최자명 검색 추가)

**분류**: feature | performance | test | docs

### 작업 내용
- `GET /api/v2/events`의 `searchKeyword`가 행사 제목 또는 주최자명에 부분 일치하면 조회하도록 확장
- 일반 QueryDSL 조회와 `VIEW_COUNT` 네이티브 SQL 조회에 동일한 검색 조건 적용
- 행사명 검색 테스트의 빈 결과 허용 문제를 보정하고 주최자명 검색 회귀 테스트 추가
- OpenAPI 파라미터 설명과 API 규칙 문서를 실제 검색 동작에 맞게 갱신

### 테스트 결과
- `.\gradlew.bat --no-daemon test --tests "duit.server.domain.event.controller.EventControllerV2IntegrationTest"` 통과 (44개, 실패 0)

### 기술적 결정
- 응답 생성에 이미 필요한 `hosts` 조인을 검색에도 재사용해 추가 DB 조회나 애플리케이션 메모리 필터링 없이 단일 쿼리를 유지
- 기존 부분 일치 검색 의미와 커서 페이지네이션 구조를 보존
- MySQL `FULLTEXT`의 `ngram` 인덱스는 스키마 및 검색 의미 변경이 필요한 별도 최적화이므로 이번 최소 변경 범위에서는 의도적으로 도입하지 않음

### 영향 범위
- 행사 목록 API `/api/v2/events`의 `searchKeyword` 검색 대상
- DB 스키마 및 외부 의존성 변경 없음

## 2026-09-04 (운영 웹 도메인 CORS 허용)

**분류**: security | test | docs

### 작업 내용
- `SecurityConfig`의 CORS 허용 origin에 `https://dutyit.net`, `https://www.dutyit.net` 추가
- 두 운영 웹 도메인이 허용되고 유사 도메인은 거부되는 회귀 테스트 추가
- API 규칙 문서에 운영 웹 origin과 `allowedOriginPatterns` 작성 규칙 명시

### 테스트 결과
- `.\gradlew.bat test --tests "duit.server.application.config.SecurityConfigTest"` 통과

### 기술적 결정
- 운영 웹 서비스는 HTTPS origin만 허용해 평문 HTTP 접근을 허용 목록에 추가하지 않음
- `allowedOriginPatterns`는 정규식이 아니므로 일반 도메인은 escape 없이 정확한 origin 문자열로 등록

### 영향 범위
- 보안 설정: `src/main/kotlin/duit/server/application/config/SecurityConfig.kt`
- 회귀 테스트: `src/test/kotlin/duit/server/application/config/SecurityConfigTest.kt`
- 문서: `rules/api-conventions.md`, `rules/work-log.md`
- API 스키마 및 DB 스키마 변경 없음

## 2026-07-15 (PR #150 운영 데이터 기반 최종 보완)

**분류**: fix | test | docs

### 작업 내용
- 운영 API의 활성 공고 1,354건을 전수 확인해 고정 마감 319건(과거 마감 140건, 현재/미래 179건), 채용시까지 1,035건의 실제 분포를 검증
- 장기간 `채용시까지`로 남은 공고 중 고용24에서는 이미 마감된 공고가 운영 목록에 계속 노출되는 원인을 확인: 동기화가 조회 결과만 upsert하고 원본 목록에서 사라진 공고를 비활성화하지 않았음
- 고용24 목록의 전체 `wantedAuthNo`를 authoritative active snapshot으로 수집하고, 기존 활성 공고 중 snapshot에 없는 항목을 일괄 비활성화하도록 보완
- total/수집 건수/고유 ID 수가 정확히 일치하는 완전한 비어 있지 않은 snapshot에서만 정합화를 수행하도록 fail-closed 보호 조건 추가
- 상세 조회 실패 시에도 목록의 active ID는 유지해 일시적인 상세 API 장애로 정상 공고가 비활성화되지 않게 처리
- 상세 조회에 성공해 비대상 직종으로 확정된 공고는 active ID에서 제거해 과거 대상 직종 데이터가 계속 노출되지 않도록 처리
- 정렬 기준 필드 `postedAt`, `expiresAt`, `salaryMin`을 `JobPostingResponse`에 다시 노출해 클라이언트가 등록일과 정렬값을 확인할 수 있게 복구
- 기존 `{id}` 전용 커서는 기본 `CREATED_AT`에서만 호환하고, 다른 정렬에 잘못 재사용하면 `400 BAD_REQUEST`로 거부
- `SalaryType.DAILY` 문서 누락과 Testcontainers 테스트 의존성 기록을 보정

### 안전성 결정
- 목록 page 실패, total 누락/변경, 중복·빈 ID, 페이지 제한, 빈 snapshot에서는 누락 공고 비활성화를 전부 건너뛴다.
- 동시 동기화에서 오래된 snapshot이 나중에 완료되는 경우를 대비해 snapshot 시작 이후 갱신된 행은 비활성화 대상에서 제외한다.
- 내부적으로 일관된 upstream 축소·ID 교체 응답도 방어하기 위해, 동기화 전 DB 활성 공고 중 snapshot에 실제로 누락된 비율이 50%를 초과하면 적용을 중단하고 Discord 오류 알림을 보낸다. 운영에서 확인한 과거 마감 140건과 60일 초과 `채용시까지` 후보 514건을 모두 합쳐도 654/1,354(약 48.3%)이므로 최초 stale 정리는 허용한다.
- 현재 공고 엔티티에 소스 구분 값이 없으므로 fetcher가 하나일 때만 일괄 정합화를 수행한다. 향후 복수 소스 도입 전에는 소스 식별자 추가가 선행되어야 한다.
- `NOT IN` 일괄 갱신은 현재 1,354건 규모에서는 충분하며, 데이터가 크게 증가하면 임시 테이블/last-seen 방식과 실행계획을 재검토한다.

### 검증
- JDK 17에서 고용24 수집기, 동기화 서비스, 저장소 정합화 및 채용공고 API 통합 테스트 실행
- JDK 17 `./gradlew test`: 576건 실행, 573건 통과, 3건 skip, 실패 0건
- Linux CI/H2의 timestamp 정밀도 차이로 흔들리지 않도록 저장소 통합 테스트 입력 시각을 초 단위로 고정
- GitHub Actions 결과는 최종 커밋 push 후 확인

## 2026-07-13 (채용공고 목록 정렬 복구)

**분류**: fix | test | db | docs

### 작업 내용
- 고용24 상세 모델 전환 과정에서 제거됐던 채용공고 목록 `field` 파라미터와 필드별 QueryDSL 정렬을 복구
- `CREATED_AT`은 등록일 내림차순, `EXPIRES_AT`은 마감일 오름차순, `SALARY`는 최소 급여 내림차순으로 처리
- 정렬값과 `id`를 함께 담는 필드별 커서를 복구해 두 번째 페이지에서도 중복·누락 없이 같은 정렬을 유지
- 고용24 목록/상세 응답에서 마감일과 최소 급여를 정규화해 `expires_at`, `salary_min`에 저장하고 기존 데이터 backfill 및 정렬 인덱스를 추가하는 Flyway V4 마이그레이션 작성
- PR 리뷰를 반영해 `salTpNm`의 `만원` 금액을 원 단위로 환산하고, SQL backfill과 JPA 인덱스 방향을 운영 스키마 정의에 맞춤
- 운영 1,313건 전수 검증 후 마감순에서 채용시까지 공고가 사라지지 않도록 null-last cursor를 적용하고, 과거 마감 공고를 조회/migration 양쪽에서 제외
- 연봉·월급·시급·일급 원금을 직접 비교하지 않고 연간 추정액으로 환산해 급여순 의미를 통일하고 `DAILY` 급여 필터 추가
- 최신순 기준을 내부 적재 시각이 아닌 고용24 `regDt` 기반 `postedAt`으로 변경하고, 기존 id 전용 커서는 기본 정렬에서 호환
- 마감 당일 자정부터 비활성화되던 날짜 경계를 당일 전체 포함으로 수정
- Docker 사용 가능한 CI에서는 Testcontainers MySQL 8로 V4 CTE/정규식/오버플로 backfill을 실제 실행해 검증
- 배포 직후 기존 `postedAt`은 `createdAt`으로 임시 backfill되며, `ApplicationReadyEvent` 전체 동기화 완료 후 고용24 `regDt`로 교정됨
- null-last 정렬은 현재 운영 1,313건 규모에서 허용하며, 데이터 증가 시 MySQL 실행계획과 filesort 비용을 재검토
- 세 정렬 옵션과 `EXPIRES_AT` 커서 페이지 이동 통합 테스트 추가

### 원인
- 채용공고 모델을 고용24 상세 응답 중심으로 개편한 커밋에서 `JobPostingSortField`, DTO의 `field`, 필드별 커서/정렬 로직이 함께 삭제됨
- Spring MVC는 미선언 쿼리 파라미터 `field`를 무시했고 저장소가 `id DESC`를 고정 적용해 모든 정렬 옵션이 최신순으로 응답됨

### 검증
- JDK 17에서 채용공고 통합 테스트, 고용24 매퍼/수집 테스트 및 전체 테스트 실행

## 2026-06-25 (PR #147 GitHub Actions 권한 실패 대응)

**분류**: ci | docs

### 작업 내용
- PR #147 실패 로그 확인 결과, 애플리케이션 테스트는 `540 tests run, 538 passed, 2 skipped, 0 failed`로 통과
- 실패 원인은 fork PR에서 `GITHUB_TOKEN`이 read-only로 제한되어 `Post coverage comment`와 `mikepenz/action-junit-report`의 check 생성이 `Resource not accessible by integration`으로 실패한 것
- fork PR에서는 쓰기 권한이 필요한 coverage comment / JUnit check 게시 단계를 건너뛰고, 같은 저장소 PR에서만 실행되도록 `.github/workflows/test.yml` 조건 추가

### 테스트
- 원격 로그 확인: `gh run view 28015475475 --repo klaus9267/duit_server --job 83214886548 --log`

### 결정 사항
- 테스트 실행 자체는 유지하고, 권한이 필요한 게시 단계만 조건부 실행한다. fork PR에서도 실제 테스트 실패는 `Run tests` 단계에서 그대로 실패로 드러난다.

## 2026-06-24 (간호조무사 채용공고 노출 제외)

**분류**: fix | test | docs

### 작업 내용
- 고용24 채용공고 수집 `occupation` 필터에서 간호조무사 직종코드 `307500`을 제거하고, 간호사 대상 코드 `304000|304001|304002`만 요청하도록 변경
- 외부 API 응답에 비대상 직종이 섞여 들어올 경우를 대비해 `JobPosting.NURSE_TARGET_JOB_CODES` / `isNurseTarget()` 기준으로 수집 결과를 한 번 더 필터링
- 기존 DB에 이미 저장된 `307500` 공고가 계속 노출되지 않도록 채용공고 목록 QueryDSL 조건에 허용 직종코드 필터 추가
- 채용공고 통합 테스트 fixture에 `jobsCd` 입력을 분리하고, 간호조무사 직종코드 공고가 목록에서 제외되는 회귀 테스트 추가

### 테스트
- 통과: `./gradlew test --tests "duit.server.infrastructure.external.job.work24.Work24JobFetcherTest" --tests "duit.server.domain.job.controller.JobPostingControllerIntegrationTest"` (임시 JDK 17 사용)

### 결정 사항
- 수집 단계만 수정하면 기존 활성 `307500` 데이터가 목록에 남을 수 있어, 조회 단계에도 동일한 허용 코드 조건을 적용한다.

## 2026-06-23 (고용24 채용공고 필터 원문 매칭 보정)

**분류**: fix | test | docs

### 작업 내용
- 채용공고 조회의 `workRegions`, `employmentTypes` 필터가 고용24 원문 주소/고용형태에서도 매칭되도록 수정
- 지역은 `regionCd` 시도 코드 prefix를 우선 사용하고, 코드가 없는 데이터만 원문 주소 별칭으로 fallback
- 고용형태는 `empTpCd` 고용24 코드(`10/11`, `20/21`, `4`)를 우선 사용하고, 코드가 없는 데이터만 원문 고용형태 문구로 fallback
- `Work24CodeMapper`가 우편번호 괄호 또는 5자리 우편번호 접두를 제거한 뒤 지역/구군을 파싱하도록 보강
- 고용24 원문 형태와 코드/원문 불일치 케이스 회귀 테스트 추가

### 테스트 결과
- `JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ./gradlew test --tests "duit.server.domain.job.controller.JobPostingControllerIntegrationTest"` 통과
- `JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ./gradlew test --tests "duit.server.infrastructure.external.job.work24.Work24CodeMapperTest"` 통과

### 기술적 결정
- 스키마 변경 없이 기존 `regionCd`, `empTpCd`, 원문 필드를 조합해 필터를 보정 → 즉시 배포 가능하고 기존 수집 데이터에도 적용됨
- 강원/전북은 구 행정코드와 특별자치도 전환 후 코드를 모두 prefix로 허용
- 고용24 지역/고용형태 코드는 원문 문자열보다 더 명확하므로, 코드가 있으면 코드만 authoritative하게 사용하고 원문 문자열은 코드가 비어 있을 때만 사용
- 지역 원문 fallback은 주소 시작 또는 우편번호 직후 시작 지점만 매칭해 `경기도 광주시`가 `광주광역시` 필터에 걸리는 오탐을 방지

### 영향 범위
- 채용공고 조회 API `/api/v1/job-postings`
- 고용24 코드 매퍼
- DB 스키마 변경 없음

### 발견한 제약 조건
- 라이브 데이터의 `workRegion`은 `(07516) 서울특별시...`처럼 우편번호가 앞에 올 수 있음
- 라이브 데이터의 `empTpNm`은 `정규직`/`계약직`이 아니라 `기간의 정함이 없는/있는 근로계약` 원문일 수 있음

## 2026-05-09 (구독 도메인 + 알림 발송 시스템 신설)

**분류**: feat | refactor | test | docs

### 작업 내용
- **구독(Subscription) 도메인 신설**: 5종 type (`EVENT_KEYWORD`, `EVENT_HOST`, `EVENT_TYPE`, `JOB_KEYWORD`, `JOB_COMPANY`) 을 단일 폴리모픽 entity + `init` invariant 로 관리. dedup 은 `SubscriptionRepository.existsBy...` 4쌍 + factory 명시 체크 (MySQL UNIQUE NULL distinct 한계)
- **Strategy 패턴**: `SubscriptionFactory` 인터페이스 + 5 `@Component` 구현체. `type / create / toResponse` 책임 응집. `SubscriptionService` 가 `List<SubscriptionFactory>` 자동 주입 + `init {}` 누락 검증 (Fail-Fast)
- **응답 폴리모픽**: `SubscriptionResponse` sealed interface + 5 자식 + `SubscriptionTargetHost/Company` mini DTO. `@Schema(oneOf = [...])` 로 Swagger 분기. 새 type 추가 시 자식 클래스 1개만 추가
- **`SubscriptionType.toAlarmType()` 확장 함수**: when exhaustive 로 `SubscriptionType` ↔ `AlarmType` 1:1 매핑 한 곳에 응집. 새 type 추가 시 컴파일 에러로 강제 동기화
- **알람 도메인 확장**: `Alarm.event` nullable + `jobPosting` 추가, XOR invariant `init` 블록. `AlarmType` 5종 (`EVENT_SUBSCRIPTION_*`, `JOB_SUBSCRIPTION_*`) 추가
- **알람 응답 V2**: `AlarmResponseV2` + `AlarmTargetResponse` sealed interface (Event/JobPosting). V1 후방호환 위해 `findByUserIdAndEventIsNotNull` 분기 추가 → V1 클라이언트는 event 알람만 받음
- **`AlarmControllerV2`** (`api/v2/alarms`): GET 폴리모픽 응답 1 엔드포인트. read/delete 는 V1 공유
- **매칭 + 알림 발송**: `EventSubscriptionMatcher` / `JobSubscriptionMatcher` 도메인 단위 2 클래스. `SubscriptionNotificationService` 가 매칭 → Alarm dedup 저장 → FCM 발송. 알람 content 는 type 별 when 분기
- **훅**: `EventService.createEvent(autoApprove=true)` + `EventService.updateStatus(PENDING → non-PENDING)` + `JobSyncService.upsertAll` 신규 `isActive` insert 시 → `notifyOnEventApproved` / `notifyOnJobPostingCreated`
- **Flyway 도입**: `V1__create_subscriptions.sql` + `V2__extend_alarms_for_subscription.sql`. `application*.yml` 의 `ddl-auto: validate` + `flyway enabled`
- **CRUD API**: `SubscriptionController` (`api/v1/subscriptions`) — POST 단일 통합 DTO + GET `?type=` enum 필터 + DELETE 본인만

### 테스트 결과
- `./gradlew test` 전체 BUILD SUCCESSFUL (30s)
- `AlarmServiceIntegrationTest` 에 V1/V2 분리 검증 케이스 추가 (`findByUserIdAndEventIsNotNull` vs `findByUserId`)
- `SubscriptionNotificationServiceIntegrationTest` 신설 (4 케이스: EVENT_HOST 매칭, EVENT_KEYWORD 부분일치 + 미매칭 분리, dedup 중복 호출, JOB_KEYWORD 매칭)
- 영향받은 unit test 3곳 (`EventServiceUnitTest`, `EventServiceCacheTest`, `JobSyncServiceTest`) 에 `SubscriptionNotificationService` mock 추가

### 기술적 결정
- **단일 폴리모픽 entity**: 마스터 플랜(`docs/plans/2026-03-05-...`)의 `EventSubscription` / `JobSubscription` 분리안 대신 단일 `Subscription` 테이블. 통합 조회 빈번 + 데이터 소량(사용자당 수십 건) 이라 SINGLE_TABLE 최적
- **POST DTO 단일 / Response 폴리모픽**: 클라이언트 단순성(Flutter) 위해 Request 는 nullable 필드 단일 DTO. 응답은 OCP 위해 sealed interface
- **Alarm V1 후방호환 유지**: 기존 클라이언트 응답 스키마(`event` non-null) 보존 위해 V1 은 `event IS NOT NULL` 필터, V2 는 폴리모픽 응답으로 분리
- **dedup 책임 분배**: 이벤트 알람은 DB UNIQUE `(user_id, event_id, type)`. 채용 알람(event_id IS NULL)은 NULL distinct 로 DB UNIQUE 미작동 → `AlarmRepository.existsByUserIdAndJobPostingIdAndType` 명시 체크
- **Matcher 도메인 단위**: `EventSubscriptionMatcher` 안에서 KEYWORD/HOST/TYPE 3종 when 분기. 매칭 정책 1개라 sub-type 별 5 클래스로 분리할 가치 낮음. 새 도메인(예: Hospital subscription) 추가 시 새 Matcher 추가
- **알람 content 위치**: `SubscriptionNotificationService` 내 type 별 when 분기. `SubscriptionFactory` 에 `buildAlarmContent` 추가 안 함 — 알람 도메인 의존이 factory 에 들어가는 것 회피

## 2026-04-19 (고용24 목록 응답 누락 필드 및 회사 사업자번호 매핑 보강)

**분류**: refactor | test | docs

### 작업 내용
- `JobCompany`에 `businessNumber` 필드를 추가하고, 고용24 목록 응답의 `busino`를 회사 식별 키로 사용할 수 있게 정리
- `JobSyncService`에서 회사 조회 시 `businessNumber`를 우선 사용하고, 없을 때만 회사명으로 fallback 하도록 조정
- `Work24ApiResponse.WantedItem`에 목록 응답 누락 필드 `busino`, `infoSvc`, `zipCd`, `strtnmCd`, `basicAddr`, `detailAddr`와 `indTpNm`까지 추가
- `Work24JobFetcher` sanitize whitelist에도 같은 태그를 포함시켜 실제 XML 응답에서 값이 누락되지 않도록 수정
- `JobFetchResult`에도 사업자등록번호, 정보제공처, 주소 분해 필드를 추가해 목록 응답 원문 정보를 이후 단계에서 계속 활용할 수 있게 유지
- `Work24ApiResponseTest`, `Work24JobFetcherTest`, `JobSyncServiceTest`, `JobPostingTest`를 현재 정책에 맞게 갱신
- 메인 코드에서 이미 제거된 사람인 매퍼에 매달려 있던 `SaraminCodeMapperTest` 고아 테스트를 정리해 전체 테스트 컴파일이 다시 가능하게 복구

### 테스트 결과
- `./gradlew test --tests "duit.server.infrastructure.external.job.work24.Work24ApiResponseTest" --tests "duit.server.infrastructure.external.job.work24.Work24JobFetcherTest" --tests "duit.server.domain.job.service.JobSyncServiceTest" --tests "duit.server.domain.job.entity.JobPostingTest"` 통과
- `./gradlew test` 전체 통과

### 기술적 결정
- **회사 식별 우선순위**: `busino`가 있으면 `businessNumber` 기준으로 회사를 재사용하고, 없을 때만 `corpNm` fallback
- **목록 응답 보존 강화**: 고용24 목록 응답에서 이미 제공하는 값은 DTO/수집 결과에 그대로 싣고, sanitize 단계에서 잘리지 않게 whitelist까지 함께 관리

## 2026-04-14 (채용공고 상세 엔티티 구조 재정의 시작)

**분류**: refactor | test | docs

### 작업 내용
- `JobPosting`에서 기존 정규화 필드(`title`, `companyName`, `jobCategory`, `salaryMin` 등)를 걷어내고, 고용24 상세 응답의 `wantedInfo` / `empchargeInfo`를 실제 엔티티 구조로 평탄화
- `sourceType`, `externalId`도 제거하고 `wantedAuthNo` 단일 식별자로 단순화
- `corpInfo`는 별도 `JobCompany` 엔티티로 분리하고 `JobPosting.company` 1:1 연관관계로 연결
- 축약된 고용24 필드명(`mltsvcExcHope`, `staAreaRegionCd`, `walkDistCd` 등)에 의미 주석 추가
- 첨부 파일 / 키워드 목록은 `ElementCollection`으로 구조화
- `wantedAuthNo` 고유성은 테이블 레벨 제약 대신 `@Column(unique = true)`로 단순화
- 고용24 상세 XML 원문(`detailRaw`) 저장은 제거하고 구조화 필드만 유지
- `JobPostingResponse`도 정규화된 `title`, `companyName` 같은 이름 대신 엔티티 필드명을 그대로 따라가도록 정리
- `JobCompanyResponse`는 `JobPostingResponse` 안에 중첩하지 않고 별도 DTO 파일로 분리
- `JobPostingResponse` / `JobCompanyResponse`에 Swagger `@Schema` 설명을 추가해 축약 필드 의미를 문서에서 바로 확인 가능하게 정리
- `JobCompanySnapshot`을 제거하고, `JobPosting.company`를 `ManyToOne`으로 바꿔 여러 공고가 하나의 `JobCompany`를 공유할 수 있게 정리
- `JobPosting.updateWork24Detail()` / `changeCompany()` 도메인 메서드로 회사 연결을 단순화
- `job_postings` 엔티티에는 Hibernate `@Comment`를 추가해 DB Structure 화면에서 컬럼 의미가 보이도록 정리
- `JobPostingTest`를 새 구조 기준으로 재작성

### 테스트 결과
- 아직 미실행. 현재는 엔티티를 기준점으로 먼저 갈아엎는 단계라, 이후 채용공고 수집/조회 코드와 테스트를 새 구조에 맞춰 순차 정리해야 함

### 기술적 결정
- **엔티티 우선 리모델링**: 기존 조회/수집 코드 호환보다 최종 엔티티 구조를 먼저 확정
- **고용24 상세 중심 모델**: `JobPosting`은 고용24 상세 응답 구조를 직접 담고, 앱 메타데이터도 `wantedAuthNo`, `isActive`만 최소로 유지
- **기업 정보만 분리**: `corpInfo`만 `JobCompany`로 떼고 나머지 상세 필드는 `JobPosting`에 평탄화

## 2026-04-11 (디바이스 토큰 중복 데이터 복구 대응)

**분류**: fix | ops | test | docs

### 작업 내용
- 운영에서 바로 실행할 수 있도록 `scripts/sql/deduplicate_user_device_tokens.sql` 추가
- `user_device_tokens.token` 유니크 제약을 안전하게 재적용하는 `scripts/sql/add_user_device_tokens_unique_constraint.sql` 추가
- `UserDeviceToken` 엔티티에 `uk_user_device_tokens_token` 유니크 제약과 `idx_user_device_tokens_user_id` 인덱스를 다시 선언해 코드/운영 스키마 정합성 복구
- `UserService.registerDeviceToken()`를 단건 조회(`findByToken`)에서 리스트 조회(`findAllByToken`)로 변경해, 중복 dirty data가 있어도 500 대신 정책적으로 처리되게 보강
- 같은 사용자의 중복 row는 허용적으로 통과시키고, 다른 사용자 소유 토큰이 섞인 경우만 `IllegalStateException`으로 충돌 처리
- `UserServiceUnitTest`에 dirty data 방어 케이스 추가

### 테스트 결과
- `./gradlew test --tests "duit.server.domain.user.service.UserServiceUnitTest" --tests "duit.server.domain.user.controller.UserControllerIntegrationTest"` 통과

### 기술적 결정
- **운영 정리 우선**: dirty data는 SQL로 정리하고, 앱은 그 정리 작업이 끝나기 전까지도 500 없이 버티도록 보강
- **유니크 정책 유지**: 토큰 자동 이전은 하지 않고, 다른 사용자 토큰이면 계속 충돌로 거부
- **방어 로직 최소화**: 서비스에서 다건 조회 후 소유자만 판별해 현재 정책을 유지하면서 런타임 예외만 제거

### 운영 적용 순서
1. `scripts/sql/deduplicate_user_device_tokens.sql` 실행
2. 중복 재조회 결과가 0건인지 확인
3. `scripts/sql/add_user_device_tokens_unique_constraint.sql` 실행
4. 새 앱 배포

---

## 2026-04-06 (디바이스 토큰 선검증 + 범위 정리)

**분류**: refactor | test | docs

### 작업 내용
- `PATCH/DELETE /api/v1/users/device/{token}` 입력을 컨트롤러에서 표준 Bean Validation(`@NotBlank`, `@Pattern`)으로 선검증
- `UserService`의 `trim + require` 정규화/검증 로직 제거
- 구 호출부 하위 호환을 위해 `UserService.updateDevice()`를 `registerDeviceToken()` 위임 메서드로 유지
- 디바이스 토큰 등록/삭제는 `user_device_tokens`를 계속 사용하되, `User.deviceToken` 대표 토큰도 함께 관리하도록 조정
- 알림 경로는 기존 대표 토큰(`users.device_token`) 기준을 유지하고, 멀티 디바이스 푸시 발송 변경은 적용하지 않음
- 사용자 테스트를 현재 정책에 맞게 재정렬

### 테스트 결과
- `./gradlew test --tests "duit.server.domain.user.service.UserServiceUnitTest" --tests "duit.server.domain.user.controller.UserControllerIntegrationTest" --tests "duit.server.domain.alarm.service.AlarmServiceUnitTest" --tests "duit.server.domain.alarm.service.AlarmServiceIntegrationTest"` 통과

### 기술적 결정
- **입력 검증 계층 이동**: 디바이스 토큰 형식 검증은 서비스가 아니라 컨트롤러의 표준 Bean Validation에서 처리
- **범위 분리 유지**: 멀티 디바이스 저장과 멀티 디바이스 푸시 발송은 분리해서 단계적으로 적용
- **대표 토큰 유지**: 알림 기능이 아직 단일 토큰 전제이므로 `users.device_token`을 당분간 유지

---

## 2026-04-06 (알람 멀티 디바이스 토큰 전환)

**분류**: refactor | test | docs

### 작업 내용
- `AlarmService`가 새 알림이 생성된 사용자들의 `user_device_tokens`를 조회해 멀티 디바이스로 FCM 발송하도록 전환
- `BookmarkRepository.findEligibleUsersForAlarms()`가 `u.deviceTokens`를 조인해 디바이스 토큰 보유 사용자만 선별하도록 조정
- 조회된 사용자의 `deviceTokens` 컬렉션을 그대로 사용해 FCM 발송 토큰을 구성
- 알람 단위/통합 테스트를 멀티 토큰 기준으로 갱신

### 테스트 결과
- `./gradlew test --tests "duit.server.domain.alarm.service.AlarmServiceUnitTest" --tests "duit.server.domain.alarm.service.AlarmServiceIntegrationTest"` 통과

### 기술적 결정
- **기존 역할 유지**: `findEligibleUsersForAlarms()`는 여전히 "실제로 푸시를 보낼 수 있는 사용자"를 선별하는 역할을 유지
- **멀티 디바이스 우선**: 실제 푸시 발송은 `User.deviceToken` 대표 토큰이 아니라 `user_device_tokens` 전체를 기준으로 처리
- **대표 토큰 잔존**: `User.deviceToken`은 레거시 앱 호환용으로만 유지하고, 알림 경로에서는 더 이상 의존하지 않음

---

## 2026-04-05 (멀티 디바이스 FCM 토큰 전환 구현 적용)

**분류**: feature | refactor | test

### 작업 내용
- 실제 코드에 `UserDeviceToken` 엔티티 / `UserDeviceTokenRepository` 추가
- `user_device_tokens` 기반으로 등록/삭제/조회 로직 전환
- `UserController`
  - `PATCH /api/v1/users/device/{token}`를 "교체"가 아닌 "추가 등록"으로 전환
  - `DELETE /api/v1/users/device/{token}` 추가로 현재 기기 로그아웃 지원
- `UserService`
  - 같은 사용자의 중복 등록은 no-op 처리
  - 다른 사용자가 이미 가진 토큰은 `IllegalStateException`으로 409 충돌 처리
- `AlarmService` 멀티 디바이스 푸시 전환은 후속 범위로 분리
- `BookmarkRepository` 알람 대상 조회 조건은 기존 대표 토큰 기준 유지
- `TestFixtures`, `DummyDataGenerator`, 사용자/알람 테스트를 멀티 디바이스 모델로 갱신

### 테스트 결과
- `./gradlew test --tests "duit.server.domain.user.service.UserServiceUnitTest" --tests "duit.server.domain.user.controller.UserControllerIntegrationTest" --tests "duit.server.domain.alarm.service.AlarmServiceUnitTest" --tests "duit.server.domain.alarm.service.AlarmServiceIntegrationTest"` 통과

### 기술적 결정
- **전역 유니크 토큰 유지**: 같은 FCM 토큰이 여러 사용자에게 매달리지 않도록 유지해 계정 전환 시 알림 혼선을 방지
- **등록 idempotent**: 같은 사용자의 동일 토큰 재등록은 성공 처리하고 중복 row는 만들지 않음
- **삭제 idempotent**: 로그아웃 시 현재 사용자 + 현재 토큰만 삭제하고, 이미 없어도 실패시키지 않음

### 영향 범위
- `domain/user/` — 디바이스 토큰 엔티티/리포지토리, 서비스/컨트롤러 전환
- `support/fixture/`, `util/DummyDataGenerator.kt` — 멀티 디바이스 모델 반영

---

## 2026-03-12 (채용공고 큐레이션 — 2~4단계: 스케줄러, 클라이언트 API, 비동기, 테스트, E2E)

**분류**: feature | test

### 작업 내용
- **스케줄러**: `JobSyncScheduler` — `@Scheduled(cron = "0 0 */3 * * *")` 3시간마다 수집, `@Profile("prod")`, `@EventListener(ApplicationReadyEvent)` 앱 시작 시 즉시 실행
- **비동기 수집**: `JobSyncService.syncAll()` → `fetchAllAsync()`로 `CompletableFuture.supplyAsync` 병렬 fetch → 결과 순차 upsert
- **클라이언트 API (커서 페이지네이션)**:
  - `JobPostingController` — `GET /api/v1/job-postings` (목록), `GET /api/v1/job-postings/{id}` (상세)
  - `JobBookmarkController` — `POST /api/v1/job-bookmarks/{id}/toggle` (북마크 토글)
  - 필터: workRegions, employmentTypes, salaryTypes, closeTypes, sourceTypes, searchKeyword, onlyBookmarked
  - 정렬: `id DESC` 고정
  - QueryDSL 기반 동적 쿼리 (`JobPostingRepositoryImpl`)
- **DTO**: JobPostingResponse, JobPostingCursorPaginationParam, JobPostingCursor, JobBookmarkToggleResponse
- **테스트 (29개 신규)**:
  - `JobSyncSchedulerTest` — 스케줄러 호출 검증 (MockK)
  - `JobSyncServiceTest` — 비동기 병렬 fetch 검증 2개 추가
  - `JobPostingControllerIntegrationTest` — 15개 (목록/필터/검색/정렬/상세/페이지네이션)
  - `JobBookmarkControllerIntegrationTest` — 6개 (토글/비활성/미인증/필터/isBookmarked)
  - `TestFixtures` — jobPosting(), jobBookmark() 팩토리 추가
- **SecurityConfig**: `/api/v1/job-postings`, `/api/v1/job-postings/{jobPostingId}` GET 공개

### E2E 검증 결과 (고용24, 2026-03-12)
- `POST /api/v1/job-sync/trigger` → 1,608건 수집 완료
- `GET /api/v1/job-postings?size=3` → 200 OK, 커서 페이지네이션 정상
- `GET /api/v1/job-postings?searchKeyword=간호&size=3` → 200 OK, 제목 검색 정상
- `GET /api/v1/job-postings?workRegions=SEOUL&size=3` → 200 OK, 서울 필터 정상
- `GET /api/v1/job-postings?employmentTypes=FULL_TIME&size=2` → 200 OK
- `GET /api/v1/job-postings?sortField=POSTED_AT&size=2` → 200 OK
- `GET /api/v1/job-postings/1608` → 200 OK, 상세 정상
- `GET /api/v1/job-postings/99999` → 404 NOT_FOUND, 전역 예외처리 정상
- 커서 페이지네이션 2페이지 이동 정상 (ID 연속성 확인)

### 기술적 결정
- **CompletableFuture.supplyAsync**: 기존 코드베이스 패턴(DiscordService의 CompletableFuture.runAsync) 따름. @Async 대신 직접 CompletableFuture 사용
- **@Profile("prod")**: 스케줄러는 prod에서만 실행. 로컬/테스트에서 3시간마다 수집 방지
- **커서 페이지네이션**: 기존 Event 목록 API와 동일한 CursorPageResponse 패턴 사용
- **QueryDSL 동적 쿼리**: 필터 조건을 BooleanBuilder로 동적 조합. 기존 EventRepositoryImpl 패턴 따름

### 영향 범위
- `domain/job/controller/` — JobPostingController, JobBookmarkController (신규)
- `domain/job/dto/` — 5개 DTO 클래스 (신규)
- `domain/job/repository/` — JobPostingRepositoryCustom, JobPostingRepositoryImpl, JobBookmarkRepository (신규)
- `domain/job/service/` — JobPostingService, JobBookmarkService (신규), JobSyncService (비동기 리팩토링)
- `application/scheduler/JobSyncScheduler.kt` (신규)
- `application/config/SecurityConfig.kt` — job-postings GET 공개 추가
- 전체 테스트 통과, 빌드 성공

### 커밋 이력 (dev 브랜치, 15개)
1. feat: 채용공고 entity 생성
2. feat: 채용공고 수집 인터페이스 및 공통 DTO 정의
3. feat: 사람인 API 채용공고 수집기 구현
4. feat: 고용24 API 채용공고 수집기 구현
5. feat: 채용공고 동기화 서비스 구현
6. chore: 채용공고 수집을 위한 설정 추가
7. docs: AGENTS.md 코딩 규칙 업데이트
8. feat: 채용공고 동기화 스케줄러 구현
9. feat: 채용공고 클라이언트 API DTO 구현
10. feat: 채용공고 조회 QueryDSL 및 북마크 Repository 구현
11. feat: 채용공고 조회 및 북마크 서비스 구현
12. feat: 채용공고 REST API 엔드포인트 구현
13. refactor: 채용공고 수집 fetcher 병렬 실행으로 변경
14. test: 채용공고 스케줄러 및 서비스 단위 테스트 추가
15. test: 채용공고 조회 및 북마크 통합 테스트 추가

---

## 2026-03-10 (채용공고 큐레이션 — 1단계: 수집 기능 구현)

**분류**: feature

### 작업 내용
- **Entity**: `JobPosting`, `JobBookmark` 엔티티 + 6개 enum (SourceType, CloseType, EmploymentType, SalaryType, WorkRegion, EducationLevel)
- **Repository**: `JobPostingRepository` (findBySourceTypeAndExternalId, findByIsActiveTrueAndExpiresAtBefore)
- **인터페이스**: `JobFetcher` (sourceType, fetchAll)
- **수집 서비스**: `JobSyncService` (upsert 오케스트레이션 + 만료 비활성화)
- **사람인 Fetcher**: `SaraminApiResponse` + `SaraminCodeMapper` + `SaraminJobFetcher` (RestClient, 페이지네이션, salary 코드→범위 매핑)
- **고용24 Fetcher**: `Work24ApiResponse` (XML) + `Work24CodeMapper` + `Work24JobFetcher` (XmlMapper, 페이지네이션)
- **build.gradle**: `jackson-dataformat-xml` 의존성 추가
- **application.yml**: `WORK24_KEY` 환경변수명 수정 (`WORK24_AUTH_KEY` → `WORK24_KEY`)
- **테스트**: SaraminCodeMapperTest (77개), Work24CodeMapperTest (74개), JobSyncServiceTest (4개)

### E2E 검증 결과 (고용24)
- 1,452건 실제 수집 성공
- workRegion/workDistrict 정상 파싱 (INCHEON→남동구, GYEONGNAM→김해시 등)
- closeType: "채용시까지 26-03-29" → ON_HIRE 정상 처리
- salaryType/salaryMin/salaryMax 정상 매핑

### 기술적 결정
- **고용24 날짜 형식**: API 문서와 달리 `yy-MM-dd` 형식으로 반환됨. `yyyyMMdd`, `yyyy-MM-dd`, `yy-MM-dd` 3종 포맷 순차 파싱으로 대응
- **고용24 closeDt 복합 형태**: "채용시까지  26-03-29" → `contains("채용시까지")` 체크로 ON_HIRE 처리
- **extractDistrict**: 고용24 region이 "시도 구" 2단어 구조 → `dropLast(1)` 제거하고 `drop(1).joinToString` 사용

### 영향 범위
- `domain/job/` — 엔티티, 리포지토리, 서비스 (신규)
- `infrastructure/external/job/` — Fetcher 인터페이스, DTO, 사람인/고용24 구현체 (신규)
- `build.gradle` — XML 의존성 추가
- `application.yml` — 환경변수명 수정
- 전체 테스트 통과, 빌드 성공

### 다음 단계
- 사람인 API 키 발급 후 사람인 E2E 검증
- 2단계: JobSyncScheduler (cron 3시간마다)
- 3단계: 클라이언트 API (목록/필터/검색/북마크/정렬)

---

## 2026-02-27 (Phase 3 Caffeine 케시 교체)

**분류**: performance | refactor

### 작업 내용
- `build.gradle`: `com.github.ben-manes.caffeine:caffeine` 의존성 추가
- `CacheConfig.kt`: `RedisCacheManager` 전면 제거 → `CaffeineCacheManager` 교체 (events-5m 5분, events-3m 3분, maxSize 2000)
- `IntegrationTestSupport.kt`: `@BeforeEach clearCaches()` 추가 — Caffeine이 실제로 동작하면서 테스트 간 케시 오염 발생(에 대한 한 건 FAIL 수정)
- `docs/blog-traffic-optimization-phase2.md`: "Redis CPU 경쟁" 표현 제거 → Grafana 실측 기반 수정 (Redis CPU 2%, Spring Boot CPU 218%)

### 테스트 결과
**퀴 테스트** (quick-test.js: 500→1000→2000→3000 VU):
- 3,000 VU 전체 PASS, P95: 1,500ms, Error: 0.00%
- 이전 Redis @Cacheable: 1,000 VU부터 다운그레이드

**풀 테스트** (local-cache-breakpoint-test.js: 다양한 정렬+50% 인증):
- 500 VU PASS (P95 1,110ms), 1,000 VU부터 FAIL (P95 4,477ms)
- 풀 테스트 병목: VIEW_COUNT 정렬(캐싱 제외) + 인증 요청 50%(로그인 사용자 북마크 조회)

### 기술적 결정
- **Caffeine 선택 이유**: 단일 서버에서 Redis 라운드트립 + JSON 직렬화/역직렬화 오버헤드 완전 제거. `@Cacheable` / `@CacheEvict` 코드 변경 없이 CacheConfig.kt만 교체
- **Redis 의존성 유지**: ViewCount 등 일부 기능이 Redis를 여전히 사용할 수 있슴. 나중 스케일 아웃 시 Redis 글로벌 캐시로 복귀 가능
- **TestCacheConfig 유지**: 테스트에서는 여전히 `SimpleCacheManager` 사용. `clearCaches()`로 테스트 간 오염 방지
- **Grafana 실측 발견**: Redis CPU 2%(실제 빑르지 않음), Spring Boot CPU 218% 현횩 → 블로그 "Redis CPU 경쟁" 설명 수정

### 영향 범위
- `build.gradle` — caffeine 의존성 추가
- `application/config/CacheConfig.kt` — RedisCacheManager → CaffeineCacheManager
- `test/.../IntegrationTestSupport.kt` — clearCaches() 추가
- `docs/blog-traffic-optimization-phase2.md` — Redis CPU 경쟁 설명 수정
- 전체 테스트 337개 통과, 빌드 성공

### 다음 단계 후보
- Caffeine 코드 변경 코밀 (main 브랜치는 아직 미커밋)
- 프로덕션에서 Caffeine 적용 후 세시 Phase 3 성능 측정
---

## 2026-02-26 (Redis 캐싱 리팩토링 — 수동 Cache-Aside → Spring @Cacheable)

**분류**: refactor | performance

### 작업 내용
- 수동 Cache-Aside 패턴(EventCacheService 153줄) 전체 삭제 → Spring `@Cacheable` 기반으로 전환
- `CacheConfig.kt` 재작성: `RedisCacheManager` + `@EnableCaching` + `CacheErrorHandler`(Redis 장애 시 투명 처리)
- `EventQueryService.kt` 신규: `@Cacheable(cacheResolver = "eventCacheResolver")` 메서드로 캐시 조회 위임
- `EventCacheResolver.kt` 신규: 정렬 필드별 캐시 선택 (CREATED_AT/ID → events-5m, START_DATE/RECRUITMENT_DEADLINE → events-3m)
- `EventCacheEvictService.kt` 신규: 행사 CRUD/스케줄러 시 전체 evict (`@CacheEvict(allEntries=true)`)
- `EventCursorPaginationParam.kt`: `cacheKey()` 메서드 추가 (정렬필드+상태필터+타입+사이즈+커서 조합)
- `EventService.kt`: 캐시 로직 전부 제거, `EventQueryService`/`EventCacheEvictService`로 위임
- `EventStatusScheduler.kt`: `incrementVersion()` → `evictAll()` 교체
- `TestCacheConfig.kt` 신규: `@Profile("test")` + `SimpleCacheManager`(ConcurrentMapCache)
- `EventCacheServiceTest.kt` 삭제 (720줄), `EventServiceCacheTest.kt` 재작성 (mock 기반)
- `EventServiceUnitTest.kt`: EventCacheService mock 제거, EventQueryService/EventCacheEvictService mock 추가
- `EventStatusSchedulerUnitTest.kt`: EventCacheEvictService mock으로 교체

### 기술적 결정
- **수동 Cache-Aside 제거 이유**: 매 요청마다 `isCacheable()` 6개 조건 → `buildCacheKey()` (Redis GET for version) → L1(ConcurrentHashMap) 체크 → L2(Redis) 체크 → 분기 처리. 저부하(~1000 VU)에서 이 오버헤드가 DB 직접 쿼리보다 느림 (k6 프로덕션 측정으로 확인)
- **Spring @Cacheable 선택**: AOP 기반으로 서비스 코드와 캐시 로직 완전 분리. 수동 L1+L2+버전 관리 153줄 → @Cacheable 어노테이션 1줄
- **EventQueryService 별도 서비스로 분리**: Spring `@Cacheable`은 AOP 프록시 기반이라 같은 클래스 내 self-invocation 시 캐시 적용 안 됨. EventService.getEvents() → EventQueryService.findEvents() 호출 구조
- **CacheResolver 사용**: 정렬 필드별 TTL이 다름 (안정 정렬 5분, 변동 정렬 3분). `@Cacheable`의 단일 `cacheNames`로는 표현 불가 → `CacheResolver`로 동적 캐시 선택
- **CacheErrorHandler**: Redis 장애 시 예외를 삼키고 DB fallback. 서비스 가용성 우선
- **VIEW_COUNT 캐싱 제외**: 추후 ZSET으로 별도 처리 예정. 현재는 ID/CREATED_AT/START_DATE/RECRUITMENT_DEADLINE만 캐싱
- **TestCacheConfig**: 테스트에서 Redis 연결 불필요. SimpleCacheManager + ConcurrentMapCache로 인메모리 처리

### 프로덕션 성능 측정 (리팩토링 전 수동 Cache-Aside 기준)
k6 `prod-gradual-test.js` (50→5000 VU breakpoint, `--out json`) + `analyze-stages.py` 구간별 분석:

| VU | Phase1 RPS | Redis RPS | Phase1 P95 | Redis P95 | Phase1 | Redis |
|---|---|---|---|---|---|---|
| 500 | 393 | 345 | 280ms | 493ms | PASS | PASS |
| 1,000 | 778 | 686 | 499ms | 524ms | PASS | PASS |
| 1,500 | 917 | 960 | 1,300ms | 801ms | PASS | PASS |
| 2,000 | 959 | 1,114 | 1,820ms | 1,425ms | PASS | PASS |
| 2,500 | 963 | 1,179 | 2,630ms | 1,814ms | FAIL | **PASS** |
| 3,000 | - | 1,306 | - | 2,122ms | - | FAIL |

**핵심 발견**: Breakpoint 2,500→3,000 VU 상승, 피크 RPS +43%. 그러나 저부하(~1000 VU)에서 Redis ON이 오히려 느림 — 수동 캐시 로직 오버헤드가 DB 직접 쿼리보다 비쌈 ("캐싱 세금"). 이 결과가 @Cacheable 리팩토링의 직접적 동기.

### 영향 범위
- `build.gradle` — `spring-boot-starter-cache` 의존성 추가
- `application/config/CacheConfig.kt` — 전면 재작성 (object → @Configuration)
- `application/config/EventCacheResolver.kt` — 신규
- `application/scheduler/EventStatusScheduler.kt` — EventCacheEvictService 교체
- `domain/event/dto/EventCursorPaginationParam.kt` — cacheKey() 추가
- `domain/event/service/EventCacheService.kt` — 삭제
- `domain/event/service/EventCacheEvictService.kt` — 신규
- `domain/event/service/EventQueryService.kt` — 신규
- `domain/event/service/EventService.kt` — 캐시 로직 제거, 위임 구조로 변경
- `test/.../TestCacheConfig.kt` — 신규
- `test/.../EventCacheServiceTest.kt` — 삭제 (720줄)
- `test/.../EventServiceCacheTest.kt` — 재작성
- `test/.../EventServiceUnitTest.kt` — mock 교체
- `test/.../EventStatusSchedulerUnitTest.kt` — mock 교체
- 전체 테스트 통과, 빌드 성공 (net -913줄)

### 실패/보류한 접근
- Subagent(ultrabrain)에 전체 리팩토링 위임 → 타임아웃 발생 + 컴파일 에러 4건 (encode import 누락, cacheKey val→fun 시그니처, 닫는 괄호 누락, CachingConfigurer.cacheManager override 불일치). 수동 수정으로 해결
- `CacheConfig`에 `@Profile("!test")` 적용 → 테스트에서 `@EnableCaching` 자체가 안 붙어서 @Cacheable 테스트 불가. 제거하고 TestCacheConfig에서 SimpleCacheManager로 override

---

## 2026-02-25 (Phase 2 Redis 캐싱 — CacheConfig ObjectMapper 빈 충돌 수정)

**분류**: bugfix | performance

### 작업 내용
- `CacheConfig.kt`: `cacheObjectMapper()` `@Bean` 제거 → `companion object`의 `createCacheObjectMapper()` 팩토리 메서드로 변경
- `EventCacheService.kt`: 생성자 주입(`@Qualifier("cacheObjectMapper")`) 제거 → `CacheConfig.createCacheObjectMapper()`로 직접 생성
- 이전 세션에서 구현된 Redis 캐싱 코드(Phase A~D)로 인해 27개 테스트가 실패했던 문제 해결

### 기술적 결정
- `@Bean`으로 `ObjectMapper`를 노출하면 Spring Boot의 `@ConditionalOnMissingBean(ObjectMapper.class)`에 의해 기본 ObjectMapper 생성이 건너뛰어짐
- `activateDefaultTyping(NON_FINAL)` 옵션이 모든 JSON 응답에 `@class` 타입 정보를 추가하여 테스트 assertion 실패
- 해결: `@Bean` 제거 + `companion object` 팩토리로 분리 → Spring MVC의 기본 ObjectMapper에 영향 없음
- `@Qualifier` 방식도 검토했으나, Spring Boot auto-config는 타입 기반(`@ConditionalOnMissingBean`)이라 이름 지정만으로는 해결 불가

### 영향 범위
- `application/config/CacheConfig.kt` — `@Bean` 제거, `companion object { createCacheObjectMapper() }` 추가
- `domain/event/service/EventCacheService.kt` — 생성자 파라미터 축소, 프로퍼티에서 직접 ObjectMapper 생성
- 전체 테스트: 324 tests, 0 failures (이전: 27 failures)

### 실패/보류한 접근
- `@Bean("cacheObjectMapper")` + `@Qualifier` 조합: Spring Boot의 `@ConditionalOnMissingBean`이 타입(ObjectMapper.class) 기반이라 빈 이름과 무관하게 기본 ObjectMapper 생성 건너뜀 → 실패




## 2026-02-24 (Phase 1 블로그 포스팅 — 요청 #20: blockquote 교체 + 오타 수정 + 스크립트 검증)

**분류**: docs

### 작업 내용
 **#20**: 블로그 6편 마무리 작업
 - `<details><summary>` HTML 토글 → 마크다운 `>` blockquote로 교체 (사용자 요청)
 - 출력 예시를 실제 analyze-stages.py 실행 결과(k6-prod-phase1.json)로 교체
 - analyze-stages.py 타임스탬프 파싱 버그 수정: `rstrip("Z") + "+00:00"` → `endswith("Z")` 분기 (실제 k6 JSON이 `+09:00` KST 포맷)
 - 오타 수정: 94번째 줄 `요청 끜까지` → `요청 끝까지`
 - 오타 검사 수행: 1건 발견 및 수정
 - k6 JSON 파일 2개(2.3GB) .gitignore에 추가

### 기술적 결정
 Tistory가 `<details>` 태그를 제한적으로 지원하므로 마크다운 blockquote(`>`)로 변경
 analyze-stages.py의 타임스탬프: Python 3.14 이하에서는 `fromisoformat`이 timezone offset(`+09:00`)을 안정적으로 처리 못하는 경우가 있어 `endswith("Z")` 분기 추가
 k6 JSON 파일(796MB + 1.5GB): 프로젝트 루트에 임시 배치되어 있으므로 .gitignore에 명시적 추가

### 영향 범위
 - `docs/blog-traffic-optimization-phase1.md`: ~508줄 → ~451줄 (HTML 토글 제거 + blockquote 축약, 오타 수정)
 - `scripts/k6/analyze-stages.py`: 타임스탬프 파싱 1줄 수정
 - `.gitignore`: k6 JSON 2개 항목 추가

---
## 2026-02-24 (Phase 1 블로그 포스팅 — 요청 #19: jq→Python 분석 스크립트 교체)

**분류**: docs

### 작업 내용
 **#19**: 블로그 6편의 --out json 분석 섹션을 jq 한 줄짜리 → Python 스크립트(analyze-stages.py)로 교체
 - `scripts/k6/analyze-stages.py` 신규 생성 (211줄): NDJSON 파싱, 스테이지별 hold 구간 자동 계산, P95/P50/Max/RPS/에러율 테이블 출력
 - 판정 기준(P95 < 2s, 에러율 < 1%) 자동 적용, 진행률 표시(50만줄마다)
 - 블로그에 스크립트 핵심 로직(축약본) + 실행 명령어 + 출력 예시 삽입
 - "835MB를 jq로 한 구간씩 수동으로 파싱하는 건 비현실적이라, 스크립트를 짜서 전체 스테이지를 한 번에 분석했습니다" 서술 추가
 - GitHub 링크 안내 문구 포함

### 기술적 결정
 실제 분석에 사용한 도구가 jq가 아니라 Python이었으므로, 블로그의 신뢰성을 위해 실제 방식으로 교체
 스크립트 전문(211줄)은 블로그에 넣기 과하므로, 핵심 로직만 축약 + GitHub 링크로 안내
 ramp 구간 자동 계산 로직: k6 스크립트의 stages 배열을 파싱하여 각 ramp→hold 경계 timestamp를 산출하는 방식

### 영향 범위
 - `docs/blog-traffic-optimization-phase1.md`: ~465줄 → ~508줄 (jq 섹션 교체 + Python 코드/출력 예시)
 - `scripts/k6/analyze-stages.py`: 신규 파일

---

## 2026-02-24 (Phase 1 블로그 포스팅 — 요청 #18: --out json 구간별 분석 방법 추가)

**분류**: docs

### 작업 내용
 **#18**: k6 `--out json`으로 구간별 데이터를 뽑는 방법을 블로그 3장(측정)에 추가
 - end-of-test summary의 한계 설명 (breakpoint 테스트에서 전체 P95만 나오는 문제)
 - `--out json` 실행 명령어, NDJSON 형식 설명
 - jq로 hold 구간 필터링 → P95/RPS/성공률 구하는 실전 커맨드
 - 835MB JSON 파일 경험담, 스크립트 자동화 권장
 **7편 Redis 캐싱 포스팅**: 작업 목록에서 제거 (사용자 요청)

### 기술적 결정
 삽입 위치: 3장 스크립트 설명(ramp+hold) 직후 → 결과 테이블 직전. "어떻게 이 수치를 뽑았는가"의 자연스러운 흐름
 jq 예시는 실제 테스트에서 사용한 패턴 기반. 시간대 필터링 + sort + awk P95 계산

---

## 2026-02-24 (Phase 1 블로그 포스팅 — 요청 #17: HikariCP pool size 근거 수정)

**분류**: docs | performance

### 작업 내용
 **#17**: HikariCP pool size 근거 전면 수정 — pool=10 vs pool=20 비교 테스트 후 "기본값 10이 적정" 반영
 - 프로덕션 breakpoint test 실행 (pool=10, OSIV off): Phase 1 JSON에서 2000 VU까지 P95 1.85s, 0% 에러 → pool=20(1.82s)과 동일
 - 블로그 5장: "커넥션 풀 증설 (10→20)" → "커넥션 풀 사이징 검증"
 - YAML 설정: `maximum-pool-size: 20` → `10` (기본값 유지)
 - 근거 서술: "약간 여유를 두고 20으로" → "처음에 20 올려봤으나 성능 차이 없음. 공식 (4×2)+1=9 ≈ 10. 풀 크기가 아니라 커넥션 회전율이 핵심, OSIV off가 해결"
 - `scripts/k6/prod-breakpoint-test.js` 프로젝트에 추가

### 기술적 결정
 pool=10 vs pool=20: 동일 스크립트(sleep(1), ramp+hold)로 프로덕션 테스트. Phase 1 JSON 파싱 결과 2000 VU까지 거의 동일 성능. HikariCP 공식 `(4×2)+1=9` ≈ 기본값 10 확인
 OSIV off가 진짜 핵심: 커넥션 회전율이 올라가면 10개로도 충분. 풀을 20으로 늘리는 것은 실질적 효과 없음
 기존 데이터 테이블 유지: pool=20으로 측정한 데이터지만 pool=10과 성능 동일하므로 수치 변경 불필요

### 성능 수치
 **pool=10 (Phase 1, clean run, 동일 breakpoint 스크립트)**:
 | VU | RPS | P95 | 에러율 | 판정 |
 | 500 | 426 | 307ms | 0% | PASS |
 | 1,000 | 802 | 475ms | 0% | PASS |
 | 1,500 | 911 | 1.32s | 0% | PASS |
 | 2,000 | 971 | 1.85s | 0% | PASS |
 **pool=20 (기존 측정)**: 500→280ms, 1000→499ms, 1500→1.30s, 2000→1.82s → 거의 동일
 **pool=10 Full run overall**: P95 3.92s, 에러율 1.85%, RPS 753 (5000 VU까지)

### 영향 범위
 `docs/blog-traffic-optimization-phase1.md` — HikariCP 설정 섹션 전면 수정 (5장)
 `scripts/k6/prod-breakpoint-test.js` — 신규 추가 (실제 엔드포인트, 마스킹 안 됨)
 API/코드 변경 없음

---

## 2026-02-24 (Phase 1 블로그 포스팅 — 요청 #15~#16: OSIV 재작성 + 개인정보 마스킹)

**분류**: docs

### 작업 내용
 **#15**: OSIV 섹션 전면 재작성 — 교과서식 세 개념(영속성 컨텍스트, 트랜잭션, 커넥션) 나열 삭제 → 핵심("트랜잭션 끝나도 커넥션 안 풀린다") + 흐름도 + OSIV on/off 비교 테이블 + "더 자세히 알고 싶다면 이 글 추천" 형태로 변경. Reference에 ykh6242 OSIV 상세 글 추가(총 6개).
 **#16**: 개인정보 마스킹 — 전체 파일(블로그 본문, k6 스크립트 2개, k6 결과 JSON)에서 프로덕션 도메인(`api.dutyit.net` → `api.your-domain.com`)과 API 경로(`/api/v2/events` → `/api/v2/resources`) 일괄 마스킹

### 기술적 결정
 OSIV 서술 방식: 개념 나열은 독자가 이미 아는 내용을 반복하게 됨 → "트랜잭션이 끝나도 커넥션이 안 풀린다"라는 핵심 한 줄 + 영속성 컨텍스트-커넥션 1:1 관계를 흐름도로 보여주고 + 추가 학습은 외부 글 링크로 유도하는 게 경험기 톤에 적합
 개인정보 마스킹 범위: 도메인뿐 아니라 API 경로까지 일반화. 사용자 요청에 따라 `/api/v2/events`를 `/api/v2/resources`로 변경 (서비스 구조를 유추할 수 없도록)
 블로그 본문 코드 블록 내 주석도 "행사 목록 API" → "목록 조회 API"로 일반화

### 영향 범위
 `docs/blog-traffic-optimization-phase1.md` — ~428줄 (OSIV 재작성 + API 경로 마스킹)
 `scripts/k6/local-gradual-test.js` — API 경로 마스킹 (2곳)
 `scripts/k6/prod-gradual-test.js` — 도메인 4곳 + API 경로 2곳 마스킹
 `scripts/k6/results/prod-gradual-summary.json` — 도메인 1곳 마스킹
 API/코드 변경 없음

## 2026-02-24 (Phase 1 블로그 포스팅 — 요청 #10~#14: 최종 정리 및 k6 스크립트 정리)

**분류**: docs

### 작업 내용
 **#10**: 트러블슈팅 절(6장) 전체 삭제, 장 번호 재정렬(7→6), Reference를 한글 자료 5개로 교체
  - HikariCP 풀 사이징, OSIV 성능 최적화, Prometheus+Grafana 모니터링, k6 테스트 유형, k6 스크립트 작성·결과 분석
 **#11**: 도입부 전면 재작성 — "피크타임 100명 동시 접속" 동기 → "서버 한계 궁금 + 한 번도 측정 안 해봄 + 성능 최적화 경험 + 성장 대비"
 **#12**: 쿼리 최적화 이미 완료 상태 반영 — 4장 병목 예측, 5장 프로덕션 포화 분석, 6장 다음 병목, 마치며 총 4곳 수정
  - 코드베이스 확인: EventRepositoryImpl(QueryDSL+JPAQueryFactory, 커서 페이지네이션, fetchJoin), Event 엔티티(10개+ 복합 인덱스), View 인덱스, Bookmark/Alarm @EntityGraph
  - "DB 쿼리 자체" → "DB 접근 횟수"로 병목 재정의 (쿼리 최적화 완료 전제)
 **#13**: 3,500→4,000 VU 이상 현상 재서술 — JIT 추측 제거 → GC pause 타이밍 + 측정 구간 노이즈로 솔직하게 재작성 + "JVM 튜닝과 GC는 별도 포스팅에서 다룰 예정"
 **#14**: k6 스크립트 정리 — 미사용 5개 삭제(baseline-test, breakpoint-test, max-capacity-test, prod-breakpoint-test, prod-extended-test), 미사용 results 3개 삭제

### 기술적 결정
 트러블슈팅 절 삭제 → 마치며에 에피소드 언급은 유지하되, 별도 절로 다루기엔 포스팅 초점(병목 분석+설정 튜닝)과 맞지 않음
 Reference 한글 자료 전환 → 한국어 블로그 독자 대상이므로 한글 자료가 접근성 높음. librarian 에이전트로 URL 유효성 확인 완료
 도입부 동기 변경 → 인사/기술 담당자가 공감할 "성장하는 엔지니어" 포지셔닝 ("피크타임 100명"은 현실과 안 맞음)
 3,500→4,000 VU 현상: JIT warmup은 이미 끝난 시점이라 부적절 → GC pause + 측정 노이즈가 유력하나 GC 로그 미확인이므로 솔직하게 "모른다" + 후속 포스팅 예고
 k6 스크립트 정리: 실제 블로그에 사용한 것만 남김. 나머지는 실험용이었고 재현 가치 없음

### 영향 범위
 `docs/blog-traffic-optimization-phase1.md` — 438줄 → 422줄 (트러블슈팅 절 삭제로 축소)
 `scripts/k6/` — 8개 파일 삭제, 3개 유지 (local-gradual-test.js, prod-gradual-test.js, results/prod-gradual-summary.json)
 API/코드 변경 없음

## 2026-02-24 (Phase 1 블로그 포스팅 — 요청 #9 반영: k6 테스트 종류·트러블슈팅 재구성)

**분류**: docs

### 작업 내용
 3장 "Breakpoint Test" 소제목 → **"부하 테스트의 종류"**로 확장 (Smoke/Load/Stress/Spike/Breakpoint/Soak 테이블 추가)
 실제 사용 스크립트(`local-gradual-test.js`) 한글 주석 달아서 코드 블록 첨부
 k6 한글 튜토리얼 링크 2개 추가 (bitkunst.tistory.com, mangkyu.tistory.com)
 6장 트러블슈팅 재구성: 6.1(직렬화 추측), 6.3(Tomcat 400), 6.4(k6 JSON), 6.5(show-sql) **삭제**
 6.2(HikariCP max-lifetime) 유지 + 새 섹션 2개 추가:
   - "로컬과 프로덕션의 결과 괴리" — 로컬 3,000 VU PASS vs 프로덕션 100 VU FAIL, OSIV + 네트워크 지연 원인 분석
   - "k6 결과 데이터의 구간별 분석" — 639MB JSON 파싱, ramp+hold 경계 계산 트러블슈팅
 4장 소제목: "병목 이동 게임" → **"하나를 풀면 다음이 드러난다"**
 마치며 섹션: 삭제된 트러블슈팅(직렬화, Tomcat 400) 참조 제거, 새 트러블슈팅(로컬/프로덕션 괴리, max-lifetime) 반영

### 기술적 결정
 트러블슈팅은 "실제 테스트 경험에서 나온 것"만 유지 — 추측 기반(직렬화, show-sql) 및 4장에서 이미 설명한 것(Tomcat 불균형) 제거
 k6 한글 튜토리얼: bitkunst(테스트 유형 전반), 망나니개발자(스크립트 작성·결과 분석) — URL 유효성 확인 완료

### 영향 범위
 `docs/blog-traffic-optimization-phase1.md` — 397줄 → 438줄
 API/코드 변경 없음

## 2026-02-23 (Phase 1 블로그 포스팅 — 실서비스 문제 해결기로 톤 전환)

**분류**: docs

### 작업 내용
 `docs/blog-traffic-optimization-phase1.md` 전체 재구성 (409줄 → 397줄)
 제목: "대규모 트래픽 경험기" → **"서비스 개선기 - 6. 대규모 트래픽 (1) - 병목 분석과 설정 튜닝"**
 도입부: 학습 동기("몇 명까지 버틸 수 있지?") → **프로덕션 문제 발견("100명에서 P95 2초 넘었다")**으로 전환
 Phase 0/1 용어 → **"최적화 전"/"설정 튜닝 후"**로 대체 (읽는 사람이 맥락 없이 이해 가능)
 초반 직렬화 내용 제거 (추측 금지 섹션 + JSON 직렬화 섹션) → 트러블슈팅 6.1에만 유지
 잠재적 병목 정리 표 → 발견 서사 브릿지 문단으로 교체
 4장 소제목: "실측 데이터로 병목 식별" → **"Grafana에서 병목이 보였다"**
 5장 소제목: "어떤 방법들이 있는가" → **"왜 이 방법을 먼저 선택했는가"**
 7장 제목: "병목은 어디로 이동했는가" → **"다음 병목은 어디인가"**
 마치며: 학습 회고 톤 → **결과 중심 서술("100명에서 터지던 서버를 2,000명까지 올렸습니다")**
 프로덕션 비교 테이블 헤더: Phase 0/1 → 튜닝 전/후

### 기술적 결정
 시리즈 구조 채택: 기존 "서비스 개선기 1~5" 시리즈에 6편으로 편입
  - 6편: 병목 분석과 설정 튜닝 (현재)
  - 7편: Redis 캐싱 (예정)
 인사/기술 담당자 타겟 톤: "학습했습니다" → "문제를 발견하고 해결한 엔지니어" 포지셔닝
 데이터 테이블 수치는 변경 없음 (실측값 보존)

### 영향 범위
 `docs/blog-traffic-optimization-phase1.md` — 전체 재작성
 API/코드 변경 없음

---

## 2026-02-22 (Phase 1 블로그 포스팅 재구성 — 트래픽 이해 중심)

**분류**: docs

### 작업 내용
- `docs/blog-traffic-optimization-phase1.md` 전체 재구성 (기존 덮어쓰기, 413줄)
- 관통 주제를 "DB 풀 최적화" → **"트래픽의 본질을 이해하는 것"**으로 변경
- 판정 기준을 P95 < 5초 → **P95 < 2초**로 상향
- 2장(요청 한 건의 여정) + 4장(병목 분석)이 포스팅의 핵심 축으로 재배치

### 기술적 결정
- P95 < 2초 기준 → 모바일 사용자 이탈 임계점 근거. 더 엄격하지만 현실적인 기준
- 해결책 비교표 축소 → 포스팅 초점이 "이해"에 있으므로, 설정 변경 자체보다 "왜 이 방향인지"에 무게
- 프로덕션 Phase 0: 100 VU FAIL → Phase 1: 2,000 VU PASS 스토리를 극적으로 배치
- OSIV 설명을 2장(여정)에서 먼저 소개 → 5장(해결)에서 자연스럽게 연결되는 구조

### 구조 변경
| # | 섹션 | 역할 |
|---|------|------|
| 1 | 트래픽이란 무엇인가 | 정의, 핵심 지표, P95<2초 기준, 측정 환경, "추측 금지" 원칙 |
| 2 | 요청 한 건의 여정 ⭐ | Nginx→Tomcat→HikariCP→OSIV→MySQL→직렬화 전체 경로 상세 |
| 3 | 측정 — 현재 서버의 한계 | Phase 0 테이블 (P95<2s: 3,000 VU max), 포화 현상 |
| 4 | 병목은 어디에서, 왜 | Actuator 데이터, HikariCP Pending 178, 은행 창구 비유, 병목 이동 게임 |
| 5 | 해결 — 데이터가 가리키는 방향으로 | OSIV off+풀 증설, Phase 1 결과, 프로덕션 극적 개선 |
| 6 | 트러블슈팅 | 5가지 (직렬화 추측, max-lifetime, Tomcat 불균형, k6 분석, show-sql) |
| 7 | 병목 이동 + 마치며 | Redis 예고, 핵심 배움 3가지 |

### P95 < 2초 재계산 결과 요약
- **Phase 0 로컬**: Max 3,000 VU (4,000 VU에서 P95 2.32s → FAIL)
- **Phase 1 로컬**: Max 3,000 VU (동일하지만 RPS +11%, 고부하 RPS +41%)
- **Phase 0 프로덕션**: 100 VU에서 이미 FAIL (P95 2.05s)
- **Phase 1 프로덕션**: Max 2,000 VU (P95 1.82s) — 극적 개선

### 영향 범위
- `docs/blog-traffic-optimization-phase1.md` — 전체 덮어쓰기
- API/코드 변경 없음

---

## 2026-02-15 (Phase 1: DB 최적화 — OSIV off, batch_fetch_size, HikariCP 튜닝)

**분류**: performance

### 작업 내용
- `application.yml`: `spring.jpa.open-in-view: false` 추가 (OSIV 비활성화)
- `application-local.yml`: `hibernate.default_batch_fetch_size: 100` 추가
- `application-prod.yml`: `hibernate.default_batch_fetch_size: 100` 추가
- `application-local.yml`: HikariCP 설정 추가 (maximum-pool-size: 20, minimum-idle: 10, idle-timeout: 30000, max-lifetime: 300000, connection-timeout: 3000)

### 기술적 결정
- OSIV off → 컨트롤러 레이어에서 DB 커넥션 점유 방지. 서비스 레이어 내에서만 커넥션 사용
- batch_fetch_size 100 → N+1 쿼리 방지 (Lazy Loading 시 IN절으로 일괄 로드)
- HikariCP maximum-pool-size 20 → 공식: `(코어수 × 2) + 1 = (8 × 2) + 1 = 17`, 여유 포함 20
- minimum-idle 10 → 유휴 시에도 최소 커넥션 유지하여 콜드 스타트 방지
- max-lifetime 300000 (5분) → MySQL `wait_timeout`(기본 28800초)보다 충분히 짧게
- connection-timeout 3000 → 커넥션 풀 대기 최대 3초 (기본 30초는 너무 김)

### 성능 수치

| 지표 | Phase 0 (baseline) | Phase 1 | 변화 |
|------|-------------------|---------|------|
| P95 | 6.91s | 4.80s | -30.5% |
| 에러율 | 2.55% | 0.43% | -83% |
| RPS | 1,198 | 1,240 | +3.5% |
| 총 요청 | - | 161,256 | - |
| 평균 응답 | - | 1.91s | - |

측정 조건: k6 breakpoint 테스트, 1000→9000 VU 10 stages, 로컬 Mac, Docker MySQL 8

### Git 상태
- stash@{0}: `cachinh` (hotfix-isApproved 브랜치)
- stash@{1}: Phase 2 Redis 캐시 + @Transactional 메서드 전환
- stash@{2}: Phase 3 Tomcat 400 + G1GC (성능 저하 확인됨)

---

## 2025-02-12 (CRITICAL 안티패턴 수정)

**분류**: refactor, security

### 작업 내용
- `Admin.kt`, `BannedIp.kt`: `data class` → `class` 변환
- `AuthController.kt` 리팩토링: 테스트 엔드포인트(`/token`, `/id-token`)를 `AuthTestController.kt`로 분리
- `AuthTestController`에 `@Profile("!prod")` 적용하여 프로덕션에서 테스트 토큰 발급 차단
- `AuthController`는 소셜 로그인만 유지, 불필요 의존성 제거

### 기술적 결정
- `@Profile("!prod")`를 메서드가 아닌 클래스 레벨에 적용 → Spring `@Profile`은 빈 레벨 어노테이션이라 메서드 단위 불가
- 기존 컨트롤러에 `@Profile` 붙이지 않고 별도 컨트롤러로 분리 → 프로덕션 소셜 로그인 엔드포인트와 테스트 엔드포인트의 책임 분리

### 영향 범위
- `domain/admin/entity/Admin.kt` — data class → class (DB 영향 없음)
- `domain/admin/entity/BannedIp.kt` — data class → class (DB 영향 없음)
- `domain/auth/controller/AuthController.kt` — 테스트 엔드포인트 제거, 의존성 축소
- `domain/auth/controller/AuthTestController.kt` — 신규 생성
- API 경로 변경 없음 (`/api/v1/auth/token`, `/api/v1/auth/id-token` 동일)

### 실패/보류한 접근
- `User.providerType`에 `@Enumerated(EnumType.STRING)` 추가 보류 → 현재 `@Enumerated` 없으면 Hibernate 기본값 ORDINAL로 DB에 정수(0,1,2) 저장됨. STRING으로 변경 시 기존 데이터 읽기 실패. DB 컬럼 타입/데이터 확인 후 마이그레이션과 함께 진행 필요

---

## 2025-02-11 (rules/ 디렉토리 생성)

**분류**: docs

### 작업 내용
- `rules/` 디렉토리 생성 및 프로젝트 문서화 체계 수립
- 코드베이스 전체 분석 (엔티티 8개, 컨트롤러 10개, DTO 30+, 테스트 25개, 인프라/설정)
- 6개 문서 작성: `entities.md`, `api-conventions.md`, `testing.md`, `domain-glossary.md`, `anti-patterns.md`, `work-log.md`
- `AGENTS.md`에 rules/ 참조 포인터 추가

### 기술적 결정
- rules/ 파일은 AGENTS.md에서 포인터로 참조 (자동 로드 아님) → AGENTS.md가 너무 커지면 에이전트 컨텍스트 낭비. 필요한 도메인 작업 시에만 해당 파일을 읽는 방식
- anti-patterns.md에 체크박스 추적 방식 채택 → 이슈 트래커 없이도 수정 상태 추적 가능

### 영향 범위
- `rules/` 디렉토리 6개 파일 신규 생성
- `AGENTS.md` 하단에 rules/ 참조 테이블 추가

### 발견한 제약 조건
- AGENTS.md는 에이전트 세션 시작 시 자동 로드됨 → 여기에 모든 규칙을 넣으면 매 세션 토큰 낭비
- 30+ 안티패턴 발견 (CRITICAL 3, HIGH 7, MEDIUM 13, LOW 7+) — `anti-patterns.md` 참조

---

## 이전 작업 이력 (커밋 기반)

### 168b48e — 공통 테스트 support 클래스 생성 및 픽스처 패턴 작성을 통한 테스트 최적화
- `IntegrationTestSupport` 베이스 클래스 생성 (`@SpringBootTest` + `@AutoConfigureMockMvc` + `@ActiveProfiles("test")` + `@Transactional` 통합)
- `TestFixtures` object 생성 (전 엔티티 팩토리 메서드)
- `MockMvcResponseUtils` 유틸리티 생성

### 45d2a74 — 단위 테스트 작성
- 서비스/엔티티 단위 테스트 작성 (MockK 기반)
- `@Nested` + `@DisplayName` 계층 구조 도입

### 95219ee — admin test 케이스 작성
- AdminAuthController 통합 테스트, IP 차단 시나리오 테스트

### d5badf4 — 통합 테스트 코드 작성
- 전체 도메인 통합 테스트 (EventControllerV2: 정렬, 필터링, 페이지네이션 종합 976줄)

### 5f379fa — 테스트를 통한 엣지 케이스 대응
- 테스트에서 발견된 엣지 케이스 비즈니스 로직 수정

### 9c69c1a — jacoco를 통한 테스트 커버리지 표현 추가
- JaCoCo 플러그인 설정, HTML/XML 커버리지 리포트, 엔티티/DTO/설정/인프라/스케줄러 제외

### 7ce0a21 — update 쿼리를 사용한 동시성 이슈 해결
- View 조회수 증가: `count++` → `UPDATE views SET count = count + 1`
- 50 스레드 동시성 테스트 (ViewServiceConcurrencyTest)

### 04b8812 — 알람 중복 생성 방지 추가
- Alarm 엔티티에 (user_id, event_id, type) 유니크 제약 추가
- DataIntegrityViolationException 핸들링

### aa1e982 — ddl-auto 수정 (update → validate)
- 프로덕션 스키마 변경 방지

---

## 작업 일지 작성 가이드

### 템플릿

```markdown
## YYYY-MM-DD (한줄 요약)

**분류**: feature | bugfix | refactor | performance | infra | security | test | docs

### 작업 내용
- 구체적 변경 사항

### 기술적 결정
- 결정 사항 → 사유 (대안이 있었다면 왜 이걸 선택했는지)

### 영향 범위
- 변경된 파일/모듈, API 변경 여부, 스키마 변경 여부

### 실패/보류한 접근 (해당 시)
- 시도한 것 → 왜 안 됐는지 / 보류 사유

### 발견한 제약 조건 (해당 시)
- 코드만 봐서 알 수 없는 외부 제약 (DB 상태, 환경, 사업 요구사항 등)

### 성능 수치 (성능 관련 작업일 경우)
- before / after 측정값, 측정 조건
```

### 작성 원칙
1. **코드에서 추론 불가능한 것만 기록** — git log로 알 수 있는 건 안 씀
2. **"왜"가 가장 중요** — 기술적 결정의 사유, 대안, 트레이드오프
3. **실패한 접근은 반드시 기록** — 같은 삽질 반복 방지
4. **현재 상태 스냅샷 매번 갱신** — 새 세션 시작점
5. **분류 태그 필수** — 작업 유형별 빠른 검색

---

## 2026-03-24 (배포 실패 로그 보존 및 Discord 첨부 추가)

**분류**: infra

### 작업 내용
- `scripts/deploy.sh`에 실패 공통 처리 함수를 추가해 배포 실패 시 컨테이너 로그, inspect 결과, compose 상태를 파일로 저장하도록 변경
- 저장된 컨테이너 로그의 최근 200줄을 표준 출력으로 내보내 GitHub Actions 로그에서 빠르게 원인을 확인할 수 있도록 변경
- 저장한 로그 파일을 Discord 웹훅으로 첨부 전송한 뒤 타겟 환경 컨테이너를 내리도록 롤백 순서를 조정
- CD 워크플로에 서버 배포 자산 동기화 단계를 추가해 `deploy.sh`, `switch-traffic.sh`, `docker-compose.yml`을 `/home/vagom/duit-server` 루트로 배포하도록 변경
- CD 워크플로에서 원격 배포 스크립트로 Discord 웹훅과 tail 줄 수를 환경변수로 전달하도록 수정

### 기술적 결정
- 전체 로그는 서버 파일로 보존하고 Actions에는 `tail -n 200`만 출력하도록 분리 → Actions 로그 가독성과 로그 유실 방지를 동시에 만족
- Discord 업로드는 배포 스크립트 안에서 수행 → 실패한 컨테이너가 내려가기 전에 로그 파일을 직접 첨부할 수 있음
- `switch-traffic.sh`는 상대 경로 문자열 실행 대신 `bash "$SCRIPT_DIR/..."` 형태로 호출 → 실행 권한과 작업 디렉터리 의존성을 줄임

### 영향 범위
- 배포 스크립트: `scripts/deploy.sh`, `scripts/switch-traffic.sh`
- CI/CD: `.github/workflows/cd.yml`
- 작업 기록: `rules/work-log.md`

### 발견한 제약 조건
- 서버에서 실행되는 배포 스크립트는 GitHub Actions 러너가 아니라 원격 호스트 파일시스템의 스크립트를 사용하므로, 저장소 수정 후 서버 측 스크립트도 동일하게 반영되어야 실제 배포에 적용됨
- 실제 서버는 `/home/vagom/duit-server` 루트의 `deploy.sh`, `switch-traffic.sh`, `docker-compose.yml`을 사용하고 애플리케이션 저장소는 하위 `duit_server/` 디렉터리에 별도로 존재함

---

## 2026-03-25 (야간 시간대 알람 시각 보정)

**분류**: feature

### 작업 내용
- `EventAlarmScheduler`의 알람 시각 계산 규칙을 변경해 행사/모집 시각이 `20:00~07:00`이면 전날 20시에 발송하도록 보정
- 주간 시간대(`07:01~19:59`)는 기존처럼 1일 전 동일 시각 규칙을 유지
- `EventAlarmSchedulerUnitTest`에 야간 보정 경계값과 모집 종료 알람 케이스를 추가
- `domain-glossary.md`의 알림 시점 설명을 실제 스케줄 규칙에 맞게 갱신

### 기술적 결정
- 조회 윈도우(`now+1day` ~ `now+2day`)는 유지하고 알람 시각 계산만 바꿈 → 현재 04시 일일 스케줄 구조를 유지하면서 야간 시간대만 정책적으로 조정 가능
- 보정 기준은 "기존 알람 시각"이 아니라 실제 이벤트/모집 시각의 시분으로 판단 → `25일 04시~07시`, `25일 20시 이후` 이벤트 모두 `24일 20시` 발송 요구를 직접적으로 만족

### 영향 범위
- 스케줄러: `src/main/kotlin/duit/server/application/scheduler/EventAlarmScheduler.kt`
- 테스트: `src/test/kotlin/duit/server/application/scheduler/EventAlarmSchedulerUnitTest.kt`
- 문서: `rules/domain-glossary.md`, `rules/work-log.md`
