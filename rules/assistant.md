# AI 비서 (domain.assistant)

> 앱 어느 화면에서나 부르는 개인 비서. 채용 공고·행사·봉사·병원을 찾아 비교하고, 북마크·알림 구독을 관리하고,
> 간호 공부(퀴즈·약물 계산)와 지원 준비를 돕는다. 답은 글과 **인터랙티브 위젯**(카드·표·차트·계산기·퀴즈·버튼)으로 그린다.
> 사용자 한 명 = 대화 하나 (초기화 없음). 오래된 대화는 자동으로 요약해 접는다.

## 한눈에

| 항목 | 값 |
|------|----|
| 모델 | OpenGateway `deepseek/deepseek-v4.1-flash-eco` (OpenAI 호환 스트리밍, 생각 high) |
| 단가 | 입력 $0.03/M, 캐시 입력 $0.0006/M, 출력 $0.12/M (`assistant.llm.*-price-per-million`) |
| 컨텍스트 | 요청(프롬프트 + 최대 출력) ≤ 256K. 프롬프트 예산 = 256,000 − 16,384 − 12,000(여유) = 227,616 |
| 하루 한도 | 사용자 30회 (가입한 날 10회), 사용자 하루 $0.05, 서비스 하루 $0.60 · 한 달 $10. 듀잇 플러스는 60회, 하루 $0.20 이고 서비스 한도에 막히지 않는다 |
| 스트림 | `POST api/v1/assistant/messages` → `text/event-stream` |
| 실시간 | `GET api/v1/assistant/events` → `text/event-stream` (다른 기기의 새 질문·위젯 입력) |
| 테이블 | V21: `assistant_threads`, `assistant_turns`, `assistant_memories`, `assistant_daily_usages`, `assistant_daily_budgets`, `assistant_actions`, `assistant_controls`. V22: `assistant_widget_inputs`, `assistant_turns.widget_note` |
| 끄기 | `ASSISTANT_ENABLED=false` (기본) 또는 관리자 `PUT api/v1/admin/assistant/control` |

## 흐름

```
앱 ─POST messages─▶ AssistantController ─▶ AssistantTurnService.start (접수)
                       (SSE)                  │ 형식 확인 → 같은 clientMessageId 면 그 차례에 다시 붙기
                                              │ → 열려 있나(꺼짐·점검·공급자 차단·전체 비용) → 차례 잠금(사용자당 하나)
                                              │ → 하루 한도 예약 → 차례 저장(RUNNING) → 실행 풀
                                              ▼
                                         AssistantRunner (turn 스레드, 최대 12개 동시)
                                              │ AssistantContextAssembler: [시스템 지시 + 기억·요약] + 지난 차례 + 이번 질문
                                              │ 창 확인(fit) → 모델 호출(스트림) → 출력 검사 → 글 조각 / 도구 실행 → 반복 (최대 8번)
                                              ▼
                                         TurnChannel (메모리, 이벤트 순번) ─▶ SseTurnSubscriber ─▶ 앱
                                              │
                                              ▼ 끝: 차례 저장(messages·parts·사용량) → 사용량 기록 → (보인 게 없으면 한도 환불)
                                                → 잠금 풀기 → done 이벤트 → 압축 기준을 넘었으면 뒤에서 압축
```

- 패키지: `controller`(SSE·REST), `service`(접수·사용량·기억·버튼·잠금), `runtime`(러너·채널·허브·문맥·압축),
  `tool`(도구·레지스트리), `ui`(위젯 검증·표현식·SVG), `script`(QuickJS 샌드박스), `guard`(입출력 검사), `prompt`(지시문)
- 모든 서비스는 `@Transactional(propagation = NOT_SUPPORTED)` + 짧은 `TransactionTemplate` 블록. 모델 호출 중에는 DB 연결을 잡지 않는다
- `TurnHub` 가 15초마다 구독자에게 하트비트(`: ping`)를 보내고 차례 잠금을 늦춘다. 90초 동안 늦추지 못한 잠금은 서버가 죽은 것으로 보고 다음 질문이 가져간다
- 끝난 차례 채널은 5분 동안 메모리에 남아 다시 붙을 수 있다. 그 뒤에는 DB 기록으로 답한다
- 위젯에 넣은 값은 `AssistantWidgetInputService` 가 위젯마다 저장하고, `AssistantLiveHub`(사용자별 실시간 연결)로 다른 기기에 알린다. 질문을 받을 때 그 뒤로 바뀐 값을 `[위젯 입력]` 글로 질문 앞에 붙인다 (아래 "위젯 입력")

## 격리 (다른 사용자 정보에 원리상 닿지 않음)

프롬프트 주입으로 모델이 무엇을 하든 다른 사용자의 정보를 꺼낼 길이 없게 만든다.

1. **누구의 일인지는 모델이 정하지 않는다.** `AssistantUserScope` 는 인증된 요청(`fromAuthenticatedRequest`) 또는 이미 그 사용자 것으로 확인한 차례(`ofVerifiedOwner`)로만 만든다
2. **도구 인자에 사용자를 가리키는 칸이 없다.** `AssistantToolIsolationTest` 가 모든 도구 스키마에서 user·owner·member·account id, email, phone, token 을 찾으면 실패한다
3. **도구는 `scope.run {}` 안에서 그 사용자의 일반 권한(ROLE_USER)으로만 돈다.** 관리자가 물어도 관리자 기능(승인 대기 행사 등)을 쓰지 못한다. 도메인 서비스는 평소처럼 SecurityContext 의 "지금 사용자" 를 읽는다
4. **비서 테이블 조회는 저장소 메서드마다 userId 조건이 있다** (`findOwned`, `deleteOwned`, `findHistory`, `searchOwned`, 위젯 입력의 `findForUpdate`·`findUnreported` …). 실시간 알림도 그 사용자의 연결에만 간다
5. **사용자의 것을 바꾸는 버튼은 서버가 만든다.** 위젯의 북마크·구독 버튼과 해제 확인 버튼은 서버가 그 사용자에게 묶인 일회성 ID(18바이트 임의값, 14일 만료)로 바꾼다. 남의 ID 를 누르면 404
6. **위젯 항목 값은 서버가 DB 에서 채운다.** 모델이 제목·마감일을 지어내도 화면에는 실제 값과 그 사용자의 북마크 여부가 나간다
7. **게이트웨이에는 실제 사용자 ID 를 보내지 않는다.** `ASSISTANT_USER_ID_SALT` 가 있으면 HMAC 가명(24자)만 보낸다

## 컨텍스트 창과 압축

요청 하나가 256K 를 넘으면 긴 컨텍스트 요금이 붙는다. 넘지 않게 하되, 넘치더라도 오류 대신 답을 낸다.

| 단계 | 규칙 |
|------|------|
| 차례 뒤 | 대화가 160K(`compact-trigger-tokens`)를 넘으면 뒤에서 압축: 최근 48K(최소 2차례)만 원문으로 남기고 앞을 요약·기억으로 접는다 |
| 차례 시작 | 대화 + 질문이 예산을 넘으면 먼저 압축 (최근 48K 남김 → 그래도 넘으면 모두 접음) |
| 모델 호출 전 (`fit`) | 예산을 넘으면 ① 이번 차례의 오래된 도구 결과를 600자 미리보기로 줄임(최근 2개 제외) ② 지난 대화를 모두 접음 ③ 도구 결과를 모두 줄임 ④ 도구 없이 답만 받음(forceFinal). 그래도 넘으면 경고 로그를 남기고 그대로 보낸다 |
| 공급자가 길다고 거절 | 한 번만: 모두 접고 줄이고 답만 받는 호출로 다시 보낸다 |
| 압축 요청 | 대화 조각 ≤ 90K + 이전 요약 + 알고 있는 기억 + 출력 8K. 조각이 크면 여러 번 나눠 접는다 |
| 압축 실패 | 모델이 실패하거나 JSON 이 깨지면 차례마다 한 줄씩 기계적으로 요약한다 (압축은 실패하지 않는다) |

- 요약은 `summaryMaxTokens`(3K)의 1.5배를 넘으면 앞 줄부터 자른다. 차례는 지우지 않고 `summary_through_turn_id` 만 옮긴다 (기록 화면·대화 검색은 그대로)
- 프롬프트 순서가 캐시 효율을 정한다: 시스템 지시(모든 사용자 공통) → 기억·요약 → 지난 차례(저장된 그대로) → 이번 질문
- 지난 질문의 생각(reasoning)은 빼고 보낸다. 같은 차례의 도구 호출 사이 생각은 돌려준다. 공급자가 생각 전달 방식으로 400 을 주면 포함 여부를 바꿔 한 번 다시 보낸다
- 토큰 수는 글자 종류로 넉넉히 어림하고(`TokenEstimator`), 실제 `prompt_tokens` 로 보정 계수(0.75~1.5)를 맞춘다
- 설정이 서로 어긋나면(압축 기준 ≥ 예산, 압축 요청이 창보다 큼 등) `AssistantProperties` 가 서버를 띄우지 않는다
- `AssistantContextBudgetIntegrationTest`: 창을 40K 로 줄여 긴 대화·큰 도구 결과·긴 요약에서 모든 요청이 창 안에 드는지 본다

## 기억

- 사용자당 최대 40개, 한 줄 300자. 분류: PROFILE(나에 대해) · PREFERENCE(선호) · GOAL(목표) · SITUATION(진행 중인 일) · INSTRUCTION(답변 방식)
- 출처: USER(사용자가 직접 또는 요청), AGENT(대화 중 모델이 remember), COMPACTION(압축하며 남김)
- 건강·종교·정치, 연락처·주민번호 같은 정보는 저장하지 않도록 지시한다
- 사용자는 목록을 보고 고치고 지우고, 기능을 끌 수 있다 (`memories` API). 끄면 시스템 지시에 기억을 넣지 않고 remember 가 실패한다

## 비용과 한도

- 질문 전에 `assistant_daily_usages` 를 조건부 UPDATE 로 한 건 예약한다 (동시 요청도 한도를 넘지 못한다). 보여 준 것 없이 실패하면 돌려준다
- 하루 횟수는 플랜이 정한다 (`plus.md`). 앱은 `quota` 의 숫자를 그대로 보여 준다. 플러스는 가입한 날에도 줄이지 않는다
- **답을 주지 못한 질문은 세지 않는다.** 찾아봐도 답이 없거나, 환자에게 줄 약 용량·처치나 받는 급여를 묻거나, 도울 수 없는 일이면 모델이 `decline_answer` 를 부른다. 차례가 끝까지 갔을 때 한 건을 돌려주고 답 아래에 `ASSISTANT_NOT_COUNTED` 안내를 남긴다. 일부러 그런 질문만 보내는 것을 막으려고 하루 10번까지만 뺀다 (`uncounted_count`). 비용은 그대로 적는다
- 사용자 하루 비용($0.05, 플러스 $0.20)을 넘으면 그날 남은 횟수를 0 으로 보여 준다
- 서비스 하루($0.60)·한 달($10) 상한을 넘으면 자정·다음 달까지 "앗.. 지금은 요청을 처리할 수 없어요" 로 받지 않는다. 듀잇 플러스는 계속 받고, 플러스가 쓴 비용(`plus_cost_micros`)은 상한에 세지 않는다. 관리자 멈춤과 공급자 차단은 플러스도 같다
- 공급자가 잔액 부족·예산 초과·키 오류를 알리면 30분(또는 Retry-After) 동안 공급자를 막고 Discord 오류 채널에 알린다 (사용자 정보 없음)
- 비용은 게이트웨이가 준 `cost` 를, 없으면 토큰 × 단가(올림)를 쓴다. 압축 비용도 서비스 하루 비용에 들어간다
- 예상: 공통 앞부분(지시문 + 도구 정의)이 약 9K 토큰이라 대부분 캐시로 읽힌다. 차례 하나(모델 호출 2~3번, 생각 포함 출력 2~5K)는
  약 $0.0005~0.0015 로 출력(생각) 비용이 대부분이다. 하루 200차례면 월 $3~9. 전체 상한이 공격·폭주를 막는다

## 보안

- **입력**: `AssistantInputSanitizer` — 보이지 않는 문자·제어 문자, 모델 대화 형식 토큰(`<|im_start|>`, `<think>` 등 역할 바꿔치기) 제거, 2,000자. 화면 문맥은 정해진 값(`AssistantScreen`, `kind:id`)만 받는다
- **시스템 지시 비공개**: 지시문에 비공개 규칙이 있고, `AssistantOutputGuard` 가 스트림을 48자 늦게 내보내며 검사한다
  (카나리 문자열, 지시문 20자 조각 24개 이상 일치, 모델·공급자 이름, "저는 GPT/Claude…" 같은 자기 소개). 걸리면 끊고 거절 문구로 바꾼다 (`OUTPUT_BLOCKED`)
- **글 다듬기**: `AssistantTextSanitizer` — 이미지·외부 링크·HTML 을 지운다 (정보 유출용 링크·추적 이미지 차단). 외부 이동은 위젯 버튼만
- **사용자에게 보일 도구 인자**(위젯·기억 등 쓰기 도구)도 같은 검사를 거친다
- **스크립트**: QuickJS(WASM) 샌드박스, 3초·48MB·호스트 호출 40번, 네트워크·파일·타이머 없음. `duit.*` 로 읽기 도구만 부른다

## 도구

| 도구 | 읽기 전용 | 내용 |
|------|----------|------|
| search_jobs / get_job | O | 채용 공고 (조건·마감 순, D-n). 기관 종류·경력·근무(`facilityTypes`·`careers`·`shifts`)로도 거른다 — "나이트 없는 병원 공고" |
| search_companies / get_company | O | 병원·기관 |
| search_events / get_event / list_event_types | O | 행사 |
| search_volunteers / get_volunteer | O | 봉사 |
| get_my_bookmarks / get_my_subscriptions / get_my_calendar | O | 내 북마크·구독·캘린더 |
| search_conversation | O | 지난 대화 검색 (접힌 차례 포함) |
| update_bookmarks | X | 추가는 바로, 해제는 확인 버튼 |
| subscribe / unsubscribe | X | 새 글 알림 구독 (해지는 확인 버튼) |
| remember / forget | X | 기억 저장·삭제 |
| render_widget | X | 위젯 검증 → 화면에 그림 (한 답에 4개까지) |
| run_script | X | JS 로 읽기 도구를 묶어 계산·가공 |
| decline_answer | X | 답을 줄 수 없는 질문이라고 알린다. 하루 횟수에서 뺀다 |

- 순서는 `AssistantToolRegistry.ORDER` 로 고정 (프롬프트 캐시). 결과가 6K 토큰을 넘으면 가장 큰 배열 끝부터 뺀다
- 실패는 `{"error": "..."}` 로 모델에게 돌려줘 고쳐 부르게 한다

## 클라이언트 계약

### API (`api/v1/assistant`, 모두 로그인 필요)

| 메서드 | 경로 | 설명 |
|--------|------|------|
| POST | `messages` | 질문 `{clientMessageId, text, screen?, ref?}` → SSE |
| GET | `turns/{turnId}/stream` | 끊긴 차례에 다시 붙기 → SSE (snapshot 부터) |
| POST | `turns/{turnId}/cancel` | 멈추기 → `{turnId, cancelled}` (다른 서버가 돌리는 차례는 false) |
| PUT | `turns/{turnId}/feedback` | `{feedback: UP\|DOWN\|null, reason?}` → 204 |
| GET | `status?screen&ref` | `{available, code, message, retryAfterSeconds, name, quota, maxInputChars, memoryEnabled, runningTurnId, suggestions}` |
| GET | `messages?before&size` | 기록 (오래된 것부터, `hasMore`·`nextBefore`). 차례마다 `widgetInputs` |
| PUT | `turns/{turnId}/widgets/{widgetId}/inputs` | 위젯 입력 저장 `{inputs, deviceId?}` → `{turnId, widgetId, revision, updatedAt}` (아래 "위젯 입력") |
| GET | `events` | 실시간 알림 → SSE (아래 "실시간 알림") |
| GET / POST | `memories` | 기억 목록 `{enabled, limit, items}` / 추가 `{category, content}` |
| PATCH / DELETE | `memories/{memoryId}` | 고치기 / 지우기 (남의 것은 404) |
| DELETE | `memories` | 모두 지우기 |
| PUT | `memories/settings` | `{enabled}` |
| POST | `actions/{actionId}` | 위젯·확인 버튼 실행 → `{actionId, status, message, alreadyHandled}` |

관리자(`api/v1/admin/assistant`, 관리자 토큰 또는 API 키): `GET usage?from&to` (하루 비용·토큰, 최대 92일), `PUT control` `{paused, pauseMessage?, clearProviderBlock}`.

### SSE 이벤트

응답은 항상 200 이다. 받을 수 없으면(한도·점검·바쁨) `error` 이벤트 하나로 알리고 닫는다. 각 이벤트의 `id` 는 차례 안의 순번이다.

| 이벤트 | data | 의미 |
|--------|------|------|
| `snapshot` | `{turnId, clientMessageId, createdAt, status, statusText?, parts:[...+part]}` | 붙자마자 지금까지의 화면 |
| `status` | `{text}` | "공고를 찾고 있어요" 같은 진행 문구 (덮어쓰기) |
| `text_delta` | `{part, text}` | 글 조각 `part` 에 이어 붙이기 |
| `text_replace` | `{part, text}` | 글 조각 `part` 를 통째로 바꾸기 (출력 검사·다듬기) |
| `widget` | `{part, widget, fallbackText}` | 위젯 |
| `confirm` | `{part, text, actions:[{label, actionId, style}]}` | 해제·해지 확인 버튼 |
| `notice` | `{part, level, code, text}` | 안내 (답이 잘림, 공급자 오류 등). `text` 를 그대로 보여 준다. `ASSISTANT_NOT_COUNTED` 는 이 질문을 횟수에 넣지 않았다는 것이고, 같은 차례의 `done.quota` 에 이미 들어 있다 |
| `done` | `{turnId, status, quota:{limit, used, remaining, resetsAt}}` | 끝 (COMPLETED·FAILED·CANCELLED·INTERRUPTED) |
| `error` | `{code, message, retryAfterSeconds?}` | 받지 못함. `message` 를 그대로 보여 준다 |

- 주석 `: ping` 이 15초마다 온다. 연결이 끊기면 `GET turns/{turnId}/stream` 으로 다시 붙는다 (`snapshot` 으로 화면을 다시 그린다)
- 같은 `clientMessageId`(영문·숫자·`-_:.` 64자)로 다시 보내면 새로 묻지 않고 그 차례에 붙는다 → 재시도에 안전
- 스트림의 `part` 번호는 빈 글 조각도 자리를 지킨다. 기록 API 의 `parts` 는 빈 글을 뺀 배열이다
- `error.code`: `ASSISTANT_UNAVAILABLE`(503) "앗.. 지금은 요청을 처리할 수 없어요…", `ASSISTANT_PAUSED`(503, 관리자 문구), `ASSISTANT_OVERLOADED`(503),
  `ASSISTANT_DAILY_LIMIT`(429), `ASSISTANT_BUSY`(409, 앞 질문에 답하는 중), `ASSISTANT_TURN_UNAVAILABLE`(다시 붙을 수 없음 — 기록에서 확인), `INVALID_INPUT_VALUE` 등

### 위젯 입력

사용자가 답 위젯에 넣은 값(퀴즈에서 고른 답, 입력칸·선택지·스위치·슬라이더·체크리스트의 값)을 위젯마다 서버에 둔다. 다른 기기에서도 그대로 보이고, 비서는 다음 질문에서 이 값을 본다.

- 저장: `PUT turns/{turnId}/widgets/{widgetId}/inputs` `{inputs, deviceId?}` → `{turnId, widgetId, revision, updatedAt}`. 위젯 하나의 값을 통째로 바꾼다 (부분 수정 없음)
  ```json
  {"state": {"volume": 1500, "factor": 60, "done": ["c1", "c3"]},
   "quizzes": {"root": {"answers": {"q1": "X", "q2": 1}, "index": 1, "finished": true}}}
  ```
  - `state`: 위젯 `state` 의 이름과 지금 값 (글·수·참거짓·null 또는 그 목록, 이름 50개). 계산값(`computed`)은 보내지 않는다
  - `quizzes`: 퀴즈 노드 경로별 진행. `answers` 는 문제 id → 고른 선택지 `value`. 경로는 앱이 노드를 그리는 길이다: `root`, 자식 `.번호`(원래 배열 번호), 탭 `.t번호`, 접는 목록 `.i번호` (예: `root.1.t0.2`)
  - 탭·접는 목록이 열린 상태는 보내지 않는다 (기기마다 따로 둔다). 모르는 최상위 키는 서버가 뺀다
  - 32KB(UTF-8)까지. 형식이 틀리면 400, 내 차례·그 차례의 위젯이 아니면 404. `deviceId` 는 앱이 실행마다 만든 임의 값(영문·숫자·`-_` 64자)
- `revision`: 값이 바뀔 때마다 1씩 오른다. 같은 값을 다시 보내면 그대로이고 알림도 없다. 동시에 고치면 나중에 저장된 것이 남는다 (행 잠금으로 revision 이 하나씩 오른다)
- 기록: `GET messages` 의 각 차례에 `widgetInputs: {widgetId: {inputs, revision, updatedAt}}` (넣은 것이 없으면 `{}`)
- 앱 동기화 규칙:
  - 사용자가 값을 바꾸면 잠시(약 0.7초) 기다렸다가 조용히 보낸다. 위젯마다 한 번에 하나만 보내고, 보내는 동안 또 바뀌면 끝난 뒤 다시 보낸다. 실패하면 물러났다가 다시 보낸다
  - 받은 값(기록·알림)은 그 위젯에 아직 보내지 않은 내 값이 없고 `revision` 이 가진 것보다 클 때만 그린다. 내 `deviceId` 로 온 알림은 무시한다
- 비서: 질문을 받을 때 그 뒤로 바뀐 위젯 값(최근 것부터 5개, 3,000자까지)을 질문 앞의 `[위젯 입력]` 글로 붙인다 (`WidgetInputs.describe`). 입력칸은 이름·단위·선택지 이름으로, 퀴즈는 푼 수·맞힌 수·틀린 문제(고른 답·정답)로, 계산 결과는 화면의 stat·key_value 글로 쓴다.
  붙인 글은 그 차례(`widget_note`)에 저장해 다음 질문에서 지난 차례를 똑같이 다시 만든다 (공급자 캐시). 그 차례가 대화에 남게 끝나면 알린 것으로 표시하고(`reported_revision`), 실패한 차례면 다음 질문에 다시 붙인다

### 실시간 알림 (`GET events`)

대화 화면을 연 동안 붙어 있는 SSE. 한 기기에서 묻거나 위젯에 값을 넣으면 같은 사용자의 다른 기기가 바로 따라간다.

| 이벤트 | data | 의미 |
|--------|------|------|
| `hello` | `{latestTurnId, runningTurnId, heartbeatSeconds}` | 붙자마자. 앱은 기록을 다시 읽어 놓친 것을 따라잡고, 답하는 중인 차례가 있으면 `turns/{turnId}/stream` 으로 붙는다 |
| `turn` | `{turnId, clientMessageId, userText, screen?, ref?, status: "RUNNING", createdAt}` | 어느 기기에서든 새 질문이 시작됐다. 모르는 `clientMessageId` 면 차례를 더하고 `turns/{turnId}/stream` 으로 답을 따라간다 |
| `widget_inputs` | `{turnId, widgetId, inputs, revision, updatedAt, deviceId?}` | 위젯 값이 바뀌었다 (위 "위젯 입력"의 받는 규칙) |

- 주석 `: ping` 이 15초마다 온다. 30분(`assistant.run.live-timeout`) 뒤 서버가 닫으니 다시 붙는다. 앱이 백그라운드로 가면 닫고 돌아오면 다시 붙는다
- 연결해 둔 사이에 그 기기를 로그아웃시키면 서버가 닫는다 (늦어도 다음 주석 때). 다시 붙으면 401 `DEVICE_SIGNED_OUT`
- 알림은 보내기만 한다. 이 서버에 붙은 연결에만 가므로(사용자당 6개, 넘으면 오래된 것부터 닫음) 배포로 서버가 바뀌면 끊겼다가 다시 붙어 `hello` → 기록으로 맞춘다
- 모르는 이벤트는 무시한다 (앞으로 더 생긴다)

### 화면 문맥

`screen`: HOME, EVENTS, EVENT_DETAIL, JOBS, JOB_DETAIL, COMPANIES, COMPANY_DETAIL, VOLUNTEERS, VOLUNTEER_DETAIL, BOOKMARKS, CALENDAR, NOTIFICATIONS, ALERTS, MY_PAGE, SETTINGS, ASSISTANT, OTHER (모르는 값은 OTHER).
`ref`: `event:1`, `job:2`, `company:3`, `volunteer:4`. 상세 화면에서 부르면 "이 공고 요약해 줘" 가 그 항목을 가리킨다. `status` 의 `suggestions` 도 화면에 맞춰 바뀐다.

### 위젯 (`v: 1`)

서버가 검증·정규화한 모양만 보낸다 (`WidgetValidator`, 모델 입력 형식은 `AssistantPrompts` 의 위젯 절).

```json
{"v":1, "id":"w_k3J…", "title":"수액 주입 속도",
 "state":{"volume":1000}, "computed":{"mlh":"round(volume / hours, 1)"},
 "root":{"type":"column", "children":[…]},
 "entities":{"job:12":{"kind":"job","id":12,"title":"…","deadline":"…","isBookmarked":false,"webUrl":"…"}}}
```

- 노드: 배치(column, row, card, section, grid, tabs, accordion, divider, spacer), 내용(text, markdown, badge, icon, key_value, list, table, stat, stat_grid,
  progress, timeline, callout, chart, countdown, svg, image), 항목(event_card, job_card, company_card, volunteer_card, entity_list),
  입력(choice, toggle, slider, number_input, text_input, checklist), quiz, button. 속성 목록은 `WidgetCatalog`
- 항목 노드는 `ref` 만 가진다. 값은 최상위 `entities[ref]` 에서 읽는다 (없는 항목은 검증에서 걸러진다)
- 식: `{{식}}`(글 속), `visible`·`disabled`·`computed`·`set.expr`(식 그대로). 계산기는 `WidgetExpressions` 와 같게 구현하고,
  `src/test/resources/assistant/expression-cases.json`(167개)을 앱 테스트에도 돌린다. 식 결과는 글로만 넣는다 (마크다운으로 해석하지 않음)
- `action` 은 언제나 배열이고 순서대로 실행한다:
  - 앱이 하는 것: `set{key, value|expr}`, `reset`, `send{text}`(사용자 대신 질문), `open{target|page}`, `open_source{target}`, `add_to_calendar{target}`, `copy{text}`
  - 서버가 하는 것: `{"type":"server","actionId","kind":"bookmark|unbookmark|subscribe|unsubscribe","target"?,"destructive"}` → `POST actions/{actionId}`. `destructive` 면 앱이 한 번 더 묻는다
  - `open.page`: home, events, jobs, volunteers, bookmarks, calendar, notifications, alerts, settings, assistant_memory
- 퀴즈: 채점·점수·다시 풀기는 앱이 한다. `reviewPrompt` 의 `{{wrong}}` 을 틀린 문제 목록으로 바꿔 `send` 한다 (오답 개념 집중 학습). 고른 답은 "위젯 입력"으로 저장해 비서가 다음 질문에서 본다
- SVG: 허용 목록으로 다시 쓴 안전한 SVG. 색 토큰 `@primary @text @muted @surface @success @warning @danger @accent`. 속성 속 식 결과에 `url(`·`:`·`\` 가 있으면 그 속성을 버린다
- 그릴 수 없는 노드·옛 앱은 `fallbackText` 를 보여 준다

## 운영

- env: `ASSISTANT_ENABLED`, `OPENGATEWAY_API_KEY`, `OPENGATEWAY_BASE_URL`, `ASSISTANT_MODEL`, `ASSISTANT_FALLBACK_MODELS`, `ASSISTANT_REASONING_EFFORT`,
  `ASSISTANT_USER_ID_SALT`, `ASSISTANT_DAILY_MESSAGES`, `ASSISTANT_NEW_USER_DAILY_MESSAGES`, `ASSISTANT_PLUS_DAILY_MESSAGES`, `ASSISTANT_DAILY_COST_PER_USER_USD`, `ASSISTANT_PLUS_DAILY_COST_USD`,
  `ASSISTANT_GLOBAL_DAILY_COST_USD`, `ASSISTANT_GLOBAL_MONTHLY_COST_USD`
- 운영 컨테이너는 `docker/docker-compose.yml` 이 적은 env 만 받는다. 위 변수는 app-blue·app-green 에 application.yml 과 같은 기본값(`${이름:-기본값}`)으로 넘긴다.
  빈 값을 넘기면 기본값 대신 빈 문자열이 묶여 서버가 뜨지 않으므로 기본값을 꼭 같이 적는다 — `AssistantDeployConfigTest`
- 켜는 순서: V21 배포(비서는 꺼진 채로 뜬다) → 서버 `.env` 에 키·솔트 넣고 `ASSISTANT_ENABLED=true` → 재배포 → 관리자 `GET usage` 로 비용 확인
- 급히 끌 때: 관리자 일시 정지(재배포 없이 바로) 또는 `.env` 에서 `ASSISTANT_ENABLED=false` 후 재배포. 앱에는 "지금은 처리할 수 없어요" 로 보인다
- 블루·그린 전환: 내려가는 서버는 종료가 시작될 때(ContextClosedEvent, 웹 서버가 SSE 를 기다리기 전) 도는 차례에 20초를 주고, 넘으면 받은 데까지 저장하고 INTERRUPTED 로 끝낸다. 실시간 알림 연결(`AssistantLiveHub`)은 그때 바로 닫아, 앱이 새 서버에 다시 붙게 한다.
  compose 의 `stop_grace_period: 45s` 가 그 시간을 보장한다(기본 10초면 저장 전에 강제 종료). 그래도 남은 RUNNING 은 다음 질문이 정리한다
- 멈춤은 그 서버의 차례만 된다 (차례 채널이 메모리에 있다). 다른 서버의 차례는 `cancelled: false`
- 실시간 알림도 그 서버에 붙은 연결에만 간다. 내려가는 서버는 연결을 닫아 앱이 새 서버에 다시 붙게 한다. 다른 서버가 돌리는 차례의 위젯 값은 위젯을 확인하지 못한 채 받아 둔다
- `AssistantMaintenanceScheduler`(prod, 매일 04:47 KST): 만료된 버튼 삭제
- 알림: 공급자 차단·요청 형식 오류를 Discord 오류 채널로 (10분에 한 번)

## 테스트

| 테스트 | 내용 |
|--------|------|
| `AssistantConversationIntegrationTest` | 실제 빈 + `ScriptedLlmClient`: 답·도구·위젯·스크립트·멱등, 격리(서비스·도구·HTTP), 점검·한도·공급자 차단, 멈춤·출력 검사, 압축·대체 요약, SSE·상태·관리자 API |
| `AssistantQuotaIntegrationTest` | 무료·플러스의 하루 횟수와 비용, 서비스 상한, 세지 않는 질문 |
| `AssistantContextBudgetIntegrationTest` | 창 40K 로 줄여 모든 요청이 창 안에 드는지 |
| `AssistantWidgetInputIntegrationTest` | 위젯 입력 저장·기록·다른 기기 알림, 다음 질문의 `[위젯 입력]`(한 번만, 실패한 차례면 다시, 지난 차례는 같은 글로), 남의 차례·없는 위젯·틀린 값 거절, 실시간 알림 SSE |
| `WidgetInputsTest` | 위젯 입력 형식 검사, 퀴즈·계산기·체크리스트를 비서가 읽을 글로 |
| `AssistantToolIsolationTest` | 도구 인자에 사용자 칸 없음, 일반 권한으로만 실행, 쓰기 도구는 스크립트에서 못 부름 |
| `AssistantOutputGuardTest`, `AssistantTextSanitizerTest`, `TurnChannelTest` | 출력 검사·글 다듬기·이벤트 채널 |
| `WidgetValidatorTest`, `WidgetExpressionsTest`, `SvgSanitizerTest` | 위젯 검증·식·SVG (239개) |
| `QuickJsScriptSandboxTest` | 샌드박스 한도·탈출 차단 |
| `OpenGatewayClientTest` | 스트림 파싱·재시도·오류 분류 |
| `AssistantDeployConfigTest` | 운영 compose 가 비서 env 를 블루·그린 모두에 같은 기본값으로 넘기고, 그 값으로 설정이 묶이는지 |

## 앞으로

- 공고 맞춤 알림 요약: 구독 알림이 쌓이면 비서가 "내 조건에 맞는 새 공고 3건" 을 하루 한 번 정리 (지금은 구독 푸시만)
- 지원 관리 보드: 기억의 SITUATION 을 위젯 보드(서류·면접·결과)로 보여 주고 마감 전에 알림
- 면접 연습 모드: 병원 정보 + 예상 질문으로 음성/글 모의 면접, 답변 채점 위젯
- 국시 학습 플래너: 퀴즈 결과를 기억해 약한 과목 위주로 매일 문제를 낸다
- 다른 서버의 차례 멈추기: 멈춤 요청을 DB 로 알려 모든 서버가 볼 수 있게
- 서버가 여러 대가 되면 실시간 알림을 Redis pub/sub 로 서버끼리 나눈다 (지금은 한 대라 메모리)
