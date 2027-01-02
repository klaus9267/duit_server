# 근무 공간 (domain.sync, domain.duty, domain.decor, domain.jobapplication, domain.image, domain.diary, domain.holiday, domain.calendarfeed)

> 간호사의 근무표와, 그것을 둘러싼 기능의 서버 규칙과 앱과의 약속.
> 앱은 이 문서대로 만든다. 값의 정확한 타입은 Swagger 와 각 `*Detail` 클래스에 있다. 친구에게 보여 주는 것과 링크는 `friends.md`, 병동 근무표는 `ward.md`, 알람은 `wake.md`, 듀잇 플러스는 `plus.md`.

## 원칙

- **폰이 먼저다**: 고친 것은 폰에 먼저 저장하고 화면에 바로 보인다. 서버는 다른 기기와 허락한 사람에게 전해 줄 뿐이라, 서버가 멈춰도 달력은 열리고 고쳐진다
- **받지 않는 값은 자리도 만들지 않는다**: 급여 기준·시급·대기 수당, 폰 캘린더의 내 일정, 수험번호와 합격 여부, 근무표 사진과 달력 캡처, 소품을 만든 원본 사진, 친구가 보낸 그림으로 넣은 친구 근무, 환자 정보. 앱이 잘못 보내도 저장하지 않게 받을 칸을 클래스(`SyncValue`)로 정해 두고 나머지는 버린다
- **사람이 쓴 글은 로그에 남기지 않는다**: 메모, 근무 이름, 그룹 이름. 거절 메시지에도 보낸 글을 넣지 않는다
- 날짜만 있는 값은 `2026-12-26`, 하루 안의 시각은 0시부터 센 분, 시점은 epoch 밀리초다. 나이트는 시작한 날에 붙는다

## 기기끼리 맞추기 (`POST /api/v1/sync`)

바뀐 것을 보내고 다른 기기에서 바뀐 것을 받는다. 보낼 것이 없어도 같은 주소로 받는다. 기기별 로그인(`POST /api/v2/auth/social`) 토큰만 쓸 수 있다 (아니면 409).

```jsonc
// 요청
{
  "cursor": "mc3x1k2.41",        // 지난 응답의 cursor. 처음이면 null
  "sentAt": 1798300800000,        // 이 기기의 지금 시각
  "opened": true,                 // 사람이 앱을 연 뒤 첫 요청이면 true
  "more": false,                  // 나눠 보내는 중이면 true
  "changes": {
    "dutyDays": [
      // value 는 고친 뒤에 폰에 보이는 하루 전체, changedFields 는 그 가운데 사람이 고친 칸
      {"key": "2026-12-26", "changedAt": 1798300799000, "value": {"typeId": "N", "overtimeMinutes": 40}, "changedFields": ["overtimeMinutes"]},
      {"key": "2026-12-27", "changedAt": 1798300799000, "value": null}   // 지웠다
    ]
  }
}
// 응답
{
  "cursor": "mc3x1k2.43",
  "reset": false,
  "more": false,
  "changes": {"dutyDays": [{"key": "2026-12-30", "changedAt": 1798300790000, "value": {"typeId": "D", "overtimeMinutes": null, "mealSkipped": false, "wishedOff": false, "callOuts": []}}]},
  "conflicts": [{"collection": "dutyDays", "key": "2026-12-26", "kept": "SENT", "other": {"typeId": "N", "overtimeMinutes": 20, …}, "deviceName": "iPad"}],
  "rejected": [{"collection": "dutyDays", "key": "2026-12-28", "code": "INVALID", "message": "overtimeMinutes 는 0~1440이어야 합니다"}]
}
```

### 앱이 하는 일

`SyncConvergenceTest` 의 `Device` 가 이 규칙을 그대로 옮긴 것이다. 폰은 줄(하루, 근무 종류 하나)마다 값 전체와 `changedAt`, 고치고 아직 보내지 않은 칸의 이름(**보낼 칸**)을 둔다.

1. 고치면 폰에 저장하고 사람이 고친 칸을 보낼 칸에 더한다. 지웠으면 모든 칸이다
   - 폰에 없던 날을 새로 적었어도 고친 칸만 더한다. 그사이 서버에서는 병동 근무표가 그날을 채웠을 수 있다
   - 함께 정하는 칸은 하나만 고쳐도 모두 더한다: 근무 종류의 `startMinute`·`endMinute`, 테이프의 `tapePattern`·`tapeDays`·`tapeText`, 지원 일정의 날짜와 그 `…Manual` (면접은 `interviewUntil` 까지)
   - `changedAt` 은 지금 시각이고, 같은 줄을 앞서 고친 시각보다는 반드시 크게 한다 (시계를 뒤로 돌린 때)
2. 1초쯤 모아, 줄마다 값 전체(`value`)와 보낼 칸(`changedFields`)을 보낸다. 받으러 갈 때도 보낼 것이 있으면 **반드시 함께** 보낸다. 한 요청에 1,000건(본문 2MB)까지고, 넘으면 `more: true` 로 나눠 보낸 뒤 마지막 것만 `false` 로 보낸다
3. 응답이 오면 보낸 칸을 보낼 칸에서 뺀다. 기다리는 사이에 또 고친 칸은 남긴다
4. `changes` 를 폰에 적는다. 모르는 종류는 건너뛴다. 방금 보낸 줄도 폰이 모르던 값과 합쳐졌으면 다시 온다
   - 보낼 칸이 남은 줄은 그 칸만 폰의 값을 두고, 나머지를 받은 값으로 바꾼다
   - 보낼 칸이 남았는데 폰에서 지운 줄이거나 받은 것이 지운 것(null)이면 폰의 줄을 그대로 둔다
5. `cursor` 를 저장한다. 4번과 한 번에 저장해야 한다. `more` 가 true 면 바로 다시 받는다
6. 응답이 없거나 5xx 면 그대로 두었다가 다시 보낸다. 두 번 보내도 한 번 보낸 것과 같다. 401 만 로그인이 끝난 것이다
7. **cursor 를 보냈는데 `reset` 이 true 면** 서버가 그 cursor 를 모르는 것이다. cursor 를 지우고 폰에 있는 줄의 모든 칸을 보낼 칸으로 표시해 다시 보낸다. 서버를 백업에서 되살린 때에도 폰에 있던 것이 이렇게 다시 올라온다
8. `rejected` 는 폰에 그대로 두고 앱을 다시 켰을 때 한 번 더 보낸다. 서버가 아직 모르는 종류일 수도 있다
   - `code` 가 `FULL` 이면 값은 맞지만 둘 수 있는 개수가 찼다. 하나를 지우게 하고 다시 보낸다. 지운 것과 새로 만든 것은 한 요청에 함께 보내도 된다 (지운 것부터 적는다)
9. 새 버전 앱이 새 종류를 다루게 되면 cursor 를 지우고 처음부터 받는다
10. 다른 계정으로 로그인하면 cursor 를 지운다

보낼 때: 앱을 열 때, 고쳤을 때, 화면에 뜨지 않는 푸시(`type=sync`)를 받았을 때. 푸시는 바꾼 기기를 뺀 나머지에 가고, 10초 조용해지면 한 번(계속 바뀌면 1분에 한 번) 보낸다.

### 처음 로그인했을 때

`cursor: null`, `changes: {}` 로 먼저 받기만 한다.

| 폰 | 계정 | 앱이 할 일 |
|----|------|-----------|
| 없음 | 있음 | 받은 것을 쓴다 |
| 있음 | 없음 | 폰에 있는 것을 모두 보낸다 |
| 있음 | 같음 | 그대로 쓴다 |
| 있음 | 다름 | 사람에게 묻는다. **합치기**: 폰에 있는 것을 모두 `cursor: null` 로 보낸다 (같은 항목은 나중에 바꾼 쪽이 남는다). **이 기기 것**: 받은 cursor 로 폰에 있는 것을 모두 보내고, 계정에만 있는 항목은 `value: null` 로 보낸다. **계정 것**: 폰의 것을 받은 것으로 바꾼다 |

폰에 있는 것을 모두 보낼 때는 모든 칸이 보낼 칸이다. 되돌리기는 바꾸기 전 값을 새 변경으로 보내면 된다. 달력을 옮겨 온 것(사진, 캡처, 폰 캘린더)도 날마다의 변경으로 보내고, 되돌리기는 폰이 바꾸기 전 근무를 다시 보낸다. 옮겨 오기만을 위한 주소는 없다.

### 합치는 규칙 (`SyncLedger`)

- 한 사람의 변경마다 번호(revision)를 매긴다. cursor 는 이 기기가 어느 번호까지 받았는지다
- **보낸 칸만 적는다**. 나머지 칸은 저장된 값을 그대로 두고, 폰이 모르던 값에 합쳤으면 합친 줄을 `changes` 로 돌려준다. 저장된 것이 없거나 그사이 지워졌으면 `value` 를 통째로 적는다
- **받아 본 값을 고친 것이면 보낸 칸이 남는다**. 기기 시계가 틀려도 그렇다
- **받지 못한 다른 기기의 변경과 겹치면 나중에 바꾼 쪽이 남는다**. 시각이 같으면 저장된 쪽이다. 값이 다르면 `conflicts` 로 알린다. `other` 는 남지 않은 쪽의 줄 전체다. `kept` 가 `STORED` 면 보낸 칸은 하나도 적지 않았고, 남은 값이 `changes` 에 있다. `SENT` 면 보낸 칸만 바뀌었으므로, `other` 의 그 칸이 내가 고치기 전과 같으면 사람에게 알리지 않는다
- **서버가 고친 것은 사람이 고친 것을 밀어내지 않는다**. 병동 근무표나 채용공고를 따라 서버가 고친 줄이면 사람이 언제 고쳐 언제 보냈든 보낸 칸이 남고, 겹쳤다고 알리지도 않는다. `changedAt` 은 사람이 마지막으로 바꾼 때 그대로다 (바꾼 적이 없으면 0)
- 기기 시계가 `sentAt` 기준으로 1분 넘게 틀렸으면 그만큼 고친 시각으로 견준다. 서버 시각보다 앞선 시각은 지금으로 자른다
- `changedFields` 가 없으면 `value` 에 있는 칸을 모두 보낸 칸으로 본다. 앱이 모르는 칸은 보내지 않으므로, 다른 기기의 새 앱이 쓰는 칸을 옛 앱이 지우지 않는다
- 지운 것도 행을 남긴다 (`deleted`). 그래야 다른 기기가 지운 것을 안다

### 종류

| 이름 | key | value | 저장 |
|------|-----|-------|------|
| `dutyDays` | 날짜 (2000~2099년) | `DutyDayDetail`: `typeId`(근무 종류 ID), `overtimeMinutes`(null = 아직 적지 않음, 0 = 제때 퇴근), `mealSkipped`, `wishedOff`(희망 오프), `callOuts[{startMinute, endMinute}]`(그날 0시부터, 다음 날까지 2,880) | `duty_days` |
| `dutyTypes` | 근무 종류 ID | `DutyTypeDetail`: `letter`, `name`, `kind`, `startMinute`·`endMinute`(끝이 이르면 다음 날), `leaveQuarters`(연차에서 빠지는 양, 하루 4·반차 2·반반차 1), `sleepLeaveNights`, `emergencyOff`, `countsWholeStandby`(대기 시간을 모두 근무로 셈), `archived`, `sortOrder`, `color`(본인이 고른 색의 이름. null = `kind` 를 따르는 색. 친구와 병동에는 주지 않는다) | `duty_types` (지운 것까지 200개) |
| `dutyMonths` | 달 (`2026-12`) | `DutyMonth`: `wishDeadline`(희망 오프 신청 마감일) | `sync_documents` |
| `dutySpaceSettings` | `main` | `DutySpaceSettings`: `role`(NURSE·STUDENT·WAITING), `opensFirst` | `sync_documents` |
| `jobApplications` | 채용공고 ID | `JobApplicationDetail`: `appliedOn`(지원한 날. null = 준비 중), `documentResultOn`, `interviewOn`·`interviewUntil`(며칠에 걸치면 마지막 날), `finalResultOn`, 날짜마다 `documentResultManual`·`interviewManual`·`finalResultManual`(본인이 정함), `alarm`. 아래 "지원 일정" | `job_applications` (지운 것까지 500곳) |
| `decorDays` | 날짜 | `DecorDay`: `sticker`(그날 놓은 소품), `tapePattern`·`tapeDays`·`tapeText`(그날 시작하는 테이프나 메모. 뗄 때는 셋 다 null) | `sync_documents` |
| `decorMonths` | 달 | `DecorMonth`: `title`, `titlePattern` | `sync_documents` |
| `decorSettings` | `main` | `DecorSettings`: `paper`(속지), `paperLight`(낮·밤으로 고정), `handwriting` | `sync_documents` |
| `myItems` | `my` 로 시작하는 영문·숫자 (`my` 뒤에 8~30자) | `MyItem`: `name`, `look`(만든 모양), `image`(만든 그림, 꼭 있어야 한다), `madeAt`. 아래 "내 소품" | `sync_documents` (개수는 플랜이 정한다) |
| `dDays` | `main` | `DDay`: `date`, `name`, `image`(곁들인 사진), `sticker`(사진 대신 곁들인 소품) | `sync_documents` |
| `wakeAlarmSettings` | `main` | `WakeAlarmSettings`: 준비·이동·일찍 도착, 근무마다 켜고 끄기와 앞뒤로 맞춘 시간, 나이트 전 낮잠과 나이트 뒤를 따로 켜고 끄기(`napOn`·`afterNightOn`), 예비 알람의 횟수와 간격(`backupCount`·`backupMinutes`), 끄는 방법, 태블릿이 대신 울리기 | `sync_documents` |
| `wakeAlarmDays` | 근무한 날짜 | `WakeAlarmDay`: 이번 한 번만 끈 알람 `skipsWake`·`skipsNap`·`skipsAfterNight`, 그날만 미션을 쓰거나 안 쓰기 `usesMission`(정하지 않았으면 null) | `sync_documents` |

- **근무 종류 ID**: 처음부터 있는 종류는 `D E N O V T em hf sl sk` 다 (내용은 `friends.md`). 사용자가 만든 종류는 임의의 영문·숫자 8자로 짓는다. 글자를 ID 로 쓰면 두 기기에서 따로 만든 종류가 하나로 합쳐진다. 대소문자를 구분한다
- 근무 종류의 글자는 앱에서 3자, 이름은 12자까지 받는다 (서버는 16자·50자까지)

- **꾸민 달력은 역할과 상관없이 하나다**: 간호학생이 간호사로 바꿔도 꾸민 날이 그대로 남는다
- 소품·속지·무늬는 앱 안에 있는 그림이라 이름(영문·숫자 32자까지)만 주고받는다. 서버는 어떤 이름이 있는지 모른다. 모르는 이름을 받은 옛 앱은 그 자리를 비워 둔다. 그 칸을 고치지 않는 한 이름은 그대로 남는다
- 알람은 폰이 근무표와 이 설정으로 시각을 셈해 울린다. 다시 맞춘 알람은 서버에도 맡긴다 (`wake.md`). 찍어 둔 바코드는 그 폰에만 둔다

### 새 종류를 더할 때

- 서버가 읽거나 찾는 값이면 테이블을 만들고 `SyncedRow` 를 상속한 엔티티와 `SyncStore` 빈을 더한다. 전해 주기만 하는 값이면 `SyncDocumentType` 빈 하나면 된다
- 받을 칸은 모두 기본값이 있는 `data class … : SyncValue` 로 적고, 칸 안에 칸을 두지 않는다 (보내지 않은 칸을 남기는 것은 바깥 칸까지다). `requireValid()` 에서 한도를 확인한다. 이미 저장된 값을 읽을 때는 확인하지 않으므로 한도를 줄여도 있던 값은 남는다. 있던 칸의 타입은 바꾸지 않는다. 함께 정하는 칸이 있으면 위 "앱이 하는 일" 1번에 더한다
- 서버가 값을 고치는 길은 `SyncLedger.edit` 하나다. 고친 줄마다 `SyncEdit.mark` 를 부르면 번호가 오르고 모든 기기에 간다. 사람이 바꾼 때(`changed_*` 칸)는 건드리지 않는다
- 키가 날짜나 달처럼 정해져 있지 않으면 한 사람이 만들 수 있는 수를 정한다 (`SyncDocumentType.maxCount`, 테이블이 따로 있으면 `SyncStore.create`). 넘으면 `SyncFullException` 이다. 줄인 뒤에도 있던 것은 그대로 고칠 수 있다
- 회원을 가리키므로 `UserWithdrawalIntegrationTest` 에 행을 하나 더한다

### 운영

- 백업에서 되살려 번호가 뒤로 갔으면 서버를 켜기 전에 `UPDATE sync_states SET epoch = UNIX_TIMESTAMP(NOW(3)) * 1000` 을 한다. 기기들이 폰에 있는 것을 다시 보내 스스로 맞춘다. 1을 더하지 않고 지금 시각을 넣는 것은, 같은 백업에서 두 번 되살려도 앞에서 쓴 번호와 겹치지 않게 하려는 것이다
- 쓰는 트랜잭션은 언제나 `sync_states` 의 그 회원 행을 가장 먼저 잠근다 (`SyncStateRepository.insertIfAbsent` → `findForUpdate`). 이유는 entities.md "행 잠금"

## 지원 일정 (`jobApplications`, `GET /api/v1/job-applications/postings`)

지원하려는 공고마다 한 줄. 지원한 뒤에 기다리는 서류 발표, 면접, 최종 발표 날짜를 적고 알려 준다. 붙었는지 떨어졌는지는 묻지 않고, 수험번호는 폰에만 둔다. 목록에서 빼는 것은 줄을 지우는 것뿐이다.

날짜마다 `…Manual` 이 하나씩 있다.

| 날짜 | `…Manual` | 화면 | 공고에 날짜가 나오거나 바뀌면 |
|------|-----------|------|------------------------------|
| 있음 | false | 공고에서 읽었어요 | 서버가 그 날짜로 고치고 알린다 |
| 있음 | true | 직접 넣었어요 | 그대로 두고, 공고에 다른 날짜가 나왔다고 한 번 알린다 |
| null | false | 공고에 아직 없어요 | 서버가 채우고 알린다 |
| null | true | 공고에 아직 없어요 ("아직 몰라요" 로 비웠다) | 비울 때 공고에 있던 날짜로는 채우지 않는다. 다른 날짜가 나오면 채우고 알린다 |

앱이 하는 일:

1. 공고를 넣을 때 상세(`GET /api/v1/job-postings/{id}`)의 `selectionSchedule` 에 있는 날짜를 그대로 옮겨 적는다. 사람이 정한 날짜가 아니므로 보낼 칸은 `appliedOn` 하나다
2. "날짜 넣기" 는 날짜와 `…Manual: true`, "아직 몰라요" 는 날짜 null 과 `…Manual: true` 다. 공고의 날짜로 되돌리면 공고의 날짜와 `…Manual: false` 다. 날짜와 `…Manual` 은 언제나 함께 보낼 칸이고, 면접은 하루여도 `interviewUntil` 까지 셋이다
3. 기관 이름처럼 줄에 없는 것은 `GET /api/v1/job-applications/postings` 로 받아 폰에 둔다. 마감한 공고도 준다. 지워진 공고는 빠지므로 전에 받아 둔 것을 쓴다
4. `checkedAt` 이 오래됐거나 null 이면(내려간 공고) 병원 페이지에서 확인하게 한다. 내려간 공고의 날짜는 바뀌어도 서버가 알 수 없다
5. 하루에 면접이 겹치는지는 폰이 견주어 보여 준다

서버가 하는 일:

- 공고 글에서 날짜를 읽는다 (`SelectionScheduleReader`). 믿고 기다리는 날이라 **확실한 것만** 읽는다. 마감일이 있는 공고에서 단계와 날짜가 한 줄에 분명히 적힌 것만 읽고, 날짜 하나라도 마감 전이거나 순서가 어긋나면 그 글의 날짜를 모두 버린다. 규칙을 고치면 진행 중인 공고 전체로 다시 읽어 견주어 본다. 읽은 날짜는 저장하지 않고 물을 때마다 읽는다
- 공고를 모을 때마다 마지막에 진행 중인 공고의 날짜를 따라간다 (`JobApplicationFollower`). 고친 날짜는 `sync` 로 모든 기기에 가고, `alarm` 이 켜져 있으면 무엇이 바뀌었는지 알린다 (`JOB_APPLICATION_CHANGED`. 밤이면 아침에). 이미 지난 날은 고치기만 한다
- 무엇이 바뀌었는지는 마지막으로 본 공고의 날짜(`posting_*` 칸)와 견주어 안다. 바뀐 공고만이 아니라 어긋난 줄을 모두 고치므로, 도중에 멈춰도 다음 실행이 이어서 맞춘다. 실패는 `JOB_SYNC_APPLICATION_ERROR` 로 Discord 에 알린다
- 발표날 아침과 면접 전날 저녁의 알림은 `api-conventions.md` "마감 알림" 에 있다. 지원했다고 적은(`appliedOn`) 곳만 알린다

## 내 그림 (`/api/v1/my-images/{hash}`)

디데이 사진처럼 올린 사람만 보는 작은 webp. `hash` 는 내용의 SHA-256 이다.

1. 앱이 만든 webp(200KB까지)를 `PUT /api/v1/my-images/{hash}` 로 올린다. 본문은 그림 그대로다
2. 204 를 받은 뒤에 그림을 쓰는 줄을 `sync` 로 보낸다. 값의 `image` 칸에 해시를 적는다. 예전에 올린 그림을 다시 쓸 때도 1번부터 한다. 되돌리려는 그림이 폰에 없으면(다른 기기에서 올린 그림) 1번을 건너뛴다. 그만 쓴 지 7일까지는 서버에 있다
3. 다른 기기는 받은 줄의 `image` 로 `GET /api/v1/my-images/{hash}` 를 한 번 받아 폰에 둔다

- 쓰는 줄이 없는 그림은 마지막으로 올렸거나 그만 쓴 때부터 7일 뒤에 지운다. 지우는 요청은 따로 없다
- 처음부터 다시 보낼 때(`reset`)는 폰에 있는 그림도 함께 올린다
- 그림을 쓰는 종류를 더하려면 값의 클래스가 `SyncImageValue` 를 구현하면 된다

## 내 소품 (`myItems`)

사진으로 만든 소품. 만드는 일(배경 지우기, 모양 바꾸기)은 폰이 하고, 서버는 다 만든 webp 한 장만 받는다. 원본 사진은 보내지 않는다.

1. 앱이 키를 정한다. `my` 뒤에 영문·숫자를 아무렇게나 12자쯤 붙인다. 차례대로 매긴 번호를 쓰면 두 기기에서 따로 만든 소품이 하나로 합쳐진다
2. 그림을 `PUT /api/v1/my-images/{hash}` 로 올린 뒤 `myItems` 한 줄을 보낸다 (위 "내 그림")
3. 달력에 놓으면 `decorDays` 의 `sticker` 에 그 키를 적는다. 앱에 들어 있는 소품은 `my` 로 시작하지 않는다
4. 소품을 지우면 앱이 그 소품을 놓은 날(`decorDays`)과 일지에서도 뗀다. 서버는 `sticker` 가 무엇을 가리키는지 모른다. 그림은 7일 뒤에 지워진다. 가리키는 소품이 없는 `sticker` 를 받으면 그 자리를 비워 둔다

칸 수는 `GET /api/v1/plus` 의 `itemSlots` 다 (`plus.md`). 다 찼으면 앱이 먼저 알리고, 만든 소품은 하나를 지우거나 플러스를 쓸 때까지 폰에 둔다. 두 기기에서 따로 만들어 넘치면 나중에 온 것이 `rejected` 의 `FULL` 로 돌아온다. 플러스가 끝나 칸을 넘어도 있던 소품은 그대로 쓰고 이름도 바꿀 수 있다.

그림은 디데이 사진과 합쳐 한 사람에 250장까지다 (`PrivateImageService.MAX_IMAGES`). 소품 칸을 늘리면 이 수도 함께 본다. 만들고 지운 것을 모두 합쳐 3,000개까지다. 지운 줄도 다른 기기에 알려야 해서 남기 때문이다.

## 잠근 일지 (`/api/v1/diary`)

하루 한 장 쓰는 근무 일지(간호학생은 실습 일지). 기본은 쓴 기기에만 있다. "다른 기기에서도 보기" 를 켜면 폰이 비밀번호 하나로 모든 장을 잠가 계정에 올리고, 그 사람의 다른 기기가 받아서 푼다. 기기별 로그인 토큰만 쓸 수 있다 (아니면 409). 아래의 `/diary/…` 는 모두 `/api/v1/diary/…` 다.

- **서버는 읽을 수 없다**: 글, 날짜, 역할, 기분, 사진이 모두 암호문이다. 서버가 아는 것은 몇 장인지, 언제 저장했는지, 암호문의 크기, 사진이 붙어 있는지뿐이다. 비밀번호와 복구 코드, 일지 열쇠는 서버로 보내지 않는다. 비밀번호가 맞는지도 서버에 묻지 않고 폰이 열쇠를 풀어 보고 안다
- **보지 못한 글 위에 덮어쓰지 않는다**: 나중 것이 남는 `sync` 와 다르다. 두 기기가 같은 날을 썼으면 서버는 저장하지 않고 돌려주고, 폰이 두 글을 합쳐 다시 보낸다
- 장의 ID, 사진의 해시, `vaultId` 는 앱에서도 로그나 오류 보고에 남기지 않는다

### 잠그는 방법

시험 코드의 `DiaryCipher` 가 이 방법을 그대로 옮긴 것이다. 이진 값은 JSON 안에서 보통 base64(`+` `/`, 패딩 있음)로 적는다.

| 이름 | 만드는 방법 |
|------|-----------|
| `vaultId` | 켤 때마다 새로 만드는 UUID (소문자 36자) |
| 일지 열쇠 | 켤 때마다 새로 만드는 무작위 32바이트. 모든 장과 사진을 이것으로 잠근다 |
| 봉투 | AES-256-GCM 으로 잠근 것. `0x01`, nonce 12바이트, 암호문, tag 16바이트를 차례로 이어 붙인다. **nonce 는 잠글 때마다 새로 뽑는다**. AAD 는 아래에 적은 글자의 UTF-8 바이트다 |
| 장의 ID | HMAC-SHA256(일지 열쇠, `entry:<역할>:<날짜>`) 을 base64url 로 적은 것의 앞 22자. 역할은 `NURSE`·`STUDENT`, 날짜는 `2026-12-26`. 같은 날은 어느 기기에서 써도 ID 가 같아서 서버가 겹친 것을 알아챈다 |
| `body` | 장의 내용(아래 JSON)을 넣은 봉투. AAD 는 `duit-diary:v1:<vaultId>:<장의 ID>` |
| 사진 | webp 를 넣은 봉투. AAD 는 `duit-diary-photo:v1:<vaultId>`. 이름(`photoHash`)은 봉투 전체의 SHA-256 을 소문자 16진수로 적은 것 |
| `passwordKey` | 비밀번호에서 Argon2id 로 만든 열쇠로, 일지 열쇠를 넣은 봉투(61바이트). AAD 는 `duit-diary-key:v1:<vaultId>:password` |
| `recoveryKey` | 복구 코드로 똑같이 만든 것. salt 를 따로 뽑고, AAD 의 끝은 `recovery` |

- 장의 내용은 `{"role": "NURSE", "date": "2026-12-26", "text": "…"}` 처럼 적은 JSON(UTF-8)이다. 역할과 날짜는 꼭 넣는다 (ID 를 보고 어느 날인지 알 수 없다). 나머지 칸은 앱이 정한다. 모르는 칸은 고쳐 보낼 때 그대로 남긴다 (새 앱이 쓴 칸을 옛 앱이 지우지 않는다)
- `passwordKey`·`recoveryKey` 는 `{salt, memoryKib, iterations, parallelism, wrappedKey}` 다. Argon2id 는 버전 1.3(0x13), 결과 32바이트다. 새로 만들 때는 salt 무작위 16바이트, `memoryKib` 65,536, `iterations` 3, `parallelism` 1 로 한다. 풀 때는 받은 값을 그대로 쓴다. 서버는 `memoryKib` 19,456~1,048,576, `iterations` 2~20, `parallelism` 1~8, salt 16~64바이트, `wrappedKey` 48~128바이트만 받는다
- 비밀번호는 유니코드 NFC 로 바꾼 UTF-8 바이트로 쓴다 (한글을 풀어 적는 기기에서도 같은 비밀번호가 된다). 그 밖에는 빈칸 하나도 고치지 않는다. 서버는 비밀번호를 볼 수 없으므로 너무 짧거나 쉬운 비밀번호는 앱이 막는다
- 복구 코드는 `0123456789ABCDEFGHJKMNPQRSTVWXYZ` 에서 무작위로 뽑은 24자다. 화면에는 끊어서 보여 줘도 된다. 사람이 넣은 것은 빈칸과 `-` 를 빼고 대문자로 바꾼 뒤, `O` 는 `0` 으로 `I` 와 `L` 은 `1` 로 바꿔서 쓴다
- 무작위 값은 모두 암호용 난수(Dart 는 `Random.secure()`)로 뽑는다
- 봉투의 형식을 바꾸려면 서버의 `DiaryEnvelope` 에 새 형식 번호를 먼저 더한다. 서버는 모르는 형식을 잠그지 않은 것으로 보고 받지 않는다

맞춰 볼 값이다 (`DiaryCipherTest` 가 지킨다). `vaultId` 는 `0f8fad5b-d9cb-469f-a165-70867728950e`, 일지 열쇠는 `00 01 02 … 1f`, salt 는 `00 01 … 0f`, nonce 는 `00 01 … 0b`, Argon2id 는 위의 새로 만들 때 값이다.

| 넣는 것 | 나와야 하는 것 |
|--------|-------------|
| `NURSE`, `2026-12-26` 의 장 ID | `l9oWQlStx03jsGD74ITxyg` |
| 그 장에 `{"role":"NURSE","date":"2026-12-26","text":"첫 야간"}` 을 넣은 `body` | `AQABAgMEBQYHCAkKCzwgpHSpgOAhrw/C2eKsWkGhsuZAlVllXgpX17MwWDKfMyaM0I21d+AAhkXPZDWDGALM3GfqUoGnRCwcyxPiVWEFwI61webrqA==` |
| 비밀번호 `봄날의 간호사 7` 에서 만든 열쇠 (16진수) | `bab3eba551d240905d6838105efee6029695802725846e3e89acaf4cc740972c` |
| 그 열쇠로 감싼 `passwordKey.wrappedKey` | `AQABAgMEBQYHCAkKC6DLXo4Fz7enCFF9w4E/PSRg/TDVgwulrgQfRjdbVORM7GJ8akyV7Inb1uxbwA0aYw==` |
| 복구 코드 `0123456789ABCDEFGHJKMNPQ` 에서 만든 열쇠 (16진수) | `c8f57c4d0f876c3212b3da8d669bfe2a7ba1e3fb5c66d0793ba7d2b814518439` |
| 그 열쇠로 감싼 `recoveryKey.wrappedKey` | `AQABAgMEBQYHCAkKC/4zim/jiFRR16Fs2pYumOH/THqG/BczaW2ElFtar0K2NAwN/Q25vDbRV+NWLrA8xQ==` |

### 켜고 열기

일지 열쇠는 폰의 안전한 저장소(Keychain, Keystore)에 둔다. 백업으로 다른 기기에 옮겨 가지 않게 한다. 감싼 열쇠는 다른 기기가 바꿀 수 있으므로 폰에 두지 않고, 비밀번호를 물을 때마다 `GET /diary/vault` 로 받는다. 이 응답에는 설정 화면에 보여 줄 장 수(`entryCount`), 마지막으로 저장한 시각(`lastSavedAt`), 이 기기에서 열려 있는지(`open`)도 있다.

**켜기**
1. 복구 코드를 보여 주고 사람이 적어 둔 것을 확인한다. 서버에는 다시 보여 줄 방법이 없다
2. `POST /diary/vault` 로 `{vaultId, passwordKey, recoveryKey}` 를 보낸다. 201 이면 이 기기는 바로 열린 것이다
3. 폰에 있는 장을 모두 보낸다 (아래 "장 맞추기")
- 답이 없으면 만든 것을 버리지 말고 같은 본문을 다시 보낸다. 이미 켜졌으면 그대로 201 이다
- 409 `DIARY_ALREADY_ON` 이면 다른 기기가 먼저 켰다. 만든 열쇠와 복구 코드를 버리고 아래 "다른 기기에서 열기" 로 간다

**다른 기기에서 열기**
1. `GET /diary/vault` 를 받는다. 404 면 켜지 않은 것이다
2. 받은 `passwordKey` 의 값과 사람이 넣은 비밀번호로 열쇠를 만들어 `wrappedKey` 를 푼다. 풀리지 않으면 비밀번호가 틀렸다
3. `POST /diary/vault/open` 으로 `{vaultId}` 를 보낸다. 204 를 받으면 일지 열쇠를 저장한다
4. `cursor: null` 로 맞추기 시작한다. 이 폰에 써 둔 장이 있으면 `baseVersion` 0 으로 함께 보낸다

**비밀번호 바꾸기, 복구 코드 새로 만들기** (열려 있는 기기에서)
1. `GET /diary/vault` 로 지금 `keyVersion` 을 받는다
2. 새 비밀번호(복구 코드)로 **같은 일지 열쇠**를 감싼다. `vaultId` 도 그대로다
3. `PUT /diary/vault/keys` 로 `{vaultId, keyVersion, passwordKey}` 를 보낸다. 복구 코드면 `recoveryKey` 다. 둘 다 보내도 된다
- 장은 다시 올리지 않고, 열려 있는 다른 기기도 그대로 열려 있다
- 답이 없으면 같은 본문을 다시 보낸다. 409 `DIARY_KEYS_CHANGED` 면 그사이 다른 기기가 바꿨다. 1번부터 다시 한다

**비밀번호를 잊었을 때**: 열려 있는 기기가 있으면 거기서 바꾼다. 없으면 복구 코드로 `recoveryKey` 를 풀어 "다른 기기에서 열기" 와 똑같이 연 다음 비밀번호를 바꾼다. 둘 다 잊었으면 열 방법이 없다. 끄고 새로 켠다.

### 장 맞추기 (`POST /api/v1/diary/sync`)

```jsonc
// 요청
{
  "vaultId": "0f8fad5b-d9cb-469f-a165-70867728950e",
  "cursor": "mc3x1k2.41",      // 지난 응답의 cursor. 처음이면 null
  "changes": [
    {"id": "l9oWQlStx03jsGD74ITxyg", "baseVersion": 3, "body": "AQAB…", "photoHash": null},     // 받아 본 version 3 을 고쳤다
    {"id": "9ea7U7E8WUJhqEEEYuNjTG", "baseVersion": 0, "body": "AQAB…", "photoHash": "3f79…"},  // 새로 썼다
    {"id": "Zk3vX9wq0LrB7yTn2HsD5A", "baseVersion": 1, "body": null, "photoHash": null}         // 지웠다
  ],
  "more": false                 // 나눠 보내는 중이면 true
}
// 응답
{
  "cursor": "mc3x1k2.45",
  "reset": false,
  "more": false,
  "entries":   [{"id": "…", "version": 2, "body": "AQAB…", "photoHash": null, "savedAt": 1798300800000}],  // 다른 기기에서 바뀐 장. 지운 장은 body 가 null
  "saved":     [{"id": "…", "version": 4, "savedAt": 1798300800000}],                                      // 저장한 장
  "conflicts": [{"id": "…", "version": 5, "body": "AQAB…", "photoHash": null, "savedAt": 1798300700000}],  // 저장하지 않은 장. 지금 저장되어 있는 것을 준다
  "rejected":  [{"id": "…", "message": "사진이 없습니다. 사진을 먼저 올려 주세요"}]                              // 받을 수 없는 장
}
```

`cursor`·`reset`·`more` 의 뜻은 `sync` 와 같다. `body` 와 `photoHash` 는 비울 때도 null 을 적는다. 칸이 빠졌으면 앱의 실수로 보고 그 장을 받지 않는다.

#### 앱이 하는 일

시험 코드의 `DiaryPhone` 이 글을 맞추는 규칙을 그대로 옮긴 것이다 (사진은 다루지 않는다). 폰은 장마다 글, 붙인 사진, `version`, 보낼 것인지를 둔다. `version` 은 폰의 글이 서버의 몇 번째 것에서 이어 쓴 것인지다. 맞춘 적이 없으면 0 이다. **cursor 를 지울 때는 `version` 도 모두 0 으로 한다.** 둘은 같은 때의 번호다. `version` 만 남겨 두면 백업에서 되살린 서버에서 보지 못한 글을 덮어쓸 수 있다. 장은 ID 가 아니라 역할과 날짜로 찾는다. 껐다가 새로 켜면 일지 열쇠가 바뀌어 ID 도 모두 달라진다.

1. 쓰거나 지우면 폰에 먼저 저장하고 **보낼 것**으로 표시한다. 지운 장도 지웠다는 표시로 남긴다
2. 1초쯤 모아 보낸다. 요청은 한 번에 하나만 보낸다. 한 요청에 100장(본문 4MB)까지고, 넘으면 `more: true` 로 나눠 보낸 뒤 마지막 것만 `false` 로 보낸다
3. `changes` 는 보내기 전에 폰에 저장하고 답을 받을 때까지 둔다. **답이 없거나 5xx 면 그것을 그대로 다시 보낸다.** 새로 잠그면 암호문이 달라져 서버가 같은 글인 줄 모른다. 그래도 글을 잃지는 않지만 자기가 쓴 글과 겹쳤다고 나온다. 기다리는 사이에 고친 글은 답을 받은 다음에 보낸다
4. `saved` 는 그 장의 `version` 을 적고 보낼 것 표시를 지운다. 기다리는 사이에 또 고쳤으면 표시를 남긴다
5. `conflicts` 와 `entries` 는 같은 방법으로 받는다
   - 폰의 `version` 과 같으면 이미 맞춘 장이다. 건너뛴다
   - 보낼 것이 아니면 받은 글로 바꾼다
   - 보낼 것이면 두 글을 합친다. 합친 글이 받은 글과 다르면 이어서 보낸다
   - 받은 `version` 은 글을 바꾸거나 합칠 때만 함께 적는다. **글은 그대로 두고 `version` 만 적으면 안 된다.** 다음에 보낼 때 그 글을 덮어쓴다
   - 풀리지 않는 장은 건너뛰고 `version` 도 적지 않는다. 더 새로운 앱이 다른 형식으로 잠갔을 수 있다. 그 장은 이 폰에서 고쳐도 보내지 않는다. 앱을 새로 받으면 7번처럼 처음부터 다시 맞춘다
6. 글, `version`, `cursor` 를 한 번에 저장하고, 답을 기다리던 `changes` 를 지운다. `more` 가 true 거나 보낼 것이 남았으면 바로 다시 보낸다
7. **cursor 를 보냈는데 `reset` 이 true 면** 응답의 나머지는 읽지 않는다. cursor, 답을 기다리던 `changes`, 지웠다는 표시만 남은 장을 버린다. 남은 장은 모두 `version` 을 0 으로 하고 보낼 것으로 표시해 처음부터 다시 맞춘다. 사진도 다시 올린다
8. `rejected` 는 폰에 그대로 두고, 사람이 그 장을 다시 고치거나 앱을 다시 켤 때까지 보내지 않는다. 사진을 붙인 장이면 사진을 다시 올리고 한 번은 바로 보내 본다 (7일 넘게 어느 장도 쓰지 않아 지워졌을 수 있다). 그 사진이 폰에도 없으면 사진을 떼고 글만 보낸다
9. 다른 계정으로 로그인하면 일지 열쇠, cursor, 답을 기다리던 `changes` 를 지우고 `version` 을 모두 0 으로 한다

보낼 때: 앱을 열 때, 썼을 때, 화면에 뜨지 않는 푸시 `type=sync` 를 받았을 때 (일지를 열어 둔 기기는 `POST /api/v1/sync` 와 이 주소를 모두 부른다).

#### 두 글을 합치는 법

| 받은 장과 폰의 장 | 남기는 것 |
|-----------------|---------|
| 한쪽은 지웠고 한쪽은 썼다 | 쓴 글 |
| 한쪽의 줄이 다른 쪽에 순서대로 모두 들어 있다 | 더 많이 든 글 |
| 서로 다르다 | 받은 글 뒤에, 폰의 글에서 받은 글에 없는 줄을 이어 붙인다 |

- 지운 줄이 되살아날 수는 있어도 쓴 글이 사라지지는 않는다. 이어 붙였으면 사람에게 알려 정리하게 한다
- 사진이 서로 다르면 어느 것을 남길지 사람에게 묻는다. 고를 때까지 장에는 받은 사진을 붙여 두고, 폰의 사진은 지우지 않는다
- 기분처럼 하나만 고르는 칸은 폰의 것을 남긴다

### 잠그기와 끄기

- **409 `DIARY_LOCKED`**: 다른 기기에서 이 기기의 일지를 잠갔거나, 로그아웃했다가 다시 로그인했다. 일지 열쇠만 지우고 비밀번호를 다시 묻는다. 폰에 있는 장과 `version`, cursor, 답을 기다리던 `changes` 는 지우지 않는다. 다시 열면 하던 데서 이어진다
- **409 `DIARY_VAULT_CHANGED`**: 다른 기기에서 끄거나 새로 켰다. 일지 열쇠, cursor, 답을 기다리던 `changes` 를 버리고 `version` 을 모두 0 으로 한다. 폰에 있는 글은 지우지 않는다. `GET /diary/vault` 가 404 면 꺼진 것이고, 아니면 새로 켠 것이라 비밀번호를 묻는다
- **다른 기기 잠그기**: 기기 목록(`GET /api/v1/devices`)의 `diaryOpen` 이 그 기기에서 일지가 열려 있는지다. `DELETE /diary/vault/open/{deviceId}` 로 잠그면 그 기기로 화면에 뜨지 않는 푸시 `type=diary_locked` 가 간다. 푸시를 받은 기기는 `GET /diary/vault` 의 `open` 이 false 거나 확인할 수 없으면 위의 `DIARY_LOCKED` 처럼 한다. 푸시를 받지 못한 기기도 다음 요청에서 409 를 받는다
- 로그아웃하면 그 기기의 일지도 잠긴다. 앱도 일지 열쇠를 지운다
- **끄기, 새로 시작하기**: `DELETE /diary/vault?vaultId=` 는 계정의 장, 사진, 열쇠를 바로 모두 지운다. 되돌릴 수 없으니 먼저 확인받는다. 폰에 있는 글은 어느 기기에서도 지워지지 않는다. 잠긴 기기에서도 된다. 답이 없으면 다시 보낸다 (이미 꺼졌으면 204). 열려 있는 기기라면 끄기 전에 `more` 가 false 가 될 때까지 받고 사진도 모두 받아 둔다. 끈 다음에는 `DIARY_VAULT_CHANGED` 때처럼 정리한다

### 일지 사진 (`/api/v1/diary/photos/{hash}`)

"내 그림" 과 같은 순서로 올리고 받는다. 다른 점은 이렇다.

- 본문은 webp(200KB까지)를 넣은 봉투고, 올리고 받는 형식은 `application/octet-stream` 이다
- 일지를 열어 둔 기기만 올리고 받는다 (아니면 409 `DIARY_LOCKED`)
- 사진을 새로 붙이거나 바꿀 때만 장보다 먼저 올린다. 글만 고칠 때는 다시 올리지 않는다
- 잠근 봉투를 폰에 두고 다시 쓴다. 다시 잠그면 이름이 달라져 같은 사진이 두 장이 된다
- 어느 장도 쓰지 않는 사진은 마지막으로 올렸거나 장에서 뗀 때부터 7일 뒤에 지운다

### 한도

한 장은 잠근 뒤 64KB, 한 사람에 10,000장(지운 장까지), 사진 1,000장까지다. 장이 넘치면 `rejected` 로, 사진이 넘치면 409 `CONFLICT` 로 알린다. 두 글을 합치다 64KB 를 넘으면 폰에 두고 사람에게 줄여 달라고 한다. 응답은 한 번에 100장까지 주고, 남으면 `more` 가 true 다.

### 운영

- 백업에서 되살렸으면 서버를 켜기 전에 `UPDATE diary_vaults SET epoch = UNIX_TIMESTAMP(NOW(3)) * 1000` 을 한다. 열어 둔 기기들이 폰에 있는 장을 다시 보내 스스로 맞춘다. 1을 더하지 않고 지금 시각을 넣는 것은, 같은 백업에서 두 번 되살려도 앞의 번호와 섞여 보지 못한 글을 덮어쓰지 않게 하려는 것이다
- 백업 뒤에 바꾼 비밀번호와 복구 코드는 예전 것으로 돌아간다. 열려 있는 기기에서 다시 바꾼다. 백업 뒤에 끈 일지는 다시 켜져 있으니 다시 끈다
- 쓰는 트랜잭션은 `diary_vaults` 의 그 회원 행을 가장 먼저 잠근다 (`DiaryVaultAccess`). 이유는 entities.md "행 잠금"

## 공휴일 (`GET /api/v1/holidays`)

- 서버가 아는 공휴일을 날짜순으로 모두 준다. 대체공휴일·선거일·임시공휴일도 날짜마다 한 행이다. 앱은 하루에 한 번쯤 받아 폰에 둔다
- 다음 해 것은 정부가 월력요항을 발표하면(해마다 6월쯤) 관리자 API `PUT /api/v1/admin/holidays/{date}` 로 더한다. 새로 정해진 임시공휴일도 같다

## 다른 캘린더 앱에서 보기 (`/api/v1/calendar-feed`)

폰 캘린더에는 앱이 바로 넣는다. 서버는 거치지 않는다. 구독 주소는 폰 캘린더를 보지 않는 앱, 컴퓨터, 가족의 폰에서 볼 때만 쓰는 느린 길이다. 캘린더 앱이 하루에 한두 번만 받아 가기도 하므로 화면에 하루쯤 늦을 수 있다고 적는다.

- ‘구독 주소 복사’는 `PUT /calendar-feed {content, nameStyle, includesDaysOff, timed}` 를 불러 받은 `url` 을 복사한다. 이미 있으면 주소는 그대로다
- `content` 는 주소에 들어가는 것이다. 간호사와 역할을 고르지 않은 사람은 `DUTY`, 학생과 입사를 기다리는 사람은 `DEADLINE` 을 보낸다
  - `DUTY`: 지난달 1일부터 1년 뒤까지의 근무. 남에게 보여 줄 때와 같은 것만 넣는다. 어떤 휴가인지, 연장근무, 메모는 없다. `LETTER` 면 오프는 O, 휴가는 V 로 적는다
  - `DEADLINE`: 북마크한 행사·채용공고·봉사의 남은 마감. 알림을 꺼 두었어도 넣고, 여러 출처에서 북마크한 같은 공고는 한 번만 넣는다. 지원 일정은 넣지 않는다
- **주소 하나에는 한 가지만 들어간다.** 역할을 바꿔도 앞의 주소에는 그대로 근무가 나온다. 가족이나 동료에게 준 주소에서 북마크한 공고가 보이면 안 되기 때문이다. `content` 를 바꿔 `PUT` 하면 새 주소가 되고 앞의 주소는 닫힌다
- ‘이름’, ‘쉬는 날도 넣기’, ‘시간에 맞춰 넣기’는 폰 캘린더와 같은 값을 쓴다. 바꿨을 때 `GET` 의 `content` 가 지금 화면의 것과 같으면 다시 `PUT` 한다. 다르면 아직 주소가 없는 것으로 본다
- 새 주소로 바꾸려면 닫고(`DELETE`) 다시 만든다. 앞의 주소는 바로 닫힌다. 주소를 아는 사람은 누구나 볼 수 있으므로, 잘못 보냈을 때 쓰는 길이다
- 거꾸로 다른 캘린더의 주소를 붙여 넣어 내 일정을 가져오는 것은 폰이 그 주소에서 바로 받는다. 주소도 일정도 서버에 보내지 않는다
- 서버에서 고칠 때: 주소의 난수는 `duit.ics` 앞의 한 칸을 통째로 쓴다. 그래야 `GlobalExceptionHandler` 가 로그에서 가린다

## 서버가 멈췄을 때

상태 파일은 듀잇 서버와 다른 곳에 있다: `https://status.dutyit.net/index.json`. 로그인이 필요 없고, 다른 곳으로 한 번 넘겨 주므로 따라가야 한다. `Content-Type` 은 `text/html` 이지만 내용은 JSON 이다.

- 서버가 멈춘 것으로 보는 때는 셋이다. 연결하지 못했을 때, `code` 가 없는 5xx 를 받았을 때(서버 앞단이 대신 답한 것이다), `sync` 가 5xx 를 받았을 때. 그때만 이 파일을 받아 본다. 열리면 ‘듀잇 서버를 고치고 있어요’, 이것도 열리지 않으면 ‘인터넷이 끊겼어요’다. 어느 쪽이든 달력은 그대로 쓴다
- 다른 요청이 `code` 가 있는 503 을 받았으면(`FEATURE_NOT_READY`, `PLUS_STORE_UNAVAILABLE`, `ASSISTANT_PAUSED` 등) 서버는 켜져 있고 그 기능만 쉬는 것이다. 그 화면에서만 알린다
- 안내할 글은 `data.attributes.announcement` 와, `included` 가운데 `type` 이 `status_report` 인 것이다. `title`, `starts_at`, `ends_at`, `aggregate_state` 가 있고, 이어진 `status_update` 의 `message` 에 자세한 글이 있다. `aggregate_state` 가 `resolved` 면 끝난 것이고, 점검은 `starts_at` 과 `ends_at` 사이에만 보여 준다. 직접 적은 글에는 `ends_at` 이 없다. 보여 줄 글이 없으면 정해 둔 문구만 보여 준다
- `data.attributes.aggregate_state` 는 `operational`, `degraded`, `downtime`, `maintenance` 가운데 하나다. 장애를 늦게 알아챌 수 있으므로, 폰이 연결하지 못했는데 `operational` 이어도 서버를 고치는 중으로 보여 준다
- 다시 연결하는 간격은 30초부터 두 배씩 늘리고, 폰마다 조금씩 어긋나게 한다. 서버가 켜지는 순간 모든 폰이 한꺼번에 몰리지 않게 한다. 어긋나게 한 것까지 합쳐 4분을 넘기지 않는다. 서버는 켜진 뒤 5분 동안만 쌓여 있던 ‘일어났어요’를 기다린다 (`wake.md`). 앱을 열거나 인터넷이 돌아오면 바로 한 번 한다
- 로그인은 서버가 401 로 답했을 때만 끝낸다. 연결하지 못했거나 5xx 면 그대로 둔다
- 운영: 서버를 멈출 일이 있으면 그 전에 상태 페이지에 점검(Maintenance)을 올린다. 갑자기 멈췄으면 공지(Announcement)를 적는다. 앱을 고치지 않아도 글이 바뀐다
