# 근무 공간 (domain.sync, domain.duty, domain.holiday)

> 간호사의 근무표와, 그것을 둘러싼 기능의 서버 규칙과 앱과의 약속.
> 앱은 이 문서대로 만든다. 값의 정확한 타입은 Swagger 와 각 `*Detail` 클래스에 있다. 친구에게 보여 주는 것과 링크는 `friends.md`, 병동 근무표는 `ward.md`.

## 원칙

- **폰이 먼저다**: 고친 것은 폰에 먼저 저장하고 화면에 바로 보인다. 서버는 다른 기기와 허락한 사람에게 전해 줄 뿐이라, 서버가 멈춰도 달력은 열리고 고쳐진다
- **받지 않는 값은 자리도 만들지 않는다**: 급여 기준·시급·대기 수당, 폰 캘린더의 내 일정, 수험번호와 합격 여부, 근무표 사진과 달력 캡처, 친구가 보낸 그림으로 넣은 친구 근무, 환자 정보. 앱이 잘못 보내도 저장하지 않게 받을 칸을 클래스(`SyncValue`)로 정해 두고 나머지는 버린다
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
      {"key": "2026-12-26", "changedAt": 1798300799000, "value": {"typeId": "N"}},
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
  "conflicts": [{"collection": "dutyDays", "key": "2026-12-26", "kept": "SENT", "other": {"typeId": "E"}, "deviceName": "iPad"}],
  "rejected": [{"collection": "dutyDays", "key": "2026-12-28", "message": "overtimeMinutes 는 0~1440이어야 합니다"}]
}
```

### 앱이 하는 일

`SyncConvergenceTest` 의 `Device` 가 이 규칙을 그대로 옮긴 것이다.

1. 고치면 폰에 저장하고 **보낼 것**으로 표시한다. `changedAt` 은 지금 시각이고, 같은 항목을 앞서 고친 시각보다는 반드시 크게 한다 (시계를 뒤로 돌린 때)
2. 1초쯤 모아 보낸다. 받으러 갈 때도 보낼 것이 있으면 **반드시 함께** 보낸다. 한 요청에 1,000건(본문 2MB)까지고, 넘으면 `more: true` 로 나눠 보낸 뒤 마지막 것만 `false` 로 보낸다
3. 응답이 오면 보낸 것의 표시를 지운다. 기다리는 사이에 또 고친 것은 표시를 남긴다
4. `changes` 를 폰에 적는다. 보낼 것으로 표시된 항목은 건너뛴다 (방금 고친 것이 더 나중이다). 모르는 종류도 건너뛴다
5. `cursor` 를 저장한다. 4번과 한 번에 저장해야 한다. `more` 가 true 면 바로 다시 받는다
6. 응답이 없거나 5xx 면 그대로 두었다가 다시 보낸다. 두 번 보내도 한 번 보낸 것과 같다. 401 만 로그인이 끝난 것이다
7. **cursor 를 보냈는데 `reset` 이 true 면** 서버가 그 cursor 를 모르는 것이다. cursor 를 지우고 폰에 있는 것을 모두 보낼 것으로 표시해 다시 보낸다. 서버를 백업에서 되살린 때에도 폰에 있던 것이 이렇게 다시 올라온다
8. `rejected` 는 폰에 그대로 두고 앱을 다시 켰을 때 한 번 더 보낸다. 서버가 아직 모르는 종류일 수도 있다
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

되돌리기는 바꾸기 전 값을 새 변경으로 보내면 된다. 달력을 옮겨 온 것(사진, 캡처, 폰 캘린더)도 날마다의 변경으로 보내고, 되돌리기는 폰이 바꾸기 전 근무를 다시 보낸다. 옮겨 오기만을 위한 주소는 없다.

### 합치는 규칙 (`SyncLedger`)

- 한 사람의 변경마다 번호(revision)를 매긴다. cursor 는 이 기기가 어느 번호까지 받았는지다
- **받아 본 값을 고친 것이면 보낸 값이 남는다**. 기기 시계가 틀려도 그렇다
- **받지 못한 변경과 겹치면 나중에 바꾼 쪽이 남는다**. 시각이 같으면 저장된 쪽이다. 다른 기기가 바꾼 것이고 값이 다르면 `conflicts` 로 알린다. `kept` 가 `STORED` 면 남은 값이 `changes` 에도 있고, `other` 는 남지 않은 값이다
- 기기 시계가 `sentAt` 기준으로 1분 넘게 틀렸으면 그만큼 고친 시각으로 견준다. 서버 시각보다 앞선 시각은 지금으로 자른다
- 보내지 않은 칸은 저장된 값을 그대로 둔다 (다른 기기의 새 앱이 쓰는 칸을 옛 앱이 지우지 않는다). 비우려면 null 을 보낸다
- 지운 것도 행을 남긴다 (`deleted`). 그래야 다른 기기가 지운 것을 안다

### 종류

| 이름 | key | value | 저장 |
|------|-----|-------|------|
| `dutyDays` | 날짜 (2000~2099년) | `DutyDayDetail`: `typeId`(근무 종류 ID), `overtimeMinutes`(null = 아직 적지 않음, 0 = 제때 퇴근), `mealSkipped`, `wishedOff`(희망 오프), `callOuts[{startMinute, endMinute}]`(그날 0시부터, 다음 날까지 2,880) | `duty_days` |
| `dutyTypes` | 근무 종류 ID | `DutyTypeDetail`: `letter`, `name`, `kind`, `startMinute`·`endMinute`(끝이 이르면 다음 날), `leaveQuarters`(연차에서 빠지는 양, 하루 4·반차 2·반반차 1), `sleepLeaveNights`, `emergencyOff`, `countsWholeStandby`(대기 시간을 모두 근무로 셈), `archived`, `sortOrder` | `duty_types` (지운 것까지 200개) |
| `dutyMonths` | 달 (`2026-12`) | `DutyMonth`: `wishDeadline`(희망 오프 신청 마감일) | `sync_documents` |
| `dutySpaceSettings` | `main` | `DutySpaceSettings`: `role`(NURSE·STUDENT·WAITING), `opensFirst` | `sync_documents` |
| `decorDays` | 날짜 | `DecorDay`: `sticker`(그날 놓은 소품), `tapePattern`·`tapeDays`·`tapeText`(그날 시작하는 테이프나 메모. 뗄 때는 셋 다 null) | `sync_documents` |
| `decorMonths` | 달 | `DecorMonth`: `title`, `titlePattern` | `sync_documents` |
| `decorSettings` | `main` | `DecorSettings`: `paper`(속지), `paperLight`(낮·밤으로 고정), `handwriting` | `sync_documents` |
| `dDays` | `main` | `DDay`: `date`, `name`, `image`(곁들인 사진) | `sync_documents` |
| `wakeAlarmSettings` | `main` | `WakeAlarmSettings`: 준비·이동·일찍 도착, 근무마다 켜고 끄기와 앞뒤로 맞춘 시간, 끄는 방법, 태블릿이 대신 울리기 | `sync_documents` |
| `wakeAlarmDays` | 근무한 날짜 | `WakeAlarmDay`: 이번 한 번만 끈 알람 `skipsWake`·`skipsNap`·`skipsAfterNight` | `sync_documents` |

- **근무 종류 ID**: 처음부터 있는 종류는 `D E N O V T em hf sl sk` 다 (내용은 `friends.md`). 사용자가 만든 종류는 임의의 영문·숫자 8자로 짓는다. 글자를 ID 로 쓰면 두 기기에서 따로 만든 종류가 하나로 합쳐진다. 대소문자를 구분한다
- 근무 종류의 글자는 앱에서 3자, 이름은 12자까지 받는다 (서버는 16자·50자까지)

- **꾸민 달력은 역할과 상관없이 하나다**: 간호학생이 간호사로 바꿔도 꾸민 날이 그대로 남는다
- 소품·속지·무늬는 앱 안에 있는 그림이라 이름(영문·숫자 32자까지)만 주고받는다. 서버는 어떤 이름이 있는지 모른다. 모르는 이름을 받은 옛 앱은 그 자리를 비워 두고, 고치지 않은 칸을 보내지 않으면 이름이 그대로 남는다
- 알람은 폰이 근무표와 이 설정으로 시각을 셈해 울린다. 배터리·권한을 살핀 결과와 찍어 둔 바코드는 그 폰에만 둔다

### 새 종류를 더할 때

- 서버가 읽거나 찾는 값이면 테이블을 만들고 `SyncedRow` 를 상속한 엔티티와 `SyncStore` 빈을 더한다. 전해 주기만 하는 값이면 `SyncDocumentType` 빈 하나면 된다
- 받을 칸은 모두 기본값이 있는 `data class … : SyncValue` 로 적고, 칸 안에 칸을 두지 않는다 (보내지 않은 칸을 남기는 것은 바깥 칸까지다). `requireValid()` 에서 한도를 확인한다. 이미 저장된 값을 읽을 때는 확인하지 않으므로 한도를 줄여도 있던 값은 남는다. 있던 칸의 타입은 바꾸지 않는다
- 키가 날짜나 달처럼 정해져 있지 않으면 한 사람이 만들 수 있는 수를 정한다
- 회원을 가리키므로 `UserWithdrawalIntegrationTest` 에 행을 하나 더한다

### 운영

- 백업에서 되살려 번호가 뒤로 갔으면 서버를 켜기 전에 `UPDATE sync_states SET epoch = UNIX_TIMESTAMP(NOW(3)) * 1000` 을 한다. 기기들이 폰에 있는 것을 다시 보내 스스로 맞춘다. 1을 더하지 않고 지금 시각을 넣는 것은, 같은 백업에서 두 번 되살려도 앞에서 쓴 번호와 겹치지 않게 하려는 것이다
- 쓰는 트랜잭션은 언제나 `sync_states` 의 그 회원 행을 가장 먼저 잠근다 (`SyncStateRepository.insertIfAbsent` → `findForUpdate`). 이유는 entities.md "행 잠금"

## 내 그림 (`/api/v1/my-images/{hash}`)

디데이 사진처럼 올린 사람만 보는 작은 webp. `hash` 는 내용의 SHA-256 이다.

1. 앱이 만든 webp(200KB까지)를 `PUT /api/v1/my-images/{hash}` 로 올린다. 본문은 그림 그대로다
2. 204 를 받은 뒤에 그림을 쓰는 줄을 `sync` 로 보낸다. 값의 `image` 칸에 해시를 적는다. 예전에 올린 그림을 다시 쓸 때도 1번부터 한다. 되돌리려는 그림이 폰에 없으면(다른 기기에서 올린 그림) 1번을 건너뛴다. 그만 쓴 지 7일까지는 서버에 있다
3. 다른 기기는 받은 줄의 `image` 로 `GET /api/v1/my-images/{hash}` 를 한 번 받아 폰에 둔다

- 쓰는 줄이 없는 그림은 마지막으로 올렸거나 그만 쓴 때부터 7일 뒤에 지운다. 지우는 요청은 따로 없다
- 처음부터 다시 보낼 때(`reset`)는 폰에 있는 그림도 함께 올린다
- 그림을 쓰는 종류를 더하려면 값의 클래스가 `SyncImageValue` 를 구현하면 된다

## 공휴일 (`GET /api/v1/holidays`)

- 서버가 아는 공휴일을 날짜순으로 모두 준다. 대체공휴일·선거일·임시공휴일도 날짜마다 한 행이다. 앱은 하루에 한 번쯤 받아 폰에 둔다
- 다음 해 것은 정부가 월력요항을 발표하면(해마다 6월쯤) 관리자 API `PUT /api/v1/admin/holidays/{date}` 로 더한다. 새로 정해진 임시공휴일도 같다
