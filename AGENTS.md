# AGENTS.md

> Guidance for AI coding agents operating in this repository.

## Project

**DU-IT** — Spring Boot 3.5.16 + Kotlin 1.9.25 backend for a nursing event management platform.
MySQL 8 (prod/local), H2 (test), QueryDSL 5, JWT auth, Firebase social login, FCM push notifications.

## Build & Test Commands

```bash
./gradlew build                  # Full build (compile + test)
./gradlew test                   # Run all tests
./gradlew bootRun --args="--spring.profiles.active=local"  # Local dev

# Single test class
./gradlew test --tests "EventControllerV2IntegrationTest"

# Single test method (nested classes joined by dots)
./gradlew test --tests "EventControllerV2IntegrationTest.GetEventsTests.SuccessTests.SortingTests.sortByIdTest"

# Pattern matching
./gradlew test --tests "*ViewServiceTest*"
```

No separate lint command — rely on the Kotlin compiler and IDE inspections.

## 핵심 규칙

### 커밋 메시지
- **한글**로 작성. 예: `feat: 채용공고 수집 기능 구현`, `fix: 고용24 날짜 파싱 오류 수정`

### 예외 처리
- **전역 예외처리 활용** — `GlobalExceptionHandler`에서 처리. 개별 컨트롤러에 try-catch 금지.
- `IllegalArgumentException` → 400, `EntityNotFoundException` → 404, `IllegalStateException` → 409

### 코틀린 스타일
- 코틀린스럽게 작성 — `?.let`, `when`, `require()`, expression body, `apply {}` 등 Kotlin idiom 적극 활용
- `if-else` 체인 대신 `when`, null 체크 대신 `?.let`/`?:`, 불필요한 변수 대신 expression body
- 불필요한 주석/docstring 최소화 — 코드가 스스로 설명하도록

## Package Structure

```
src/main/kotlin/duit/server/
├── domain/                     # Business logic (organized by bounded context)
│   ├── {feature}/
│   │   ├── entity/             # JPA entities + enums
│   │   ├── dto/                # Request/Response DTOs, pagination params, filters
│   │   ├── repository/         # Spring Data JPA interfaces + custom impls
│   │   ├── service/            # Business logic
│   │   └── controller/         # REST endpoints
│   └── common/                 # Shared: pagination DTOs, ErrorResponse, extensions
├── application/                # Cross-cutting concerns
│   ├── config/                 # Spring configs (Security, QueryDsl, Swagger, etc.)
│   ├── security/               # JWT filter/provider, SecurityUtil
│   ├── exception/              # GlobalExceptionHandler
│   ├── scheduler/              # Cron jobs (EventStatus, EventAlarm)
│   └── common/                 # ErrorCode enum, RequireAuth annotation
├── infrastructure/             # External integrations
│   └── external/               # Discord webhooks, Firebase, app stores, file storage
└── ServerApplication.kt
```

## Code Style

### Imports
- **Explicit imports only** — no wildcard `*` imports (exception: `jakarta.persistence.*` in entities is tolerated).

### Entities
- `class` (not `data class`). Constructor-injected properties with `val` (immutable) or `var` (mutable).
- `@Entity` + `@Table(name = "snake_case")` with explicit indexes.
- `@EntityListeners(AuditingEntityListener::class)` for `@CreatedDate` / `@LastModifiedDate`.
- `@GeneratedValue(strategy = GenerationType.IDENTITY)` with `val id: Long? = null`.
- `@Enumerated(EnumType.STRING)` for all enums.
- `FetchType.LAZY` by default. Use `@EntityGraph` or `JOIN FETCH` when eager loading is needed.
- Domain logic lives inside the entity (e.g., `Event.updateStatus()`).

### DTOs
- **`data class`** for all DTOs.
- **Request DTOs**: `@field:NotBlank`, `@field:Schema(...)` validation annotations. Include `toEntity()` factory when converting to an entity.
- **Response DTOs**: `companion object { fun from(entity): Response }` factory pattern. Never expose entities directly.
- **Pagination params**: `init {}` blocks for validation (`require()`). Use `@get:Parameter` / `@get:Schema` for Swagger.
- Custom cross-field validators via `@Constraint` annotations (see `@ValidDateRange`).

### Repositories
- Extend `JpaRepository<Entity, Long>`.
- Complex queries: create `EventRepositoryCustom` interface + `EventRepositoryImpl` class.
- Use `findByIdOrThrow()` extension from `domain.common.extensions.RepositoryExtensions`.
- Native queries for complex sorting/filtering; JPQL for simpler cases.

### Services
- `@Service` + `@Transactional(readOnly = true)` at class level.
- `@Transactional` on individual write methods.
- Connections are acquired at the first SQL and released at transaction end (`hikari.auto-commit: false` + `handling_mode: DELAYED_ACQUISITION_AND_RELEASE_AFTER_TRANSACTION`, `performance/decisions.md` D-016). Consequences:
  - Every write must run inside `@Transactional` — JDBC writes outside a transaction are silently rolled back. Direct JDBC in main code (`JdbcTemplate`, `DataSource`, `java.sql.Connection`) is limited to the allowlist in `DirectJdbcUsageGuardTest`; use JPA instead.
  - Do not set `@Transactional(isolation = …)` (throws `InvalidIsolationLevelException`; guarded by `ConnectionHandlingIntegrationTest`).
  - Do not set `hibernate.connection.provider_disables_autocommit` by hand — Boot derives it from the pool setting.
- Event bookmark flags (`isBookmarked`) come from `BookmarkedEventIdsCache` (per-user event ID list in Redis, `performance/decisions.md` D-020), not from a per-request query. Any code that adds or removes event bookmarks must call `bookmarkedEventIdsCache.evictAfterCommit(userId)` inside the same transaction.
- Never call the cache (Redis) while a DB connection is held, i.e. inside a transaction that has already run SQL (`performance/decisions.md` D-027). A hung Redis waits up to the command timeout per call, and every held connection drains the pool (10) until all APIs stall. Event read paths (`EventService.getEvents`, `getEventDetail`) are `Propagation.SUPPORTS` (they open no transaction) and do their DB reads in `EventQueryService`; `CacheIoOutsideTransactionIntegrationTest` guards this with `CacheConnectionProbeConfig`. All caches are wrapped by one circuit breaker (`CacheCircuitBreakerConfig`).
- Constructor injection (no `@Autowired`).
- Throw `IllegalArgumentException` for bad input, `EntityNotFoundException` for missing resources, `IllegalStateException` for conflicts — the `GlobalExceptionHandler` maps these to HTTP responses.

### Controllers
- `@RestController` + `@RequestMapping("api/v{version}/{resource}")`.
- `@Tag(name = "...")` for Swagger grouping.
- `@Operation(summary, description)` on every endpoint.
- `@ResponseStatus(HttpStatus.OK|CREATED|NO_CONTENT)` on every endpoint.
- `@RequireAuth` custom annotation for authenticated endpoints (adds Swagger lock + 401/403 docs).
- `@Valid @ParameterObject` for query param DTOs; `@Valid @RequestBody` for request bodies.
- Return service results directly (expression-body style preferred).

### Error Handling
- Centralized in `GlobalExceptionHandler` (`@RestControllerAdvice`).
- `ErrorCode` enum maps to HTTP status + Korean message.
- Standardized `ErrorResponse(code, message, fieldErrors, timestamp, path)`.
- 5xx errors trigger Discord webhook notifications automatically.

### Naming Conventions
| Element        | Convention             | Example                            |
|---------------|------------------------|------------------------------------|
| Package       | lowercase              | `domain.event.controller`          |
| Class         | PascalCase             | `EventControllerV2`                |
| Function      | camelCase              | `getEventDetail`                   |
| Property      | camelCase              | `recruitmentStartAt`               |
| Enum value    | SCREAMING_SNAKE        | `RECRUITMENT_WAITING`              |
| DB table      | snake_case plural      | `events`, `banned_ips`             |
| DB column     | snake_case             | `start_at`, `is_approved`          |
| DB index      | `idx_` prefix          | `idx_status_id`                    |
| API path      | kebab-case (no prefix) | `api/v2/events`                    |
| Test class    | `{Feature}Test` or `{Feature}IntegrationTest` | `ViewServiceTest` |

### Kotlin Idioms Used
- `?.let { }`, `?.run { }`, `?.takeIf { }` for null-safe chains.
- `require()` / `check()` for preconditions.
- `apply { }` for entity mutation after creation.
- Expression-body functions for simple returns.
- `when {}` with exhaustive branches for enums/sealed types.

## Testing

### Stack
JUnit 5, MockK (`mockk`, `every`, `verify`), SpringMockK, Spring MockMvc, H2 in-memory DB.

### Profiles
Tests auto-activate `test` profile (`src/test/resources/application.yml` sets `spring.profiles.active: test`).
`application-test.yml`: H2 with `MODE=MySQL`, `ddl-auto: create-drop`, schedulers disabled.
The test `application.yml` shadows the main `application.yml` on the classpath, so connection/transaction settings (OSIV, Hikari, handling mode) are copied into `application-test.yml`; `TestConfigParityTest` fails if they drift.

### Patterns
- **Integration tests**: `@SpringBootTest` + `@AutoConfigureMockMvc` + `@ActiveProfiles("test")` + `@Transactional`.
- **Per-request connection behavior** (connection acquisition, commits, pool exhaustion) is invisible inside the test transaction: use `@Transactional(propagation = NOT_SUPPORTED)`, commit fixtures with `TransactionTemplate`, delete them in `@AfterEach`, and count driver calls with `JdbcCallCounterConfig` (see `ConnectionHandlingIntegrationTest`).
- **Real MySQL tests** (Flyway migrations, `src/test/kotlin/duit/server/migration`): Testcontainers with `@RequiresDocker` + `@Testcontainers`, not `@Testcontainers(disabledWithoutDocker = true)`. Without Docker they are skipped locally but fail in CI (`CI=true`), so they cannot silently stop running there. Migration tests that baseline at an old version should pin `target(...)` so later migrations do not need tables the test never created.
- **Unit tests**: `@SpringBootTest` + `@ActiveProfiles("test")` with MockK for dependencies.
- **Two JVMs**: `./gradlew test` splits the test classes over two JVMs (`maxParallelForks` in `build.gradle`), so do not use a fixed port, or a fixed file name outside a temp directory made by the test.
- **Spring contexts**: every new combination of `@MockkBean`, `@Import`, `@TestPropertySource` or `@DynamicPropertySource` starts another context that stays in memory until the JVM ends. Reuse an existing combination when it fits. Each context has its own H2 database, so closing one does not touch the others. If the full run stops with `OutOfMemoryError`, count the contexts first (`HikariPool-N - Start completed` in the test output) and lower `spring.test.context.cache.maxSize`.
- **Test naming**: Backtick method names preferred: `` fun `행사 목록 조회 성공`() ``. camelCase also used.
- **Organization**: `@Nested` inner classes with `@DisplayName` for grouping.
- **Setup**: `@BeforeEach` with `EntityManager.persist()` + `flush()` + `clear()`.
- **HTTP assertions**: `mockMvc.perform(get(...)).andExpect(status().isOk).andExpect(jsonPath("$.content").isArray)`.
- **Mocking**: `val mock = mockk<Repo>()` → `every { mock.save(any()) } returns entity` → `verify(exactly = 1) { ... }`.

## Key Files to Reference
| Purpose                    | File                                                        |
|---------------------------|-------------------------------------------------------------|
| Error codes               | `application/common/ErrorCode.kt`                          |
| Exception handling        | `application/exception/GlobalExceptionHandler.kt`           |
| Auth annotation           | `application/common/RequireAuth.kt`                         |
| Repository extension      | `domain/common/extensions/RepositoryExtensions.kt`          |
| Pagination (offset)       | `domain/common/dto/pagination/PageResponse.kt`              |
| Pagination (cursor)       | `domain/common/dto/pagination/CursorPageResponse.kt`        |
| Entity example            | `domain/event/entity/Event.kt`                              |
| Service example           | `domain/event/service/EventService.kt`                      |
| Controller example        | `domain/event/controller/EventControllerV2.kt`              |
| Integration test example  | `domain/event/controller/EventControllerV2IntegrationTest.kt` |
| Test config               | `src/test/resources/application-test.yml`                   |

## Detailed Rules (`rules/` directory)

> `rules/` 디렉토리에 도메인별 상세 가이드가 있음. 해당 도메인 작업 시 반드시 참조할 것.
>
> **⚠️ 코드 변경 후 반드시 관련 rules/ 파일도 함께 업데이트할 것.**
> - 엔티티 추가/수정 → `entities.md`, `domain-glossary.md`
> - API 추가/수정 → `api-conventions.md`
> - 테스트 패턴 변경 → `testing.md`
> - 안티패턴 수정/발견 → `anti-patterns.md`
> - 모든 작업 완료 시 → `work-log.md` (현재 상태 스냅샷 포함)

| 파일 | 내용 | 언제 읽을 것 |
|------|------|-------------|
| `rules/entities.md` | 엔티티 작성 규칙, 예시, 안티패턴 | 엔티티 생성/수정 시 |
| `rules/api-conventions.md` | API 설계 규칙, 버전닝, 요청/응답 포맷, Swagger | 컨트롤러/DTO 작성 시 |
| `rules/testing.md` | 테스트 작성 가이드, 픽스처 패턴, 베이스 클래스 | 테스트 작성 시 |
| `rules/domain-glossary.md` | 도메인 용어, 상태 흐름, 비즈니스 규칙 | 비즈니스 로직 작업 시 |
| `rules/anti-patterns.md` | 발견된 문제점, 기술 부채 목록, 개선 필요 사항 | 리팩토링/코드리뷰 시 |
| `rules/assistant.md` | AI 비서 구조·격리·컨텍스트 창·비용 한도·클라이언트 계약(SSE·위젯) | AI 비서(`domain.assistant`) 작업 시 |
| `rules/duty-space.md` | 근무 공간: 기기끼리 맞추는 규칙, 근무표·공휴일·잠근 일지·캘린더 구독 주소, 서버가 멈췄을 때, 앱과의 약속, 서버가 받지 않는 값 | 근무 공간(`domain.sync`, `domain.duty`, `domain.diary`, `domain.calendarfeed`) 작업 시 |
| `rules/friends.md` | 친구: 보여 주는 것, 친구가 되는 길, 앱 없이 보는 링크, 약속, 신고, 기본 근무 종류 | 친구(`domain.friend`, `domain.meetup`, `domain.profile`) 작업 시 |
| `rules/plus.md` | 듀잇 플러스: 플랜 숫자, 구독 등록과 복원, 스토어에 묻는 규칙, 스토어마다 켜는 순서 | 듀잇 플러스(`domain.plus`)나 플랜에 따라 달라지는 기능 작업 시 |
| `rules/wake.md` | 알람: 폰이 알람을 맡기는 때, 일어났다고 답하기, 깨워 줄 사람, 같이 일어나기, 새벽에 보내는 알림 | 알람(`domain.wake`) 작업 시 |
| `rules/ward.md` | 병동: 초대와 들어가기, 근무표 올리기, 사람들의 달력 채우기, 이름을 다루는 법, 이름 열쇠 | 병동(`domain.ward`) 작업 시 |
| `rules/work-log.md` | 작업 일지, 기술적 결정 기록 | 작업 시작/완료 시 기록 |
