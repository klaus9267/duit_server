# Entity Rules

> JPA 엔티티 작성 규칙, 예시, 안티패턴

## 기본 규칙

### 클래스 선언
- **`class` 사용** (절대 `data class` 사용 금지)
- `data class`는 `equals()`, `hashCode()`, `copy()`를 자동 생성하여 Lazy Loading 시 전체 관계가 로드되거나, `copy()`로 의도치 않은 엔티티 복제가 발생할 수 있음
- 예외: `@Embeddable` 값 객체는 `data class` 허용 (예: `AlarmSettings`)

### ID 전략
```kotlin
@Id
@GeneratedValue(strategy = GenerationType.IDENTITY)
val id: Long? = null
```
- `val` (불변) — ID는 DB가 생성하므로 코드에서 변경 불가
- `Long?` (nullable) — 영속화 전에는 `null`

### 감사 필드 (Audit Fields)
```kotlin
@EntityListeners(AuditingEntityListener::class)
class Event(
    // ...
    @CreatedDate
    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    var updatedAt: LocalDateTime = LocalDateTime.now(),
)
```
- `@EntityListeners(AuditingEntityListener::class)` **필수**
- `createdAt`: `val` + `@CreatedDate` + `updatable = false`
- `updatedAt`: `var` + `@LastModifiedDate`
- **혼용 금지**: `@CreatedDate`와 `@LastModifiedDate`를 잘못된 필드에 적용하지 않을 것
- **혼합 금지**: Spring Data(`@LastModifiedDate`)와 Hibernate(`@UpdateTimestamp`) 동시 사용 금지

### 테이블 네이밍
```kotlin
@Entity
@Table(name = "snake_case_plural")  // events, banned_ips, users
```
- snake_case + 복수형

### Enum 필드
```kotlin
@Enumerated(EnumType.STRING)
@Column(nullable = false)
var status: EventStatus = EventStatus.PENDING
```
- **모든 Enum 필드에 `@Enumerated(EnumType.STRING)` 필수**
- 미지정 시 Hibernate 기본값 `ORDINAL`이 사용되어 enum 순서 변경 시 데이터 깨짐

### 관계 매핑
```kotlin
// 소유 측 (FK를 가진 쪽) — EventHost
@ManyToOne(fetch = FetchType.LAZY, optional = false)
@JoinColumn(name = "event_id", nullable = false)
val event: Event

// 반대 측 — Event
@OneToMany(mappedBy = "event", cascade = [CascadeType.ALL], orphanRemoval = true)
@OrderBy("sortOrder ASC")
private val eventHosts: MutableList<EventHost> = mutableListOf()
```
- **기본 FetchType.LAZY** — EAGER 절대 금지
- N+1 방지: `@EntityGraph` 또는 `JOIN FETCH` 사용
- 소유 측: `@ManyToOne(fetch = FetchType.LAZY)` — FK를 가진 엔티티
- 반대 측: `mappedBy` + `cascade` + `orphanRemoval` 설정
- **대소문자를 구분하는 짧은 값** (번호, 주소에 넣는 값, 해시): 마이그레이션에서 `COLLATE utf8mb4_bin` 을 쓴다. `CHARACTER SET ascii` 로 두면 사용자가 보낸 한글과 견줄 때 MySQL 이 빈 결과 대신 오류를 내어, 404 여야 할 요청이 500 이 된다. H2 에서는 드러나지 않으므로 `MySqlIntegrationTestSupport` 로 확인한다
- **회원을 가리키는 `user`**: `@OnDelete(action = OnDeleteAction.CASCADE)` 를 붙이고 마이그레이션 외래키에도 `ON DELETE CASCADE` 를 쓴다. 빠뜨리면 그 행이 있는 회원은 탈퇴할 수 없다 (`UserWithdrawalIntegrationTest` 가 검사). 그 전에 만든 구독·채용공고 북마크·회사 북마크는 `UserService.withdraw` 가 먼저 지운다

### 행 잠금 (`@Lock(PESSIMISTIC_WRITE)`, 2026-12-26~)
- **회원처럼 다른 엔티티의 id 로 찾는 잠금 조회는 `@Query` 로 직접 쓴다** (`WHERE d.user.id = :userId`). 메서드 이름으로 만든 쿼리(`findBy...UserId...`)는 `users` 를 조인하고, `FOR UPDATE` 가 회원 행까지 잠가 그 회원의 다른 insert(외래키 확인)와 서로 기다린다
- **없으면 만들고 잠그기**: 있는지 보통 조회로 보고 → 없으면 `INSERT … ON DUPLICATE KEY UPDATE <키 컬럼> = <키 컬럼>` → 잠금 조회. `INSERT IGNORE` 는 겹친 요청들이 공유 잠금을 함께 쥔 채 잠금 조회의 배타 잠금을 서로 기다린다. 없는 행을 잠금 조회하면 빈 자리(gap)가 잠겨 다른 회원의 insert 까지 막는다
- **잠금 뒤에 읽어야 할 것이 있으면 잠금이 트랜잭션의 첫 문장이어야 한다**: 보통 조회를 먼저 하면 그때의 스냅숏이 굳어, 잠금을 기다리는 사이에 커밋된 것이 뒤의 조회에 보이지 않는다. 없을 수도 있는 행이면 확인하지 말고 바로 `INSERT … ON DUPLICATE KEY UPDATE` 부터 한다 (`SyncStateRepository`)
- **잠글 행은 하나씩 `=` 로 찾는다**: `INSERT … SELECT … WHERE id IN (…)` 은 읽은 행도 잠그는데, 표가 작거나 통계가 늦으면 MySQL 이 표를 통째로 읽어 남이 막 넣은 행까지 기다린다. 색인 힌트로도 막히지 않는다. 여러 사람을 잠글 때는 번호 순서로 한 사람씩 (`PublicProfileRepository.lock`), 여러 행을 넣을 때는 값을 적어 한 문장으로 넣는다 (`FriendBatchRepository`)
- **그사이 바뀌었는지를 시각으로 가리지 않는다**: 한꺼번에 온 요청은 `LocalDateTime.now()` 가 100만분의 1초까지 같을 때가 있다. 바뀔 때마다 하나씩 느는 수를 견준다 (`WardRosterFill.requestCount`, `SyncState.revision`)
- **교착으로 되돌려진 트랜잭션은 한 번 더 한다** (`TransactionTemplate.executeRetryingDeadlock`): 탈퇴처럼 여러 테이블을 함께 지우는 일은 다른 요청과 잠그는 순서를 맞출 수 없다. 처음부터 다시 하므로 안에서는 DB 만 바꾸고, 푸시나 외부 호출은 `runAfterCommit` 으로 미룬다
- **없을 수 있고 대신 만들어서도 안 되는 행**(끌 수 있는 일지)은 있는지를 앞선 트랜잭션에서 보고, 새 트랜잭션을 열어 첫 문장으로 잠근다. 그사이 지워졌을 수 있으니 잠금 조회의 결과가 없는 것도 다룬다 (`DiaryVaultAccess`)
- 잠금과 동시 요청은 H2 가 아니라 `MySqlIntegrationTestSupport` 로 운영 스키마의 MySQL 에서 확인한다. 겹치는 요청은 셋 이상으로 시험한다 (둘로는 위의 교착이 드러나지 않는다)

### 불변/가변 프로퍼티
- `val`: ID, 생성일, FK 관계(변경되지 않는 것)
- `var`: 업데이트 가능한 필드 (title, status, updatedAt 등)
- 컬렉션 관계: `val` + `emptyList()` 또는 `mutableListOf()`

### 도메인 로직
엔티티 내부에 비즈니스 로직 배치:
```kotlin
class Event(...) {
    fun updateStatus(time: LocalDateTime) {
        status = when {
            isFinished(time) -> EventStatus.FINISHED
            isActive(time) -> EventStatus.ACTIVE
            // ...
        }
    }
    
    // 행사 기간(startAt)이 없는 행사(공모전·서포터즈)는 모집 마감 시각에 끝난다
    private fun isFinished(time: LocalDateTime): Boolean =
        startAt?.let { time > (endAt ?: it) }
            ?: recruitmentEndAt?.let { time >= it }
            ?: false
}
```

### 행사 일정 (2026-12-05~)
- `startAt`·`endAt`(행사 기간)과 `recruitmentStartAt`·`recruitmentEndAt`(모집 기간) 모두 nullable. `events.start_at` 은 처음부터 NULL 허용 컬럼이라 마이그레이션 없이 엔티티 타입만 바꿨다
- 요청 검증(`@ValidDateRange`, `EventScheduleSource`): 행사 기간이 없으면 모집 마감 필수, 행사 종료만 있는 입력은 거절. 그래서 모든 행사에 끝나는 시점(endAt ?: startAt, 없으면 recruitmentEndAt)이 있다
- 행사 기간이 없는 행사의 상태: RECRUITMENT_WAITING → RECRUITING → (모집 마감 시각) FINISHED. EVENT_WAITING·ACTIVE 는 거치지 않는다. `findEventsWithIncorrectStatus` 의 조건도 같은 규칙이고, `FindEventsWithIncorrectStatusTest` 가 엔티티 계산과 일치하는지 조합으로 검사한다

### 인덱스
```kotlin
@Table(
    name = "events",
    indexes = [
        Index(name = "idx_status_id", columnList = "status, id DESC"),
    ]
)
```
- 인덱스 이름: `idx_` 접두사
- 자주 필터링/정렬하는 컬럼 조합에 복합 인덱스 추가

---

## 전체 엔티티 목록

| 엔티티 | 테이블 | 감사 필드 | 도메인 로직 | 관계 |
|--------|-------|----------|------------|------|
| Event | events | O (created, updated) | updateStatus(), update(), replaceHosts() | OneToMany(EventHost), OneToOne(View), OneToMany(Bookmark, Alarm) |
| EventType | event_types | O (created, updated) | changeLegacyCode(). 코드를 직접 정하므로 `Persistable`(isNew) | 없음. `events.event_type`(V19)·`subscriptions.event_type`(V20, VARCHAR 30)이 `code` 를 외래키로 가리킨다. `uk_event_types_name`, `ck_event_types_legacy_code`(legacy_code 는 기본 유형 11개 중 하나). 이름·설명은 `EventTypeTexts` 로 다듬어 저장한다. 관리·응답 규칙은 api-conventions "행사 유형" |
| EventHost | event_hosts | X | 없음 (Event.replaceHosts 가 관리) | ManyToOne(Event, Host). `sort_order` = 주최 순서, UNIQUE(event_id, host_id) |
| User | users | O (created, updated) | updateNickname(), updateSettings(), registerDeviceToken(), takeOverDeviceToken(), unregisterDeviceToken() | OneToMany(Bookmark, Alarm, UserDeviceToken), OneToOne(Admin) |
| UserDeviceToken | user_device_tokens | O (created, updated) | markRegistered(), transferTo() | ManyToOne(User), ManyToOne(LoginDevice?, `ON DELETE SET NULL`) |
| LoginDevice | login_devices | O (created, updated) | signIn(), signOut(), accepts(), openDiary(), lockDiary() | ManyToOne(User, `ON DELETE CASCADE`). 로그인한 기기 (V25). `uk_login_devices_user_key`(user_id, device_key) = 앱이 설치될 때 만든 값으로 같은 기기를 알아본다. `session_no` = 토큰에 넣는 번호, 로그아웃하면 +1. `auth_time` = 이 기기가 쓴 소셜 로그인 시각(epoch 초), 기기 목록의 `signedInAt` 이다. `diary_vault_id` = 이 기기에서 연 잠근 일지, 지금 켜진 것(`diary_vaults.vault_id`)과 같을 때만 열려 있다. 로그아웃한 행도 남긴다. 규칙은 아래 "로그인한 기기" |
| SyncState | sync_states | X | nextRevision() | OneToOne(User, `ON DELETE CASCADE`, PK 공유). 회원의 변경에 번호를 매기는 행 (V27). 쓰는 트랜잭션은 이 행을 가장 먼저 잠근다 |
| SyncDocument | sync_documents | X (바꾼 시각은 `SyncStamp`) | 없음 | `SyncedRow` 상속. PK(user_id, collection, item_key). 서버가 읽지 않고 전해 주기만 하는 값 (V27). `image_hash` = 그 값이 쓰는 그림 (V30) |
| DutyType | duty_types | X (〃) | 없음 | `SyncedRow` 상속. PK(user_id, type_id), `type_id` 는 대소문자 구분. 내용은 `DutyTypeDetail` (V28) |
| DutyDay | duty_days | X (〃) | 없음 | `SyncedRow` 상속. PK(user_id, duty_date) = 한 사람의 하루에 한 행. 내용은 `DutyDayDetail`. `roster_type_id` 는 병동 근무표가 넣어 준 근무이고, 지금 근무와 다르면 사람이 고친 날이다 (V32). `type_id` 에 외래키가 없다: 앱이 하루를 종류보다 먼저 보내거나 고치지 않은 기본 종류는 보내지 않는다 (V28) |
| JobApplication | job_applications | X (바꾼 시각은 `SyncStamp`) | isBehind(), follow() | `SyncedRow` 상속. PK(user_id, job_posting_id). 지원 일정 (V35). 내용은 `JobApplicationDetail`. 공고를 내려도 회원의 기록은 남아야 하므로 `job_posting_id` 에 외래키가 없다. `posting_*` = 공고에 적혀 있던 날짜, 서버만 쓴다. 규칙은 `duty-space.md` "지원 일정" |
| PrivateImage | private_images | X | 없음 | ManyToOne(User, `ON DELETE CASCADE`, PK 의 일부). PK(user_id, image_hash) = 내용의 SHA-256. webp 를 `MEDIUMBLOB` 으로 둔다 (V30). 저장은 `PrivateImageRepository.upsert` 만 쓴다. 어느 `sync_documents.image_hash` 도 가리키지 않으면 마지막으로 쓴 때(`last_used_at`)부터 7일 뒤에 지운다 |
| DutyLink | duty_links | X | 없음 | OneToOne(User, `ON DELETE CASCADE`, PK 공유). 앱 없이 내 근무를 보는 링크 (V31). 한 사람에 하나이고, 닫으면 행을 지워 옛 주소가 다시 열리지 않는다 |
| CalendarFeed | calendar_feeds | X | changeContent() | OneToOne(User, `ON DELETE CASCADE`, PK 공유). 캘린더 앱에 넣어 두는 구독 주소와 넣을 것 (V40). 한 사람에 하나이고, 닫으면 행을 지운다. 넣을 것(`content`)이 달라지면 주소도 바뀐다 |
| PublicProfile | public_profiles | X | 없음 | OneToOne(User, `ON DELETE CASCADE`, PK 공유). 친구와 병동 사람에게 보이는 이름 (V31). null 이면 닉네임. 사람과 사람 사이를 바꾸는 요청을 한 줄로 세우는 잠금이기도 하다 (`PeopleTransaction`) |
| Friendship | friendships | X (`created_at` 직접 지정) | 없음 | ManyToOne(User `user`, User `friend`, 둘 다 `ON DELETE CASCADE`). 친구 한 쌍이 두 행이다 (V31). `shares`(`DutySharing`) = `user` 가 `friend` 에게 보여 주는 것. 앱은 이 행의 id 로 친구를 가리킨다 |
| FriendGroup, FriendGroupMember | friend_groups, friend_group_members | X | 없음 | 친구 그룹과 거기 넣은 친구. 구성원은 `friendships` 를 가리키므로 친구를 끊으면 함께 지워진다. `gathering_id` 가 같으면 방에서 함께 친구가 된 모임이다 (외래키 없음, 처음 만난 방의 id) |
| FriendLink | friend_links | X (〃) | isOpen(), isInstant(), close(), openIn() | ManyToOne(User, `ON DELETE CASCADE`). 누르면 친구가 되는 링크·QR 과 쉬는 날만 보이는 링크. 종류마다 열려 있는 시간이 다르다 (`FriendLinkKind`) |
| FriendRequest | friend_requests | X | requestAgain(), cancel(), decline(), takeNotice() | ManyToOne(User `requester`, User `receiver`, 둘 다 `ON DELETE CASCADE`). 같은 사람에게 보낸 요청은 한 행이고 다시 쓴다. 거절은 보낸 사람에게 알리지 않는다 |
| FriendRoom, FriendRoomMember | friend_rooms, friend_room_members | X (〃) | close(), complete() | 번호 네 자리나 QR 로 모여 한꺼번에 친구가 되는 방. 10분 동안 열린다. 앱은 방에 있는 사람을 구성원 행의 id 로 가리킨다 |
| NearbyPerson, NearbyPress | nearby_people, nearby_presses | X | 없음 | 친구 추가 화면을 켜 둔 사람과 근처 사람을 누른 것. 화면을 닫으면 지운다. 위치는 없다 |
| UserBlock | user_blocks | X (〃) | 없음 | ManyToOne(User `user`, User `blocked`, 둘 다 `ON DELETE CASCADE`). 차단 |
| Meetup, MeetupGuest | meetups, meetup_guests | X | 없음 | 친구에게 그날 볼지 물어본 것이나 적어 둔 약속과, 부른 친구의 답. UNIQUE(user_id, meet_on). 부른 친구는 `friendships` 를 가리켜 친구를 끊으면 함께 지워진다. 날짜가 지나면 지운다 |
| UserReport | user_reports | X (〃) | handle() | ManyToOne(User? `reporter`, `ON DELETE SET NULL`), ManyToOne(User `reported`, `ON DELETE CASCADE`). 사람 신고. `reported_name` = 신고할 때 보인 이름 |
| Ward | wards | X (〃) | 없음 | 병동 (V32). `rules`(`WardRules`), `invite`(`WardInvite`). 같은 이름의 병동이 여럿일 수 있다 (`name_key` 열은 이제 쓰지 않는다). 병동을 바꾸는 요청은 이 행을 먼저 잠근다 (`WardTransaction`) |
| WardMember | ward_members | X (`joined_at` 직접 지정) | canUpload(), visibleFrom() | ManyToOne(Ward), ManyToOne(User) 둘 다 `ON DELETE CASCADE`. UNIQUE(user_id) = 한 사람은 한 병동. 앱은 이 행의 id 로 사람을 가리킨다. 병동을 맡은 사람은 `List<WardMember>.owner()` 로 찾는다 (맡은 사람이 탈퇴했으면 가장 먼저 들어온 사람) |
| WardPerson | ward_people | X | 없음 | ManyToOne(Ward, `ON DELETE CASCADE`), OneToOne(WardMember? `member`, `ON DELETE CASCADE`). 근무표에 적힌 사람. 가린 이름과 해시만 있다. 들어온 사람이 나가면 이 행과 근무표의 그 줄도 지워진다 |
| WardJoinRequest | ward_join_requests | X (`requested_at` 직접 지정) | isWaiting(), requestAgain(), decline(), expel(), takeNotice() | ManyToOne(Ward), ManyToOne(User) 둘 다 `ON DELETE CASCADE`. 거두거나 거절해도 남아 알림이 되풀이되지 않게 한다. `guarded` 면 확인 없이 들어오는 병동이어도 확인을 거친다 |
| WardRoster, WardRosterRow | ward_rosters, ward_roster_rows | X (`uploaded_at` 직접 지정) | typeOf(), dutyCount | 병동의 한 달 근무표와 사람마다의 줄. UNIQUE(ward_id, month_start). `types` 는 JSON, `duties` 는 1일부터의 종류 ID 를 쉼표로 이은 것이고, 들어오지 않은 사람의 줄에는 하루를 쉬는 휴가가 모두 `~leave` 로 적힌다 (`withoutReasons()`, `forgetReasons()`). ManyToOne(User? `uploader`, `ON DELETE SET NULL`) |
| WardOptOut | ward_opt_outs | O (`created_at` 직접 지정) | 없음 | 근무표에서 빼 달라고 한 사람 (V41). UNIQUE(ward_id, name_hash). ManyToOne(Ward, `ON DELETE CASCADE`). 이름 대신 `WardPerson.nameHash` 와 같은 값만 둔다 |
| WardRosterFill | ward_roster_fills | X | 없음 | 회원의 한 달 달력을 병동 근무표에 맞춰야 한다는 표시. PK(user_id, month_start). 다시 남길 때마다 request_count 가 오르고, 맞추면 지운다 (`WardRosterFiller`) |
| DiaryVault | diary_vaults | O (created, updated) | nextRevision(), changeKeys() | OneToOne(User, `ON DELETE CASCADE`, PK 공유). "다른 기기에서도 보기" 를 켠 회원에게 하나 있는 잠근 일지. `vault_id` = 앱이 켤 때 만든 값, `password_*`·`recovery_*` = 비밀번호와 복구 코드로 감싼 열쇠. 쓰는 트랜잭션은 이 행을 가장 먼저 잠근다 (`DiaryVaultAccess`). 끄면 장·사진과 함께 지운다. 규칙은 `rules/duty-space.md` "잠근 일지" |
| DiaryEntry | diary_entries | X (`saved_at` 직접 지정) | has(), rewrite(). 앱이 키를 정하므로 `Persistable`(isNew) | ManyToOne(User, `ON DELETE CASCADE`, PK 의 일부). PK(user_id, entry_id), `entry_id` 는 앱이 일지 열쇠로 만든 값이고 대소문자를 구분한다. `body` = 폰이 잠근 글. 서버는 풀 수 없고, 날짜나 역할을 담는 칸도 만들지 않는다. `version` = 이 장을 몇 번째 고친 것인지. 보낸 기기가 본 것과 다르면 덮어쓰지 않는다. 지운 장도 행을 남긴다 |
| DiaryPhoto | diary_photos | X | 없음 | ManyToOne(User, `ON DELETE CASCADE`, PK 의 일부). PK(user_id, photo_hash) = 암호문의 SHA-256. 저장은 `DiaryPhotoRepository.upsert` 만 쓴다. 어느 `diary_entries.photo_hash` 도 가리키지 않으면 마지막으로 쓴 때(`last_used_at`)부터 7일 뒤에 지운다 |
| Holiday | holidays | X | 없음 | 없음. PK = 날짜. V29 에 2025~2027년이 들어 있다 |
| Host | hosts | **X (미구현)** | 없음 | OneToMany(EventHost). 행사 삭제·주최 교체 뒤 남은 행사와 구독이 없으면 삭제된다 (`HostService.deleteHostsWithoutEvents`) |
| View | views | **X (미구현)** | 없음 | OneToOne(Event) |
| Bookmark | bookmarks | O (created, updated) | 없음 | ManyToOne(User, Event) |
| Alarm | alarms | O (created만) | 대상(event, jobPosting, volunteerProgram)은 많아야 하나, 대상이 없으면 `title` 필수 in init. 한 사용자에게 같은 대상의 같은 종류 알람은 한 행이다. `raiseAgain(now, title, body)` = 같은 대상의 일이 다시 일어났을 때(마감이 더 가까워짐, 공고가 또 바뀜, 마감한 봉사가 다시 열림) 그 행을 이번 글로 바꿔 알림함 맨 위·안 읽음으로. 채용 알람은 `event_id` 가 NULL 이라 유니크 키가 겹침을 막지 못하므로 만드는 쪽이 먼저 조회해 거른다. `title`(100)·`body`(300)·`link`(200)(V26, NULL 허용) = 알림함에 그대로 보여 줄 글과 눌렀을 때 열 곳. 새로 더하는 종류는 `title` 을 꼭 채우고, 예전부터 있던 종류는 비어 있을 수 있다. 구독 알람은 `subscription_label`(VARCHAR 100, 키워드·주최명·회사명·행사 유형명·봉사 기관명·지역)에 알림을 울린 구독 대상을 남긴다. `push_pending`(BIT NOT NULL, 기본 0) = 조용한 시간이라 아침으로 미룬 푸시, 보내면 지운다. `idx_alarms_push_pending` = 아침 푸시 조회. `uk_alarms_user_volunteer_type`(user_id, volunteer_program_id, type) = 봉사 알람 중복 방지, `volunteer_program_id` 는 `ON DELETE CASCADE` | ManyToOne(User), ManyToOne(Event?), ManyToOne(JobPosting?), ManyToOne(VolunteerProgram?) |
| DeadlineAlarmSettings | deadline_alarm_settings | X (`updated_at` 직접 지정) | toPreference() | 마감 알림을 언제 받을지: 며칠 전(7·3·1·0일), 시각(9·12·20), 접수 시작, 공고 변경 (V26). PK = `user_id` 인 OneToOne(User, `@MapsId`, `ON DELETE CASCADE`)이라 `Persistable`. 저장한 적 없는 사용자는 행이 없고 `DeadlineAlarmPreference.DEFAULT` 를 쓴다. 저장은 한 문장 upsert(`DeadlineAlarmSettingsRepository.upsert`): 스위치를 누를 때마다 저장해 요청이 겹친다. 규칙은 api-conventions "마감 알림" |
| DeadlineAlarmRun | deadline_alarm_runs | X | 없음 | 다 보낸 마감 알림 회차 (V26). PK = `slot_at`(그날 9·12·20시)이라 `Persistable`. 행이 없는 회차는 그날 안에 다시 한다. 30일이 지나면 지운다 |
| PlusSubscription | plus_subscriptions | X (`created_at`·`checked_at` 직접 지정) | isUsable(), take(), failCheck(), moveTo(), give(), end() | 듀잇 플러스 구독 하나 (V36). ManyToOne(User, `ON DELETE CASCADE`). `uk_plus_subscriptions_purchase`(store, purchase_key) = 구독 하나는 한 회원에게만. 지금 쓰는지는 `plus_until` 만 본다. `idx_plus_subscriptions_next_check` = 스토어에 다시 물을 것. 고칠 때는 `findForUpdate`. 규칙은 `plus.md` |
| WakePhone | wake_phones | X (`confirmed_at` 직접 지정) | confirm(), missAnswer(), forgetSilence(), remindUnconfirmed() | 회원의 알람을 울리는 폰 (V39). OneToOne(User, `@MapsId`, `ON DELETE CASCADE`), ManyToOne(LoginDevice, `ON DELETE CASCADE`). `session_no` 가 기기의 것과 다르면 그 폰은 로그아웃한 것이라 없는 것으로 본다. `confirmed_revision` = 폰이 받은 `sync_states` 의 번호. 알람을 바꾸는 트랜잭션은 이 행을 가장 먼저 잠근다. 규칙은 `wake.md` |
| WakeAlarm | wake_alarms | X | moveTo(), answer(), check() | 폰이 맡긴 알람 하나 (V39). ManyToOne(WakePhone, `user_id`, `ON DELETE CASCADE`). UNIQUE(user_id, duty_date, kind). 앞으로 울릴 시각으로 옮기면 새 알람이라 답한 것도 지우고, 이미 지난 시각이면 시각만 고친다. `alerted_helper_id` 는 외래키가 아니다. 울린 다음 날 지운다 |
| WakeHelper | wake_helpers | X (`requested_at` 직접 지정) | choose(), release(), accept(), forgetAcceptance(), decline(), takeNotice() | 알람에 답이 없으면 깨워 달라는 부탁 (V39). ManyToOne(User `user_id`, `ON DELETE CASCADE`), ManyToOne(User? `helper_id`, `ON DELETE SET NULL`: 깨워 주기로 한 사람이 탈퇴하면 저녁에 알린 뒤에 지운다). UNIQUE(user_id, helper_id). `released_at` 이 빈 것(`chosen`)은 한 사람에 하나이고, `accepted_at` 이 있어야 알린다. 그만둔 부탁은 지운다. 거절은 `declined_at` 에만 남는다. `PeopleTransaction` 안에서만 바꾼다 |
| Subscription | subscriptions | O (created만) | type 별 invariant in init. 봉사 구독(`VOLUNTEER_*`)만 `eligibility`(ALL·NURSING_STUDENT·NURSE) 필수, 다른 구독은 null. `sigungu` 는 `VOLUNTEER_REGION` 만. `legacyMatch`(V20, 기본 true): 옛 앱 방식의 유형 구독이라 대체 유형이 이 유형인 새 유형의 행사에도 울린다. `eventTypeCode` 로 만든 구독은 false | ManyToOne(User), ManyToOne(Host?), ManyToOne(Company?), ManyToOne(VolunteerOrganization?, `ON DELETE CASCADE`). `region`(WorkRegion)·`sigungu` = 봉사 지역 구독 |
| Admin | admins | O (created, updated) | 없음 | OneToOne(User) |
| BannedIp | banned_ips | O (created만) | ban(), unban(), recordFailure() | 없음 |
| AdminLoginChallenge | admin_login_challenges | O (created만) | isUsable(), matches(), recordFailure(), markVerified() | ManyToOne(Admin, `ON DELETE CASCADE`). 인증 코드 확인을 기다리는 관리자 로그인. `token_hash`(UNIQUE, 확인 토큰 SHA-256)·`code_hash`(확인 토큰을 키로 한 HMAC)만 두고 원문은 두지 않는다. `failed_attempts` 5번이면 못 쓴다. `idx_admin_login_challenges_admin_created` = 관리자별 요청 수 제한 |
| AdminTrustedDevice | admin_trusted_devices | O (created만) | trusts() | ManyToOne(Admin, `ON DELETE CASCADE`). 인증 코드를 확인한 브라우저. `token_hash`(UNIQUE, 기기 토큰 SHA-256)만 둔다. `expires_at` 은 확인 시점 + 30일로 고정 |
| AdminLoginFailure | admin_login_failures | X (`created_at` 직접 지정) | 없음 | ManyToOne(Admin, `ON DELETE CASCADE`). 관리자 비밀번호 실패 한 번 = 한 행 (`ip_address` = 그 요청의 접속 주소). `idx_admin_login_failures_admin_created` = 관리자별 최근 1시간 실패 수 (V17, 2026-12-20). 지우는 작업은 없다 |
| LocationUsageLog | location_usage_logs | X (`used_at` 직접 지정) | 없음 | ManyToOne(User), `@OnDelete(CASCADE)` — 회원 삭제 시 DB 가 함께 지운다 |
| VolunteerOrganization | volunteer_organizations | O (created, updated) | locate() | 봉사 기관(카드의 기관). `organization_key`(UNIQUE) = 법인 접두어·대학교 표기를 맞춘 이름 키(`VolunteerText.organizationKey`). 앞 괄호("(사)")는 지우고 뒤 괄호(지점·시설 이름, "다함께돌봄센터(범어)")는 남긴다. `open_program_count`·`program_count` 는 `VolunteerOrganizationRepository.refreshCounts` 일괄 UPDATE 로만 바꾼다 (`@DynamicUpdate` 라 엔티티 저장이 덮어쓰지 않는다) |
| VolunteerProgram | volunteer_programs | O (created, updated) | refresh(facts), hide(), overrideCategory(), attachEvent()/detachEvent(), markAlerted() | 피드 카드 = 같은 봉사의 공고(회차·출처) + DU-IT 행사. 값은 모두 `VolunteerProgramAggregator` 가 공고에서 계산한 사본(피드 조회가 조인 없이 한 테이블). ManyToOne(VolunteerOrganization), OneToOne(Event?, `event_id` UNIQUE, `ON DELETE SET NULL`). `listed` = 숨김 아님 ∧ 모집 중·예정 ∧ 청소년 전용 아님. `recruit_end_date` 는 모르면 9999-12-31(정렬용). `weekdays`(7자리 0/1, 월~일)·`time_slots`(3자리, 오전·오후·저녁)는 아는 회차만 합친다 |
| VolunteerPosting | volunteer_postings | O (created, updated) | applyListing(), rekey(), applyDetail(), classify(), close(), refreshStatus(), locate(), scheduleDetail()/failDetail(), moveTo() | 출처 공고 한 건 (1365 프로그램, VMS 모집글). `uk_volunteer_postings_source`(source, source_id). 목록 값 해시(`list_hash`)가 같으면 건너뛰되, 키 규칙이 바뀌어 `series_key`·`title_key` 가 달라졌으면 키만 고친다(`rekey()`). `series_key` = 출처·기관·회차 표현을 지운 제목(같은 봉사의 회차), `title_key` = 출처 간 중복 찾기, `content_key` = AI 정리 재사용 키(본문 SHA-256). 담당자 이름·이메일은 저장하지 않고 본문 이메일은 `[이메일]` 로 가린다 |
| VolunteerCenter | volunteer_centers | O (created, updated) | update() | VMS 기관(센터) 목록. 주소로 VMS 공고의 시군구를, 종류로 보건의료 기관을 안다. 연락처는 기관 대표 번호만 |
| VolunteerEnrichment | volunteer_enrichments | O (created, updated) | replace() | AI 정리(요약·자격 판단). `content_key` UNIQUE 하나에 하나 — 같은 본문의 회차가 결과를 나눠 쓴다. 서버는 AI 를 부르지 않고 서퍼 워커가 넣는다 |
| VolunteerBookmark | volunteer_bookmarks | O (created만) | 없음 | ManyToOne(User, VolunteerProgram, 둘 다 `ON DELETE CASCADE`). UNIQUE(user_id, program_id) |
| VolunteerSyncState | volunteer_sync_states | X | start()/succeed()/fail(), isDue(), lastRunFailed | 수집 작업(`VolunteerSyncTask`)별 마지막 실행. PK = task. 성공은 "출처를 빠짐없이 읽었다" 는 뜻(알림 기준선·VMS 모집완료 이력 범위가 쓴다). 실패하면 30분 뒤(주기가 더 짧으면 주기대로) 다시 |
| SchedulerLease | scheduler_leases | X | 없음 | 여러 서버 중 한 곳만 도는 작업의 DB 임대 (`SchedulerLeaseService`). 잡고 놓기는 각각 짧은 트랜잭션 |
| ExternalApiDailyUsage | external_api_daily_usages | X | 없음 | 외부 API 일일 호출 수 (`ExternalApiQuota`). UNIQUE(api, usage_date), 한도 초과 응답이면 `blocked_until` |
| AssistantThread | assistant_threads | O (created, updated) | 없음 (요약 접기·잠금은 저장소 조건부 UPDATE) | AI 비서 대화 (사용자당 한 행, `uk_assistant_threads_user`). ManyToOne(User, `ON DELETE CASCADE`). `summary`·`summary_through_turn_id` = 요약에 접힌 대화, `active_run_token`·`active_run_started_at` = 사용자당 한 차례 잠금 (90초 동안 늦추지 않으면 버려진 잠금). `duty_access`(V38) = 근무표를 읽어도 된다고 했다. 자세한 규칙은 `rules/assistant.md` |
| AssistantTurn | assistant_turns | O (created만, `completed_at`) | finish(), reopen(), settle(), rate() | 질문 하나와 그 응답. ManyToOne(User, `ON DELETE CASCADE`). `uk_assistant_turns_user_client_message`(user_id, client_message_id) = 재전송 멱등. `messages_json` = 다음 프롬프트에 다시 넣을 모델 형식 메시지(생각 포함, 클라이언트에 주지 않음), `parts_json` = 화면 조각(글·위젯·확인·안내). 사용량(`prompt_tokens`·`cost_micros` 등)을 차례마다 남긴다. `widget_note`(V22) = 질문 앞에 붙인 `[위젯 입력]` (지난 차례를 같은 글로 다시 만든다). `error_code = WAITING` = 사용자에게 먼저 묻고 멈춘 차례, 이어서 답하면 사용량을 더한다. `reads_duties`(V38) = 근무표를 보고 답한 차례: `messages_json` 에는 근무표를 보기 전까지만 있고, 요약·대화 검색에서 뺀다. 대화를 지우면 줄째로 지운다 |
| AssistantWidgetInput | assistant_widget_inputs | O (created만, `updated_at` 직접 지정) | replace() | 사용자가 답 위젯 하나에 넣은 값(퀴즈 답·입력칸). ManyToOne(User, AssistantTurn, 둘 다 `ON DELETE CASCADE`). `uk_assistant_widget_inputs_turn_widget`(turn_id, widget_id). `revision` 은 값이 바뀔 때마다 +1 (고칠 때 행 잠금 `findForUpdate`), `reported_revision` = 비서에게 알린 revision (V22, 2026-12-22) |
| AssistantMemory | assistant_memories | O (created, updated) | revise() | 비서가 기억하는 사실 한 줄 (사용자당 40개, 300자). ManyToOne(User, `ON DELETE CASCADE`). `category`(PROFILE·PREFERENCE·GOAL·SITUATION·INSTRUCTION), `source`(USER·AGENT·COMPACTION) |
| AssistantDailyUsage | assistant_daily_usages | X | 없음 | 사용자별 하루(한국 날짜) 질문 수·비용. UNIQUE(user_id, usage_date). 질문 전에 조건부 UPDATE 로 한 건 예약, 보여 준 것 없이 실패하면 돌려준다. `uncounted_count`(V37) = 답을 주지 못해 뺀 질문 수 |
| AssistantDailyBudget | assistant_daily_budgets | X | 없음 | 서비스 전체 하루 비용 (PK = usage_date). 하루·한 달 상한을 넘으면 질문을 받지 않는다. `plus_cost_micros`(V37) = 그 가운데 듀잇 플러스가 쓴 비용, 상한에는 세지 않는다 |
| AssistantAction | assistant_actions | O (created만, `completed_at`) | isExpired() | 위젯·확인 버튼이 서버에서 할 일 (북마크·구독·근무표 읽기). PK = 추측할 수 없는 임의 ID(24자). ManyToOne(User, `ON DELETE CASCADE`). PENDING → DONE/FAILED 한 번만 (`completePending` 조건부 UPDATE). 14일 뒤 만료, 만료 하루 뒤 스케줄러가 지운다 |
| AssistantControl | assistant_controls | O (`updated_at`) | 없음 | 운영 스위치 한 행(`name = 'global'`, V21 이 넣는다). `paused`·`pause_message` = 관리자 중지, `provider_blocked_until` = 공급자 예산 초과·잔액 부족으로 잠시 쉼 |

### JobPosting (채용공고)

| 엔티티 | 테이블 | 감사 필드 | 도메인 로직 | 관계 |
|--------|-------|----------|------------|------|
| JobPosting | job_postings | O (created, updated) | updateWork24Detail(), changeCompany(), changeTraits() | OneToMany(JobBookmark), ManyToOne(JobCompany). `source_type` = 수집 출처, `duplicate_of_id` = 겹치는 우선 출처 공고 ID (FK 없음), `duplicate_hint_ids` = 수집 출처가 같은 공고라고 알려 준 우선 출처 공고 ID (쉼표 구분, `LongSetConverter`). `facility_type`·`career_bits`·`shift_bits` = 공고 글에서 읽어 낸 특징(V23, NULL = 아직 읽지 않음). `application_start_on` = 접수를 시작하는 날(V26, 모르면 NULL) |
| JobCompany | job_companies | O (created, updated) | 없음 | OneToMany(JobPosting) |
| JobBookmark | job_bookmarks | O (created만) | 없음 | ManyToOne(User, JobPosting) |
| AddressLocation | address_locations | O (created, updated) | resolve(), markNotFound(), markFailed() | 없음. 정규화한 근무지 주소 하나당 한 행, UNIQUE(address) |
| JobPostingLocation | job_posting_locations | X (`updated_at` 은 매핑 시각) | remap() | `job_posting_id` 가 PK (JobPosting 과 연관관계 없이 ID 로만 참조, FK ON DELETE CASCADE), ManyToOne(AddressLocation) |

### Job Enum 목록

| Enum | 값 | 사용처 |
|------|---|-------|
| SourceType | WORK24, ALIO, HOSPITAL | JobPosting.sourceType, JobSyncState.sourceType — 선언 순서가 동기화 순서이자 중복 공고 우선순위 (고용24 > 잡알리오 > 병원 채용 페이지) |
| CloseType | FIXED, ON_HIRE, ONGOING | JobPosting.closeType |
| EmploymentType | FULL_TIME, CONTRACT, INTERN, PART_TIME, DISPATCH, ETC | JobPosting.employmentType |
| SalaryType | ANNUAL, MONTHLY, HOURLY, DAILY | JobPosting.salaryType |
| WorkRegion | SEOUL, BUSAN, ... (17개 광역자치단체) + ETC | JobPosting.workRegion |
| EducationLevel | NONE, HIGH_SCHOOL, ASSOCIATE, BACHELOR, MASTER, DOCTOR | JobPosting.educationLevel |
| FacilityType | HOSPITAL, CARE_HOSPITAL, CARE_FACILITY, OTHER | JobPosting.facilityType |
| JobCareer | GRADUATE, ENTRY, ONE_TO_THREE, THREE_TO_FIVE, FIVE_TO_TEN, TEN_PLUS | JobPosting.careerBits 의 비트 (선언 순서가 비트 번호라 순서를 바꾸지 않는다) |
| JobShiftTime | DAY, EVENING, NIGHT | JobPosting.shiftBits (고른 근무의 묶음마다 비트 하나, D=1·E=2·N=4 의 합이 비트 번호) |
| AddressLocationStatus | PENDING, RESOLVED, NOT_FOUND, FAILED | AddressLocation.status |

### JobPosting 상세 저장 규칙

- 고용24 상세 응답의 `corpInfo`는 `JobCompany` 엔티티로 분리하고, `JobPosting.company` `ManyToOne` 연관관계로 연결한다.
- `JobCompany`는 목록 응답의 `busino`(사업자등록번호)를 `businessNumber`로 저장하고, 같은 사업자번호를 가진 공고들은 같은 회사를 공유하게 관리한다.
- 고용24 상세 응답의 `wantedInfo` / `empchargeInfo`는 별도 embedded 객체로 감싸지 않고 `JobPosting` 필드에 평탄화한다.
- `JobPosting`은 `title`, `companyName`, `jobCategory` 같은 별도 정규화 필드를 기본 구조로 두지 않고, 고용24 상세 응답 필드(`wantedTitle`, `jobsNm`, `salTpNm`, `workRegion` 등)를 직접 저장한다.
- 목록 정렬에 필요한 `postedAt`, `expiresAt`, `salaryMin`을 서비스 메타데이터로 정규화해 저장한다. 원문 표시는 각각 고용24 `regDt`, `receiptCloseDt`, `salTpNm`을 사용한다.
- `salaryMin`은 서로 다른 지급 주기를 비교할 수 있도록 연간 추정액으로 저장한다. 월급×12, 시급×2,508, 일급×261을 적용한다.
- 식별자는 `wantedAuthNo`(unique) 하나로 관리한다. 고용24는 구인인증번호, 잡알리오는 `ALIO-{채용공시일련번호}`, 병원 채용 페이지는 `HOSP-{듀잇 서퍼 공고 ID, 16진수 24자리}`. 출처는 `sourceType` 으로 구분하고 별도 `externalId` 컬럼은 두지 않는다.
- 서비스 메타데이터로는 `wantedAuthNo`, `sourceType`, `isActive`, 정렬용 `postedAt`/`expiresAt`/`salaryMin`, `postedAtEstimated`, `duplicateOfId`, `duplicateHintIds`, 감사 필드를 유지한다.
- 고용24 목록의 전체 `wantedAuthNo` 집합을 active snapshot으로 사용한다. 목록 total, 수집 건수, 고유 ID 수가 모두 일치한 완전한 비어 있지 않은 snapshot에서만 누락된 활성 공고를 비활성화한다.
- 목록/total 누락, 페이지별 total 변경, 중복·빈 ID, 페이지 제한, 빈 snapshot 중 하나라도 있으면 비활성화를 건너뛴다. 상세 조회 실패는 해당 공고의 active ID를 제거하지 않는다. 상세 조회에 성공해 간호사 대상이 아닌 것으로 확정된 ID와, 공고 화면이 비공개·마감으로 확인된 ID만 제거한다.
- 고용24 공고 화면 확인(`Work24NoticePage`): 목록·상세 API 는 회사가 비공개로 돌린 공고도 계속 준다. 화면(`/wk/a/b/1500/empDetailAuthView.do`)은 이때 공고 대신 안내문("비공개로 설정된 정보입니다." 등 세 가지)만 주므로 앞 4KB 만 읽어 확인한다. 처음 보는 공고는 바로, 열려 있던 공고는 하루에 한 번 본다. 비공개 공고는 삭제하지 않고 비활성으로 둔다 (북마크가 남고, 다시 공개되면 다음 동기화에서 활성으로 돌아온다). 화면을 읽지 못했거나 20건·30%를 넘는 공고가 한꺼번에 비공개로 보이면 내리지 않는다.
- 고용24 공고의 간호사 대상 판정은 직종코드에 두 가지를 더 본다. 회사 업종(`indTpCdNm`)이 `수의업`이면 제외한다. 자격면허(`certificate`)와 직무내용(`jobCont`)이 모두 간호조무사만 적고 간호사를 한 번도 적지 않았으면 제외한다. 한쪽만 그러면 회사가 항목을 잘못 고른 간호사 공고일 수 있어 둔다.
- 고용24 `dtlRecrContUrl` 은 상세 API 의 값(모집 내용 글자만 나오는 `/wk/a/b/1570/empDetailView.do`) 대신 지원할 수 있는 공고 화면 주소로 저장한다. 주소는 구인인증번호로만 만들어 동기화마다 같다 (`updatedAt` 이 사이트맵의 수정일이다).
- 고용24 는 글에 든 `<`, `>`, `&` 를 두 번 이스케이프해 보낸다. XML 을 읽은 뒤 모든 문자열을 한 번 더 푼다.
- 완전한 snapshot이라도 동기화 전 DB 활성 공고 중 snapshot에 실제로 누락된 수가 50%를 초과하면 upstream 장애나 필터 이상으로 간주해 비활성화를 건너뛰고 오류 알림을 보낸다. snapshot 크기가 비슷해도 ID 교집합이 낮은 교체형 이상 응답을 같은 기준으로 차단한다.
- snapshot 정합화(누락 공고 비활성화, 50% 급감 차단)는 출처별로 한다. 개수 세기와 일괄 비활성화 모두 `sourceType` 조건을 건다. 한 출처의 snapshot 은 다른 출처 공고를 건드리지 않는다.
- 오래된 동기화가 나중에 끝나더라도 새 동기화 결과를 비활성화하지 않도록, snapshot 시작 시각 이후 갱신된 공고는 누락 공고 일괄 갱신에서 제외한다.
- 이름이 축약된 고용24 필드는 엔티티 필드 위에 주석으로 의미를 남긴다. 예: `mltsvcExcHope`, `staAreaRegionCd`, `walkDistCd`
- `job_postings`처럼 DB Structure 화면에서 바로 의미를 확인해야 하는 테이블은 Hibernate `@Comment`를 함께 선언해 컬럼 comment가 실제 DB에 보이도록 유지한다.
- 잡알리오 공고도 같은 필드에 저장한다: `wantedTitle`←공고제목, `jobsNm`="간호사", `receiptCloseDt`/`expiresAt`←공고종료일, `postedAt`←공고시작일, `empTpNm`·`eduNm`·`workRegion`←이름 목록(", " 구분), `empTpCd`·`regionCd`←잡알리오 코드 목록("," 구분, R10xx·R30xx), `collectPsncnt`←채용인원, `enterTpNm`←채용구분, `certificate`←신청자격, `pfCond`←우대조건, `etcPfCond`←우대내용, `selMthd`←전형절차, `dtlRecrContUrl`←잡알리오 공고 페이지. `jobsCd`·급여 필드는 비운다. 회사는 기관명으로 찾고 사업자번호는 없다.
- 병원 채용 페이지 공고(듀잇 서퍼가 병원 사이트에서 읽고 검토해 넘겨준 공고)도 같은 필드에 저장한다: `wantedTitle`←제목, `jobsNm`="간호사", `relJobsNm`←간호 직무 목록, `receiptCloseDt`←접수 마감일(`yyyyMMdd`) 또는 "채용시까지"·"상시채용"(마감을 모르면 null), `expiresAt`←접수 마감일, `applicationStartOn`←접수 시작일(마감일보다 늦으면 잘못 적힌 날로 보고 비운다. 고용24·잡알리오는 접수 시작일을 주지 않아 늘 비어 있다), `postedAt`←게시일(없으면 접수 시작일, 그것도 없으면 서퍼가 처음 본 날. 처음 본 날보다 늦지 않게 자른다), `postedAtEstimated`←게시일도 접수 시작일도 없어 처음 본 날을 넣었으면 true (다른 출처는 늘 false), `empTpNm`←고용형태 이름 목록(정규직·계약직·시간제·인턴·임시직·파견직·기타, ", " 구분), `enterTpNm`←신입·경력·무관, `workRegion`←병원 주소(병원과 다른 곳에서 일하는 공고는 서퍼가 준 `workplace` 의 주소, 주소가 없으면 "시도 이름"), `regionCd`←시도 코드 2자리(11 서울 … 50 제주, 강원 51·전북 52 도 그대로. `workplace` 가 있으면 그곳의 시도), `jobCont`←"근무지: …" + 업무, `collectPsncnt`·`salTpNm`(급여 원문)·`certificate`·`pfCond`·`selMthd`·`rcptMthd`·`submitDoc`·`workdayWorkhrCont`←서퍼 상세, `dtlRecrContUrl`←병원 공고 주소. `jobsCd`·`empTpCd`·숫자 급여는 비운다. `isActive` 는 서퍼의 `visibleUntil`(마감일. 상시채용은 서퍼가 마지막으로 본 날 + 14일, 그 밖에 마감일이 없으면 접수 시작일(없으면 게시일, 그것도 없으면 처음 본 날) + 45일)이 오늘 이후인지로 정한다. 서퍼 목록에서 빠진 공고는 완전한 snapshot(`complete`)일 때 출처별 정합화로 비활성화된다. 서퍼가 게시 중단(`withdrawn`)으로 알린 공고는 알람·북마크와 함께 삭제된다. 회사는 병원 이름(심평원 요양기관명)·주소·홈페이지로 찾고 사업자번호는 없다.
- `duplicateOfId`: 앞선(우선) 출처에 같은 공고가 있는 활성 공고에 그 공고 ID 를 둔다. 출처마다 앞선 출처 전부와 비교하고, 겹친 공고가 다시 더 앞선 출처와 겹치면 맨 앞 공고를 가리킨다 (병원 → 잡알리오 → 고용24 이면 고용24 공고 ID). 동기화마다 다시 판정해 우선 출처 공고가 내려가면 지운다. 갱신은 JPQL 일괄 update 로 하고 `updatedAt` 은 건드리지 않는다 (누락 공고 비활성화의 동시성 기준).
- `facilityType`·`careerBits`·`shiftBits`: 필터가 SQL 로 거를 수 있게 공고 글에서 읽어 저장한 특징. 읽는 규칙은 `domain.job.reading.JobTraitReader` 이고 앱(duty-it)의 `facility_type`·`job_newcomers`·`job_requirements`·`job_work_hours`·`job_roster` 를 그대로 옮겼다. 앱은 같은 규칙으로 카드와 상세의 말을 만드므로, 한쪽만 고치면 화면과 필터 결과가 어긋난다
  - 공고를 반영할 때(`JobSyncWriter.upsertAll`) 계산하고, 동기화를 시작할 때마다 진행 중인 공고를 모두 다시 읽어 달라진 것만 고친다(`refreshTraits`). 규칙을 고쳐 배포했을 때, 날짜가 바뀌어 지난 졸업 연도가 되었을 때(1월 1일·3월 1일), 회사 정보가 바뀌었을 때를 이것으로 맞춘다. `updated_at` 은 건드리지 않는다
  - 앱과 같은지는 `src/test/resources/job/job-traits.jsonl`(앱 규칙 테스트의 글과 앱 코드가 읽은 답)로 본다. 규칙을 고칠 때 앱에서 답을 다시 뽑는다
  - 앱의 정규식(JavaScript 문법)은 `appRegex` 가 같은 뜻의 Java 패턴으로 바꾼다. `\s`·`$`·`^`·`.` 의 뜻이 달라 `Regex` 로 바로 옮기지 않는다. 묶음의 반복 `(…)+` 는 글이 길면 스택이 넘치므로, 되돌아가지 않아도 결과가 같은 곳은 `(…)++` 로 적는다
- 바뀐 공고: 공고를 반영하면서 덮어쓰기 전의 값과 견준다(`JobPostingChangeDetector`). 진행 중인 채로 남은 공고의 마감이나 지원 자격이 바뀌었으면 북마크한 사람에게 알린다 (api-conventions "마감 알림")
  - 마감: 정해진 날이 다른 날로, 또는 채용시까지와 정해진 날 사이에서 바뀐 것만. 마감을 모르던 공고에 날짜가 생기거나 없어진 것, 상시와 오간 것, 이미 지난 날로 바뀐 것은 넣지 않는다
  - 지원 자격: 받는 경력, `eduNm`, `certificate`(병원 공고는 간추린 글이라 말이 달라질 수 있어 견주지 않는다). 공백·문장부호·대소문자를 빼고 견주고, 한쪽이 비어 있으면 바뀐 것으로 보지 않는다
  - 받는 경력은 저장된 `careerBits` 가 아니라 앞뒤 글을 지금 규칙으로 함께 읽어 견준다. 그러지 않으면 읽는 규칙을 고친 배포가 공고 변경으로 보인다. 읽는 칸은 `JobTraitReader.CAREER_TEXTS` 이고, 규칙이 새 칸을 보게 되면 여기에도 더한다
  - 한 출처에서 20건 넘게, 그리고 견준 공고의 30% 넘게 바뀌었으면 수집한 글의 모양이 달라진 것으로 보고 알리지 않는다 (경고 로그)
  - `JobSyncWriter.write` 는 그 출처의 `job_sync_states` 행을 먼저 잠근다. 배포 중 두 서버가 함께 동기화해도 뒤의 서버는 앞의 반영이 끝난 값과 견주므로 같은 변경을 두 번 알리지 않는다
- `duplicateHintIds`: 서퍼가 듀잇 서버 공고 목록과 대조해 같은 공고라고 알려 준 우선 출처 공고 ID (최대 20개, 동기화마다 덮어씀). 힌트 공고가 우선 출처의 활성 간호 공고이고 기간(마감일 차이 7일 이내, 마감일이 없으면 등록일 차이 30일 이내)과 시도가 맞을 때만 따르고, 아니면 규칙 판정(`JobPostingDuplicateMatcher`: 같은 마감일·회사명·제목 유사도·시도)으로 넘어간다. 힌트가 틀려도 엉뚱한 공고를 숨기지 않게 하기 위해서다.
- 동기화 반영 시 공고는 `wantedAuthNo IN`(첨부 목록 EntityGraph + 키워드 목록 fetch join 한 번), 회사는 사업자번호·회사명 `IN` 으로 묶어서 조회한다 (1,000개 단위). 바뀐 것 없는 재동기화의 SQL 수는 공고 수와 상관없다 (`JobSyncQueryCountIntegrationTest`). 사업자번호가 있는 공고는 사업자번호가 없는 동명 회사만 이어 받는다. 사업자번호가 다른 동명 회사를 가져가지 않는다.
- 이름이 같은 병원이 지역마다 있다 (예: 중앙병원). 주소를 아는 프로필은 같은 시도(`Province`, 광주·전남은 한 묶음)이거나 주소를 모르는 동명 회사에만 잇고, 없으면 새 회사를 만든다. 사업자번호 없이 이름으로 이은 프로필(잡알리오·병원)은 사업자번호로 확인된 회사 정보를 덮지 않고 빈 칸만 채운다.
- `corpAttachList`·`keywordList` 는 내용이 바뀐 경우에만 교체한다. 같은 값으로 clear/addAll 하면 Hibernate 가 컬렉션 행을 지우고 다시 넣는다.
- 배열 구조는 문자열 컬렉션으로 저장한다.
  - `corpAttachList.attachFileUrl` → `JobPosting.corpAttachList`
  - `keywordList.srchKeywordNm` → `JobPosting.keywordList`
- `wantedAuthNo` 고유성은 `@Column(unique = true)`로 선언하고, 테이블 재생성 시 스키마에 바로 반영되게 유지한다.
- 회사 정보 전달용 `JobCompanySnapshot` 같은 중간 객체는 두지 않고, `JobCompany` 엔티티를 직접 조회/연결한다.

### 채용공고 근무지 좌표 저장 규칙

- 근무지 좌표는 행정안전부 주소기반산업지원서비스(도로명주소 검색 API → 좌표제공 API)로 얻는다. 보안각서에 따라 **국외 반출과 인터넷·모바일 표시가 금지**된 자료다. 서버 안에서 거리 계산에만 쓰고 API 응답·로그·외부 서비스(Discord 등)·테스트 픽스처에 좌표를 넣지 않는다. 좌표를 담는 타입(`UtmkPoint`, `GeocodeResult.Found`, `JusoCoordinate`)은 `toString()` 에서 값을 가린다
- 좌표는 UTM-K(EPSG:5179, 미터)를 정수로 반올림해 `address_locations.utmk_x/utmk_y` 에 둔다. 거리 제곱이 정수라 MySQL·H2·Kotlin 의 `floor(sqrt(d²) / 100)` 결과가 같고, 그래서 DB 정렬과 애플리케이션이 만드는 커서가 어긋나지 않는다 (`JobPostingLocationMySqlTest` 가 경계 값까지 확인)
- `JobPosting` 엔티티에는 위치 필드를 두지 않는다. `job_posting_locations` 가 공고 → 주소를 잇고, 공고의 `updated_at` 이 매핑 시각보다 늦으면 다시 매핑한다. 같은 주소의 공고가 여러 개여도 API 는 주소당 한 번만 부른다
- 주소 원문은 `WorkAddressNormalizer` 로 "도로명 + 건물번호" 까지만 남겨 검색한다. 검색 결과는 건물번호(본번·부번)가 같은 것만 받는다
- 상태: `PENDING` → `RESOLVED`(좌표 있음) / `NOT_FOUND`(주소 없음, 7일 뒤 재시도) / `FAILED`(일시 오류, 5분×2^(n-1), 최대 1일 뒤 재시도). 키 오류(E0001·E0014)는 상태를 바꾸지 않고 그 회차를 멈춘다
- 사용자 위치(요청의 위경도)는 저장하지 않는다. 로그인한 사용자가 위치 조건을 쓰면 위치정보법 제16조 제2항의 이용사실 확인자료만 `location_usage_logs` 에 남긴다 (사용자·일시·목적, 위치 값 제외). 검색 전에 별도 쓰기 트랜잭션으로 남기고, 6개월이 지나면 `LocationUsageRetentionScheduler` 가 매일 04:30 에 지운다
- 좌표 변환은 `JobPostingLocationScheduler`(prod 프로필, 5분 간격)가 한다. API 호출은 DB 트랜잭션 밖에서 하고 결과만 짧은 트랜잭션으로 반영한다. 두 키(`JUSO_SEARCH_KEY`, `JUSO_COORD_KEY`) 중 하나라도 없으면 아무것도 하지 않는다

## Embeddable

| 값 객체 | 사용처 | 비고 |
|---------|-------|------|
| AlarmSettings | User.alarmSettings | `data class` 허용, push/bookmark/calendar/marketing 설정. `allowsPush()` = 푸시 전체 스위치 (true 일 때만. null 은 꺼짐 — 북마크 알림 쿼리·앱 설정 화면과 같은 기준). `User.alarmSettings` 는 nullable: 네 칸이 모두 NULL 인 예전 사용자는 Hibernate 가 null 로 읽는다. 푸시 판단은 `User.allowsPush()`, 응답은 `UserResponse` 가 네 값을 null 로 채운다 |
| DutySharing | Friendship.shares | 한 친구에게 보여 주는 것 네 가지: 근무, 쉬는 날(처음부터 켬), 나이트 뒤 자는 시간, 지금 상태(처음에는 끔) |
| WardRules | Ward.rules | 병동을 맡은 사람이 정하는 것: 들어올 때 확인하기, 누구나 근무표 올리기 |
| WardInvite | Ward.invite | 지금 열리는 초대 하나: 여섯 글자 코드, 링크의 token, 끝나는 때. 바꾸면 전에 보낸 것은 열리지 않는다 |
| VolunteerTraits | VolunteerProgram.traits, VolunteerPosting.traits | 자격 칩: `license_required`(면허 필요), `student_only`, `youth_only`, `nurse_preferred`, `student_welcome`, `patient_contact`. `allows(eligibility)` = 피드·구독의 간호학생만/간호사만/모두 필터 기준. 카드는 회차 값을 `combine` 한다 |
| WrappedDiaryKey | DiaryVault.passwordKey, DiaryVault.recoveryKey | 비밀번호나 복구 코드로 감싼 일지 열쇠. 한 엔티티에 두 번 쓰므로 `@AttributeOverrides` 로 컬럼 이름을 나눈다 (`password_*`, `recovery_*`). 배열이 들어 있어 `equals` 를 직접 써서 내용으로 견준다 |

## 디바이스 토큰 엔티티 규칙

- `UserDeviceToken.token`은 전역 유니크로 관리해 한 디바이스 토큰이 동시에 여러 사용자에게 연결되지 않도록 한다
- `user_device_tokens` 테이블은 `idx_user_device_tokens_user_id` 인덱스로 사용자별 토큰 조회를 빠르게 유지한다
- 엔티티의 `@Table` 메타데이터도 운영 수동 SQL과 동일하게 `uk_user_device_tokens_token` / `idx_user_device_tokens_user_id`를 선언해 스키마 드리프트를 막는다
- 다른 사용자가 이미 등록한 토큰을 등록하면 현재 사용자로 옮긴다. 한 기기의 토큰은 마지막으로 로그인한 계정의 것이다 (거부하면 새 계정은 푸시를 못 받고 이전 계정 알림이 그 기기로 간다)
- `updated_at` 은 앱이 그 토큰을 마지막으로 등록한 시각이다. 같은 토큰을 다시 등록하면 하루에 한 번 갱신한다
- 사용자당 토큰은 `User.MAX_DEVICE_TOKENS`(10)개까지 두고, 넘으면 `updated_at` 이 오래된 것부터 지운다
- 기기별로 로그인한 앱의 토큰은 `login_device_id` 로 기기에 잇고 기기마다 마지막 것 하나만 둔다. 기기를 로그아웃시키면 그 토큰을 지운다. 기기 정보를 보내지 않는 앱의 토큰은 NULL
- FCM 이 `UNREGISTERED`·`SENDER_ID_MISMATCH` 로 거부한 토큰은 `FCMService` 가 지운다. 일시 오류(`UNAVAILABLE` 등)는 지우지 않는다
- 사용자 삭제 시 `orphanRemoval = true`로 연결된 디바이스 토큰도 함께 제거한다
- `users.device_token` 컬럼은 더 이상 매핑하지 않는다. 알림 발송과 테스트 푸시는 모두 `user_device_tokens` 를 쓴다 (컬럼 삭제는 배포 후 별도 마이그레이션)
- `users.email` 컬럼도 매핑하지 않는다 (2026-12-25~). 이메일은 쓰는 곳이 없어 저장하지 않는다. 새 가입자는 NULL 이고, 그 전에 저장한 값은 그대로 남아 있다. 이메일이 필요해지면 Firebase Admin SDK 가 `users.provider_id` 로 찾아 준다

## 기기끼리 맞추는 행 (`SyncedRow`, 2026-12-26~)

- 회원 ID 와 앱이 정한 키가 기본 키다. 한 사람의 행이 디스크에 모여 있어 한 달을 읽을 때 몇 쪽만 읽는다. 키를 DB 가 정하지 않으므로 `Persistable` 로 새 행임을 알린다
- `SyncStamp`(`revision`, `changed_revision`, `changed_at`, `changed_by`, `deleted`)와 `idx_<테이블>_user_revision`(user_id, revision)이 언제나 함께 있다. 지운 행도 남긴다
- `revision` 은 누가 고쳤든 오르고, `changed_*` 세 칸은 사람이 마지막으로 바꾼 때만 적는다 (V34). 두 기기의 변경이 겹쳤는지는 `changed_revision` 으로 본다
- 앱과 주고받는 값은 `SyncValue` 를 구현한 `data class` 하나다. `@Embeddable` 이면 칸으로, 아니면 `sync_documents.body` 에 JSON 으로 저장한다. 새 종류를 더하는 순서는 `rules/duty-space.md`

## 로그인한 기기 (`LoginDevice`, 2026-12-26~)

- 같은 사람이 같은 기기로 다시 로그인하면 같은 행을 쓴다. 앱을 지웠다 깔면 새 기기다
- 로그아웃하면 `session_no` 가 하나 올라가고, 그보다 작은 번호의 토큰은 받지 않는다. 요청마다 DB 를 보지 않도록 로그아웃한 기기의 번호를 메모리(`SignedOutDevices`)에 두고, 다른 서버에서 한 로그아웃은 `SignedOutDeviceLoader` 가 10초마다 읽어 온다. DB 가 안 되면 마지막으로 읽은 값으로 판단한다
- 앱은 저장해 둔 소셜 로그인으로 스스로 다시 들어온다. 로그아웃한 기기는 그보다 뒤에 새로 한 소셜 로그인(`auth_time`)만 받는다. 꺼져 있던 기기가 한참 뒤에 켜질 수 있어 로그아웃한 행도 남긴다
- 로그아웃하면 그 기기의 잠근 일지도 잠긴다 (`diary_vault_id` 를 비운다). 다시 로그인해도 비밀번호를 넣어야 열린다
- 사용자당 로그인한 기기 20대, 로그아웃한 기기 50대까지. 넘으면 오래전에 연 기기부터 로그아웃시키고, 오래전에 로그아웃한 행부터 지운다 (새 기기가 로그인할 때 확인)

## Enum 목록

| Enum | 값 | 사용처 |
|------|---|-------|
| DevicePlatform | IPHONE, IPAD, ANDROID_PHONE, ANDROID_TABLET, WEB | LoginDevice.platform |
| DutyKind | DAY, EVENING, NIGHT, EDUCATION, OFF, LEAVE, CALL, UNKNOWN | DutyType.kind |
| CalendarFeedContent | DUTY, DEADLINE | CalendarFeed.content |
| DutyNameStyle | NAME, LETTER, HOURS | CalendarFeed.nameStyle. 캘린더에 나이트, N, 23–07 가운데 어느 것으로 적는지 |
| FriendLinkKind | QR, ONE, MANY, DAYS_OFF_ONE, DAYS_OFF_MANY | FriendLink.kind. 바로 친구가 되는 시간과 열려 있는 시간을 함께 갖는다 |
| FriendRoomStatus | OPEN, COMPLETED, CLOSED | 저장하지 않고 FriendRoom.status() 로 계산 |
| MeetupAnswer | YES, NO | MeetupGuest.answer (아직 답하지 않았으면 null) |
| UserReportReason | OFFENSIVE_PROFILE, HARASSMENT, IMPERSONATION | UserReport.reason |
| UserReportStatus | RECEIVED, ACTION_TAKEN, NO_VIOLATION | UserReport.status |
| WardVisibility | JOINED_MONTH, TODAY, ALL | WardMember.visibility, WardJoinRequest.visibility. 내 근무를 병동에 언제부터 보여 줄지 |
| WardJoinRequestStatus | WAITING, DECLINED, CANCELLED | WardJoinRequest.status |
| PlusStore | APPLE, GOOGLE, GIFT | PlusSubscription.store. GIFT 는 산 것이 아니라 운영자가 준 것 |
| PlusStatus | ACTIVE, GRACE_PERIOD, ON_HOLD, ENDED | PlusSubscription.status. 앞의 둘만 플러스를 쓴다 (`givesPlus`) |
| WakeAlarmKind | WAKE, NAP, AFTER_NIGHT | WakeAlarm.kind. 앞의 둘만 답이 없을 때 사람에게 알린다 (`isBeforeWork`). WAKE 는 나이트가 아닌 근무, 나머지 둘은 나이트의 알람이다 (`isFor`) |
| EventStatus | PENDING, RECRUITMENT_WAITING, RECRUITING, EVENT_WAITING, ACTIVE, FINISHED | Event.status |
| EventStatusGroup | PENDING, ACTIVE, FINISHED | Event.statusGroup |
| LegacyEventType | CONFERENCE, SEMINAR, WEBINAR, WORKSHOP, CONTEST, CONTINUING_EDUCATION, EDUCATION, VOLUNTEER, TRAINING, SUPPORTERS, ETC | 옛 앱이 아는 기본 유형 (EventType.legacyCode 의 값). 행사 유형 자체는 2026-12-20 부터 테이블(`event_types`)이라 enum 이 아니다 |
| AlarmType | 북마크: EVENT_START (행사 시작 하루 전), RECRUITMENT_END/START (행사 모집 마감·시작), JOB_RECRUITMENT_END/START (채용공고 접수 마감·시작), VOLUNTEER_RECRUITMENT_END/START (봉사 모집 마감, 시작·다시 열림), JOB_CHANGED·EVENT_CHANGED (마감이나 지원 자격이 바뀜). 친구(글 알람): FRIEND_REQUEST, FRIEND_ADDED, MEETUP_INVITED/SETTLED/CANCELLED/ANSWERED, USER_REPORT_RESULT. 병동(글 알람): WARD_JOIN_REQUEST, WARD_JOINED, WARD_ROSTER, WARD_OWNER. 근무에 맞춘 알람(글 알람): WAKE_HELP_REQUEST/ACCEPTED/ENDED, WAKE_NO_ANSWER, WAKE_ANSWERED, WAKE_ALARM_UNCONFIRMED. 구독: EVENT_SUBSCRIPTION_KEYWORD/HOST/TYPE, JOB_SUBSCRIPTION_KEYWORD/COMPANY, VOLUNTEER_SUBSCRIPTION_ORGANIZATION/KEYWORD/REGION | Alarm.type. 새 종류를 더할 때는 `title` 을 채우고, 옛 앱에 주는 종류 집합(`V1_INBOX_ALARM_TYPES` 등)에는 더하지 않는다 (api-conventions "알림함") |
| SubscriptionType | EVENT_KEYWORD, EVENT_HOST, EVENT_TYPE, JOB_KEYWORD, JOB_COMPANY, VOLUNTEER_KEYWORD, VOLUNTEER_ORGANIZATION, VOLUNTEER_REGION | Subscription.type — `SubscriptionType.toAlarmType()` 로 AlarmType 1:1 매핑. `isVolunteer` 면 옛 앱 목록에서 숨긴다 |
| VolunteerSource | V1365, VMS, DUIT | VolunteerPosting.source, 카드의 `source_mask` 비트 |
| VolunteerStatus | UPCOMING, OPEN, CLOSED | VolunteerPosting/Program.status |
| VolunteerCategory | NURSING, MEDICAL_SITE, HEALTH_CAMPAIGN, CARE, OTHER | 규칙 분류 (`VolunteerClassifier`). 피드 기본 = 앞의 셋, 상세 읽기 = 앞의 넷. MEDICAL_SITE 는 봉사 장소가 병원·보건 기관일 때만 (기관 이름 > 돌봄 기관 > 제목 > 장소 순, 후원 기관·길 안내·건물만 빌린 급식·나눔은 아님) |
| VolunteerEligibility | ALL, NURSING_STUDENT, NURSE | 피드 필터, 봉사 구독 |
| VolunteerLocationPrecision | EXACT, DISTRICT | 카드 좌표의 정밀도 (공고 좌표, 시군구 중심) |
| TimeSlot | MORNING, AFTERNOON, EVENING | 카드 `time_slots` 비트 |
| VolunteerSyncTask | DUIT_EVENTS, V1365_LIST, V1365_DETAIL, VMS_CENTERS, VMS_LIST, VMS_CLOSED, VMS_DETAIL, STATUS, NOTIFY | 봉사 수집 작업과 주기 |
| ExternalApi | V1365_LIST, V1365_DETAIL, VMS_LIST, VMS_CENTERS | 공공데이터포털 오퍼레이션별 일일 한도(1365 1,000·VMS 10,000)와 쓰는 몫(90%) |
| ProviderType | KAKAO, GOOGLE, APPLE | User.providerType (ORDINAL 저장 — 순서 고정). 소셜 로그인은 GOOGLE·APPLE 만 받는다. KAKAO 는 2026-01 이전 가입자 기록용 |
| EventDate | START_AT, RECRUITMENT_START_AT, RECRUITMENT_END_AT | 스케줄러 내부 사용 |
| LocationUsagePurpose | JOB_POSTING_SEARCH | LocationUsageLog.purpose |

---

## 모범 예시: Event 엔티티

```kotlin
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "events",
    indexes = [
        Index(name = "idx_status_id", columnList = "status, id DESC"),
    ]
)
class Event(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
    
    var title: String,
    
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: EventStatus = EventStatus.PENDING,
    
    hosts: List<Host>,  // 영속 프로퍼티가 아닌 생성자 파라미터 → 아래 createdAt 은 var 여야 함 (안티패턴 5)
    
    @OneToMany(mappedBy = "event", cascade = [CascadeType.ALL], orphanRemoval = true)
    val bookmarks: List<Bookmark> = emptyList(),
    
    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime = LocalDateTime.now(),
    
    @LastModifiedDate
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) {
    fun updateStatus(time: LocalDateTime) { /* 도메인 로직 */ }
}
```

---

## 안티패턴 (절대 하지 말 것)

### 1. Entity에 data class 사용
```kotlin
// BAD
data class Admin(@Id val id: Long? = null, ...)

// GOOD
class Admin(@Id val id: Long? = null, ...)
```

### 2. Enum 필드에 @Enumerated 누락
```kotlin
// BAD — ORDINAL로 저장됨
val providerType: ProviderType? = null

// GOOD
@Enumerated(EnumType.STRING)
val providerType: ProviderType? = null
```

### 3. FetchType.EAGER 사용
```kotlin
// BAD
@ManyToOne(fetch = FetchType.EAGER)
val host: Host

// GOOD
@ManyToOne(fetch = FetchType.LAZY)
val host: Host
```

### 4. 감사 어노테이션 혼용
```kotlin
// BAD — createdAt에 LastModifiedDate
@LastModifiedDate
var createdAt: LocalDateTime = LocalDateTime.now()
@UpdateTimestamp  // Spring Data와 Hibernate 혼용
var updatedAt: LocalDateTime = LocalDateTime.now()

// GOOD
@CreatedDate
@Column(nullable = false, updatable = false)
val createdAt: LocalDateTime = LocalDateTime.now()
@LastModifiedDate
var updatedAt: LocalDateTime = LocalDateTime.now()
```

### 5. 영속 프로퍼티가 아닌 생성자 파라미터 + `val` 감사 필드
```kotlin
// BAD — Spring Data auditing 이 val createdAt 을 쓰려고 primary constructor 로 재인스턴스화하다
//        "Required property hosts not found for class Event" 로 persist 실패
class Event(hosts: List<Host>, @CreatedDate val createdAt: LocalDateTime = LocalDateTime.now())

// GOOD
class Event(hosts: List<Host>, @CreatedDate var createdAt: LocalDateTime = LocalDateTime.now())
```
- 생성자에 `val`/`var` 가 아닌 파라미터를 두는 엔티티는 `@CreatedDate`/`@LastModifiedDate` 필드를 `var` 로 선언할 것

### 6. 엔티티를 직접 API 응답으로 반환
```kotlin
// BAD
@GetMapping("{id}")
fun getEvent(@PathVariable id: Long): Event = eventService.getEvent(id)

// GOOD
@GetMapping("{id}")
fun getEvent(@PathVariable id: Long): EventResponseV2 = eventService.getEventDetail(id)
```

## 봉사 피드 저장 규칙 (2026-12-20~)

- 출처 API·페이지는 수집(`VolunteerSyncService`)만 부른다. 피드·상세 요청은 DB 만 읽는다 (봇이 외부 호출이나 AI 비용을 일으키지 않는다)
- 카드 값은 공고에서 다시 계산하는 사본이다. 공고·행사·AI 정리를 바꾼 쪽이 `VolunteerProgramAggregator.refresh(programIds)` 를 부른다. 카드를 직접 고치지 않는다 (관리자 숨김·분류 고정만 예외, 그 뒤에도 refresh)
- 카드 묶기(`VolunteerProgramMatcher`): DU-IT 행사 링크 → 같은 출처 회차(series_key) → 다른 출처 같은 제목(기관이 같고 지점 번호가 다르지 않고 지역이 어긋나지 않고 날짜 45일 안, 또는 기관이 달라도 도로명 주소·지역이 같고 날짜가 가깝다) → 같은 제목의 DU-IT 행사 → 새 카드. 애매하면 묶지 않는다 (관리자 API 로 합친다)
  - VMS 목록의 지역(areaName)은 실제와 자주 달라 상세를 읽은 뒤에만 쓴다. 상세를 처음 읽으면 카드를 다시 본다 (`VolunteerSyncWriter.regroup`). 상세를 다시 읽을 때는 보지 않는다 (관리자가 고친 카드를 되돌리지 않는다). 관리자가 손댄 카드(행사·숨김·분류 고정)는 그대로 둔다
    - 목록만 보고 다른 출처 공고와 묶였는데 이 공고의 회차(같은 출처·series_key) 중 어느 것도 그 공고와 같은 곳이 아니면 회차째 떼어 낸다 (`misplacedPostings`). 회차 중 상세를 아직 안 읽은 것이 있으면 기다린다
    - 그 출처 공고만 있는 카드면 다른 출처 짝을 다시 찾아 합친다 (`crossSourceProgramFor`)
  - 카드 합치기·떼어 내기는 `VolunteerProgramRegrouper` 하나로 한다 (관리자 API 와 자동). 이미 알린 카드를 합치면 합친 카드도 알린 것으로 둔다
- 목록에서 빠진 공고는 목록을 빠짐없이 읽었을 때만 마감한다. 읽은 수가 지금 모집 중의 절반도 안 되면 마감하지 않고 Discord 로 알린다
- 기관 수·카드 수 같은 집계는 일괄 UPDATE 로 바꾼다. 같은 트랜잭션에서 엔티티를 다시 쓰면 `@DynamicUpdate` 로 바뀐 칸만 쓴다
- 분류 규칙을 바꾸면 `VolunteerClassifier.VERSION` 을 올린다. STATUS 작업(10분마다)이 예전 버전으로 분류한 공고를 마감 전 공고부터 500건씩, 한 번에 10조각까지 다시 분류한다
- 규칙을 바꾸기 전에 운영 공고를 내보내 새 규칙으로 다시 분류해 보고, 분류가 바뀌는 공고를 모두 확인한다 (2026-12-20 v2: 활성 10,810건 중 397건)
