# TripDump Testing Strategy

## Test Infrastructure

| Component | Technology |
|-----------|-----------|
| Test framework | JUnit 5 (Jupiter) |
| Mocking | Mockito + `@MockitoBean` / `@MockitoSpyBean` (Spring Boot 4.1.1) |
| Controller slice testing | `@SpringBootTest` + `@AutoConfigureMockMvc` with mocked services |
| Repository testing | `@DataJpaTest` + `TestEntityManager` |
| System / integration testing | `@SpringBootTest` + `@Transactional` (real services + H2) |
| Test database | H2 in-memory (PostgreSQL compatibility mode) |
| Coverage | JaCoCo with line/branch/instruction/method metrics |
| Build verification | `./gradlew check` runs tests + coverage gates |

### Test Profile (`src/test/resources/application.properties`)
- H2 in-memory database with `MODE=PostgreSQL`
- `spring.jpa.hibernate.ddl-auto=create-drop` for clean schema each run
- `app.data-initializer.enabled=false` to skip seed data
- Empty API keys for Gemini/Groq (AI features return `isAvailable()=false`)

### Lombok Integration
- `lombok.config` with `lombok.addLombokGeneratedAnnotation=true` ensures JaCoCo excludes generated getters/setters/builders from coverage metrics.

## Test Levels

### 1. Unit Tests (Service Layer -- `@ExtendWith(MockitoExtension.class)`)
All dependencies mocked. Tests pure business logic in isolation.

### 2. Controller Slice Tests (`@SpringBootTest` + `@AutoConfigureMockMvc`)
Full Spring context with all services mocked via `@MockitoBean`. Tests HTTP routing, status codes, JSON serialization, session-based auth (401 vs 403 via `handleStateError()`). These are NOT integration tests -- they test the HTTP/controller layer only with mocked service backends.

### 3. Repository Tests (`@DataJpaTest`)
JPA slice test with real H2 database. Tests custom queries, unique constraints, cascade deletes, ordering.

### 4. Integration Tests (`*IT.java` -- `@SpringBootTest` + `@Transactional`)
Full Spring context with real services hitting H2. Only GeminiService and EmailService mocked (external HTTP/SMTP). Tests end-to-end flows through real service layer.

### 5. System Tests (`*SystemTest.java`)
Full application flows through HTTP: signup, verify, login, create trip, invite, accept, propose, vote, confirm, expense (equal + custom split), settle share, calendar export, logout. Uses `@MockitoSpyBean` for failure injection.

## Test Suite Summary

| Test Class | Type | Tests | Description |
|-----------|------|-------|-------------|
| **Service Unit Tests** | | | |
| `TripServiceTest` | Unit | 97 | CRUD, AI paths, setItemStatus owner-only, extractCurrency, replaceItem, fillDay, processAll, proposing |
| `GeminiServiceTest` | Unit | 68 | HTTP mock via ReflectionTestUtils: success, malformed JSON, 429/503, timeout, provider switching, isAvailable, all processInspiration types |
| `ExpenseServiceTest` | Unit | 36 | Equal split, remainder, custom shares, validation, currency mismatch/default, blank/null description, membership checks |
| `AuthServiceTest` | Unit | 29 | Signup/login/verify/update/delete |
| `FriendshipServiceTest` | Unit | 24 | Request/accept/decline/remove/search |
| `MembershipServiceTest` | Unit | 14 | Role change/transfer/leave/remove |
| `NotificationServiceTest` | Unit | 12 | Notify/read/trim/clear |
| `VoteServiceTest` | Unit | 11 | Toggle/count/member check/viewer block/DataIntegrityViolation |
| `CalendarServiceTest` | Unit | 6 | ICS generation, day filter, empty itinerary |
| **Model Tests** | | | |
| `TripTest` | Unit | 4 | `getEffectiveCurrency()` null/blank/empty/set |
| **Controller Slice Tests** | | | |
| `TripControllerTest` | Slice | 126 | All trip endpoints, auth, membership checks (403), expenses, voting, AI, chat, inspirations, weather (MockedStatic HttpClient), scrape-link (MockedStatic Jsoup), calendar export |
| `AuthControllerTest` | Slice | 16 | Auth endpoints + error codes |
| `FriendshipControllerTest` | Slice | 11 | Friendship endpoints |
| `NotificationControllerTest` | Slice | 7 | Notification endpoints |
| **Repository Tests** | | | |
| `UserRepositoryTest` | @DataJpaTest | 11 | findByEmail, existsByEmail, findByVerificationToken, searchByNameOrEmail (case-insensitive), unique constraint |
| `FriendshipRepositoryTest` | @DataJpaTest | 8 | findAccepted (sender/receiver), pending sent/received, findBetween both directions |
| `TripMemberRepositoryTest` | @DataJpaTest | 6 | findByTripIdAndUserId, existsByTripIdAndUserId, unique constraint |
| `NotificationRepositoryTest` | @DataJpaTest | 5 | findByUserId, unread filter, countUnread, markAllRead, deleteByUserId |
| `ExpenseShareRepositoryTest` | @DataJpaTest | 5 | findByExpenseId, deleteByExpenseId, deleteByUserId, unique constraint |
| `ItineraryStopRepositoryTest` | @DataJpaTest | 5 | findByDayNumber ordered, findAllOrdered, deleteByTripId, clearInspirationReference |
| `VoteRepositoryTest` | @DataJpaTest | 5 | Unique constraint, deleteByItemId, countByItemId |
| `InvitationRepositoryTest` | @DataJpaTest | 4 | findByTripId, findByEmail, empty results |
| `ExpenseRepositoryTest` | @DataJpaTest | 2 | findByTripIdOrderByCreatedAtDesc, empty |
| `TripRepositoryTest` | @DataJpaTest | 2 | findTripsByUserId custom JPQL |
| **Integration Tests** | | | |
| `PermissionIT` | Integration | 31 | VIEWER/EDITOR/OWNER/non-member matrix (all 31 active, all membership checks passing) |
| `TripFlowIT` | Integration | 1 | Full trip lifecycle: unauth 401, create/edit/propose/list/delete, non-member 403 |
| `ExpenseRollbackIT` | Integration | 1 | Non-transactional test proving `@Transactional` rollback when share save fails |
| **System Tests** | | | |
| `TripSystemTest` | System | 9 | Full signup-to-logout, invite-accept-propose-vote-confirm, custom split + settle, AI flow (mocked Gemini), Gemini overload, invalid input, share failure error response |
| **Other** | | | |
| `DemoApplicationTests` | Smoke | 1 | Context loads |
| | | **557 total** | **(all active, 0 @Disabled)** |

### Test Count by Level

| Level | Tests |
|-------|-------|
| Service unit tests | 297 |
| Model unit tests | 4 |
| Controller slice tests | 160 |
| Repository tests | 53 |
| Integration tests | 33 |
| System tests | 9 |
| Smoke | 1 |
| **Total** | **557** |

## Coverage Results

### Bundle-Level Coverage (after exclusions)

| Metric | Covered | Total | Ratio | Gate |
|--------|---------|-------|-------|------|
| Line | 1848 | 2000 | **92.4%** | 75% |
| Branch | 815 | 1003 | **81.3%** | 75% |
| Instruction | 9855 | 10914 | **90.3%** | 75% |
| Method | 231 | 285 | **81.1%** | 75% |

Note: Lombok-generated methods (getters, setters, builders, equals, hashCode, toString) are excluded via `lombok.addLombokGeneratedAnnotation=true`, which is why the method count in this table is lower than the raw bundle total.

### Per-Class Coverage

| Class | Line | Branch | Gate |
|-------|------|--------|------|
| TripService | **99.2%** (629/634) | **84.2%** (310/368) | 80% line + branch |
| ExpenseService | **99.2%** (118/119) | **89.1%** (57/64) | 85% line + branch |
| VoteService | **100%** (26/26) | **91.7%** (11/12) | 85% line + branch |
| GeminiService | **96.8%** (182/188) | **84.4%** (151/179) | bundle |
| TripController | **90.0%** (452/502) | **75.9%** (129/170) | 70% line + branch |
| AuthService | **100%** (93/93) | **85.9%** (55/64) | bundle |
| MembershipService | **100%** (42/42) | **100%** (10/10) | bundle |
| NotificationService | **100%** (37/37) | **100%** (12/12) | bundle |
| NotificationController | **90.5%** (19/21) | **100%** (2/2) | bundle |
| FriendshipService | **99.1%** (114/115) | **79.5%** (35/44) | bundle |
| CalendarService | **98.0%** (49/50) | **79.2%** (19/24) | bundle |
| AuthController | **70.3%** (45/64) | **87.5%** (14/16) | bundle |
| FriendshipController | **61.7%** (29/47) | **75.0%** (6/8) | bundle |

### Excluded from Coverage Report

| Class | Reason |
|-------|--------|
| `DemoApplication` | Main class (Spring Boot entry point) |
| `DataInitializer` | Seed data runner (disabled in tests via `@ConditionalOnProperty`) |
| `AppConfig`, `WebConfig` | Pure configuration classes |
| `model/*_`, `dto/*_` | JPA metamodel generated classes |

### Excluded from Coverage Verification (additionally)

| Class | Reason |
|-------|--------|
| `EmailService` | Console-based email output, no real SMTP in tests |
| `UploadController` | File upload handling with external storage dependency |
| `CustomErrorController` | Framework error handler |

### Coverage Gates (enforced by `./gradlew check`)
- **Bundle-level**: 75% line, 75% branch, 75% instruction, 75% method
- **VoteService**: 85% line + branch
- **ExpenseService**: 85% line + branch
- **TripService**: 80% line + branch
- **TripController**: 70% line + branch

## White-Box Test Coverage -- Key Methods

### Cyclomatic Complexity (from JaCoCo)

| Method | Cyclomatic Complexity | Paths Covered | Coverage |
|--------|-----------------------|---------------|----------|
| `ExpenseService.addExpense` | 22 | 17/22 | 77% |
| `ExpenseService.validateCustomShares` | 8 | 6/8 | 75% |
| `TripService.processAllInspirations` | 20 | 18/20 | 90% |
| `TripService.smartAddInspiration` | 18 | 12/18 | 67% |
| `TripService.proposeActivity` | 6 | 6/6 | 100% |
| `TripService.setItemStatus` | 5 | 5/5 | 100% |
| `TripService.transferOwnership` | 4 | 4/4 | 100% |
| `TripController.addExpense` | 7 | 5/7 | 71% |
| `VoteService.toggleVote` | 5 | 5/5 | 100% |

### addExpense (ExpenseService) -- Basis Path Analysis

| # | Path | Test |
|---|------|------|
| 1 | amount null -> throw | `addExpense_shouldThrow_whenAmountIsNull` |
| 2 | amount <= 0 -> throw | `addExpense_shouldThrow_whenAmountIsNegative` |
| 3 | category blank -> throw | `addExpense_shouldThrow_whenCategoryIsBlank` |
| 4 | both splitAmong+customShares -> throw | `addExpense_shouldThrow_whenBothSplitAmongAndCustomShares` |
| 5 | caller not member -> throw | `addExpense_shouldThrow_whenCallerNotMember` |
| 6 | caller VIEWER -> throw | `addExpense_shouldThrow_whenCallerIsViewer` |
| 7 | paidBy not member -> throw | `addExpense_shouldThrow_whenPaidByNotMember` |
| 8 | currency mismatch -> throw | `addExpense_shouldThrow_whenCurrencyMismatch` |
| 9 | customShares valid -> save per-user amounts | `addExpense_withCustomShares_shouldCreateCorrectShares` |
| 10 | customShares sum != total -> throw | `addExpense_shouldThrow_whenCustomSharesSumDoesNotMatch` |
| 11 | splitAmong with non-member -> throw | `addExpense_shouldThrow_whenSplitAmongContainsNonMember` |
| 12 | splitAmong valid -> equal split | `addExpense_withSplitAmong_shouldCreateShares` |
| 13 | no splitAmong -> split all members | `addExpense_equalSplit_shouldDivideAmongAllMembers` |
| 14 | remainder cents -> first member absorbs | `addExpense_equalSplit_shouldHandleRemainder` |

### toggleVote (VoteService) -- Basis Path Analysis

| # | Path | Test |
|---|------|------|
| 1 | item not found -> throw | `toggleVote_shouldThrow_whenItemNotFound` |
| 2 | user not member -> throw | `toggleVote_shouldThrow_whenNotTripMember` |
| 3 | user is VIEWER -> throw | `toggleVote_shouldThrow_whenViewerTriesToVote` |
| 4 | existing vote -> delete, return false | `toggleVote_shouldRemoveExistingVote` |
| 5 | no existing vote -> save, return true | `toggleVote_shouldCreateNewVote` |

### setItemStatus (TripService) -- Basis Path Analysis

| # | Path | Test |
|---|------|------|
| 1 | stop not found -> throw | `setItemStatus_shouldThrow_whenItemNotFound` |
| 2 | invalid status string -> throw | `setItemStatus_shouldThrow_whenInvalidStatus` |
| 3 | user not member -> throw | `setItemStatus_shouldThrow_whenNotMember` |
| 4 | user is EDITOR (not OWNER) -> throw | `setItemStatus_shouldThrow_whenNotOwner` |
| 5 | user is OWNER -> update and save | `setItemStatus_shouldAllow_whenOwnerNotCreator` |

### proposeActivity (TripService) -- Basis Path Analysis

| # | Path | Test |
|---|------|------|
| 1 | user not member -> throw | `proposeActivity_shouldThrow_whenNonMember` |
| 2 | user is VIEWER -> throw | `proposeActivity_shouldThrow_whenViewer` |
| 3 | existing stops for day -> append at next orderIndex | `proposeActivity_shouldSucceed_withAllFields` |
| 4 | no existing stops -> orderIndex 0 | `proposeActivity_shouldSucceed_withMinimalFields` |

### transferOwnership (MembershipService) -- Basis Path Analysis

| # | Path | Test |
|---|------|------|
| 1 | caller not OWNER -> throw | `transferOwnership_shouldThrow_whenNotOwner` |
| 2 | target not member -> throw | `transferOwnership_shouldThrow_whenTargetNotMember` |
| 3 | valid transfer -> old OWNER becomes EDITOR, target becomes OWNER | `transferOwnership_shouldSwapRoles` |

## Feature Requirements Tested

### FR10 -- Propose Activity
- `TripServiceTest.proposeActivity_shouldSucceed_withAllFields` -- editor proposes, stop saved as PROPOSED
- `TripServiceTest.proposeActivity_shouldThrow_whenViewer` -- viewer blocked
- `TripControllerTest.proposeActivity_*` -- HTTP 200 / 401 / 403
- `PermissionIT.viewer_cannotProposeActivity` / `editor_canProposeActivity` -- real service
- `PermissionIT.nonMember_cannotProposeActivity` -- non-member blocked
- `TripSystemTest.fullFlow_signupThroughCalendarExport` -- propose in full end-to-end flow

### FR11 -- Owner-Only Status Changes
- `TripServiceTest.setItemStatus_shouldAllow_whenOwnerNotCreator` -- owner can confirm any stop
- `TripServiceTest.setItemStatus_shouldThrow_whenCreatorButNotOwner` -- creator without OWNER role rejected
- `TripServiceTest.setItemStatus_shouldThrow_whenNotOwner` -- editor/viewer rejected
- `TripControllerTest.setItemStatus_shouldReturn403_whenNotOwner` -- returns 403 not 401
- `PermissionIT.editor_cannotSetItemStatus` -- real service rejects editor
- `PermissionIT.owner_canSetItemStatus` -- real service accepts owner

### FR12 -- Currency Handling
- `TripTest.getEffectiveCurrency_*` -- null/blank/empty all default to "USD"
- `ExpenseServiceTest.addExpense_shouldDefaultToUSD_whenTripCurrencyNull`
- `ExpenseServiceTest.addExpense_shouldThrow_whenCurrencyMismatch`
- `TripServiceTest.createTrip_*` -- currency from request, uppercase normalization

### FR19 -- Custom Expense Splitting
- `ExpenseServiceTest.addExpense_withCustomShares_shouldCreateCorrectShares` -- per-user amounts saved
- `ExpenseServiceTest.addExpense_shouldThrow_whenCustomSharesSumDoesNotMatch` -- sum validation
- `ExpenseServiceTest.addExpense_shouldThrow_whenCustomSharesDuplicateUserId` -- duplicate detection
- `ExpenseServiceTest.addExpense_shouldThrow_whenCustomSharesNegativeAmount` -- negative rejection
- `TripControllerTest.addExpense_withCustomShares_*` -- JSON parsing of customShares payload
- `TripSystemTest.customSplit_andSettleShare` -- end-to-end custom split + settle via real services

### Vote Permissions
- `VoteServiceTest` -- viewer blocked, non-member blocked, DataIntegrity race handled
- `PermissionIT.viewer_cannotVote`, `PermissionIT.editor_canVote`
- `PermissionIT.nonMember_cannotVote` -- non-member blocked
- `TripControllerTest` -- 403 for viewer, 403 for non-member

### Multi-User Flow (System Tests)
- `TripSystemTest.multiUserFlow_inviteAcceptProposeVoteConfirmExpense` -- owner creates trip, invites editor, editor accepts, editor proposes, both vote, owner confirms, owner adds expense, editor reads expenses
- `TripSystemTest.fullFlow_signupThroughCalendarExport` -- single user: signup, verify, create trip, propose, vote, confirm, expense, balances, calendar export, logout

### Failure Flows
- `TripSystemTest.addExpense_shouldReturnErrorWhenShareSaveFails` -- `@MockitoSpyBean` throws on share save, error response returned
- `ExpenseRollbackIT.shareSaveFailure_shouldRollbackExpenseRow` -- non-transactional test proving `@Transactional` rollback (expense count unchanged after share save failure)
- `TripSystemTest.aiFlow_geminiOverloaded_returnsErrorInBody` -- GeminiOverloadedException handled gracefully with `aiError` in response body
- `TripSystemTest.invalidInput_badExpenseAmount` -- negative amount and blank category rejected

### Permissions (401 vs 403)
- 401: no session (unauthenticated)
- 403: authenticated but not authorized (wrong role, not member)
- Tested across all endpoints via `handleStateError()` helper

## Auth/Membership Status

### Fixed in This Pass (11 endpoints)

All previously `@Disabled` tests in `PermissionIT` are now active and passing. The following endpoints now enforce membership checks via `assertMember()` / `assertStopMember()`:

| Endpoint | Fix |
|----------|-----|
| `PUT /{id}` (editTrip) | `assertMember(id, userId)` |
| `GET /{id}/inspirations/history` | `assertMember(id, userId)` |
| `POST /{id}/itinerary/generate` | `assertMember(id, userId)` |
| `PUT /itinerary/{stopId}` (updateStop) | `assertStopMember(stopId, userId)` -- loads stop, extracts tripId |
| `DELETE /itinerary/{stopId}` | `assertStopMember(stopId, userId)` |
| `POST /{id}/toggle-owed` | `assertMember(id, userId)` |
| `GET /{id}/calendar` | `getUserId(session)` + `assertMember(id, userId)` (was completely unauthenticated) |
| `POST /scrape-link` | `getUserId(session)` (was completely unauthenticated) |
| `DELETE /expenses/{expenseId}` | Membership check via `ExpenseService.deleteExpense(id, userId)` — resolves expense→trip |
| `POST /expenses/shares/{shareId}/settle` | Membership check via `ExpenseService.settleShare(id, userId)` — resolves share→expense→trip |
| `POST /inspirations/clear-history` | `assertMember(tripId, userId)` |

### Remaining Known Gaps

| Endpoint | Has Auth | Has Membership Check | Issue |
|----------|----------|---------------------|-------|
| `GET /ai/status` | NO | NO | Intentionally unauthenticated — read-only status check, returns no user data |
| `GET /{id}/itinerary` | Soft | NO | Intentionally soft-auth — public read allows shared/embedded views without login |

### UI Fixes Applied
1. **Currency display**: All hardcoded `$` symbols replaced with `currencySymbol()` helper that maps currency codes to symbols (USD→$, EUR→€, GBP→£, JPY→¥, etc.).
2. **Expense form currency**: Now uses `tripDetail.trip.currency || 'USD'` instead of hardcoded `'AUD'`.
3. **Confirm/unconfirm buttons**: Now only visible to trip owners (`isOwner()` guard, was `!isViewer()`).
4. **Custom split UI**: Added Equal/Custom toggle in expense form with per-member amount inputs and client-side sum validation.

## How to Run

```bash
# Run all tests
./gradlew test

# Run tests + generate JaCoCo report
./gradlew test jacocoTestReport

# Run tests + enforce coverage gates
./gradlew check

# View HTML coverage report
open build/reports/jacoco/test/html/index.html

# View HTML test report
open build/reports/tests/test/index.html
```
