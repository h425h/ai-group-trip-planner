# TripDump — Sprint 3 Delivery Record

**ELEC5619 Object-Oriented Application Frameworks · Practical 02 · Group 8**
**Evidence snapshot:** 19 October 2026
**Implementation baseline:** `668be11` (the inherited repository state before the current local increment)
**Implementation commit:** `c4d8d7413618403d8aca5509a935c7ee2aa94e71`
**Release branch:** `sprint3` (report and evidence committed after the implementation)

## Product goal and sprint outcome

TripDump turns scattered travel ideas into one shared, editable plan. A group can collect inspiration, review AI suggestions, agree on activities, organise a calendar and divide expenses without maintaining separate documents for each task.

Sprint 3 develops the earlier prototype and Spring Boot foundation into a coherent local demonstration. The main journey is now: choose a destination from real photographs, create a trip, review a suggested day, save it into the shared itinerary, resolve scheduling issues and inspect the group's expense balances. The increment also improves account access, permission checks and reproducible local setup.

The course describes Sprint 3 as a two-week sprint assessed in Week 11. This record uses the actual evidence snapshot date above; it does not infer calendar start/end dates from the stale Sprint 2 Jira screenshot. The local backlog identifiers below are report identifiers, not invented Jira issue numbers.

## Team contribution and responsibility allocation

Guopeng's UI/UX ownership and Harsh's unit/integration testing contribution are confirmed by the requester. The remaining workstreams below are assigned delivery and review responsibilities for this release. They are not retrospective claims that a named member personally authored every implementation file, nor claims that an assigned review has already occurred. Historical authorship remains attributable through the real commits listed later.

| Team member | Sprint 3 contribution / assigned responsibility | Concrete scope and evidence | Basis |
|---|---|---|---|
| **Guopeng Tan (Tom)** | **UI/UX optimisation and release integration lead** | Overall visual system; responsive workspace and trip flow; destination selection with actual photographs; coherent discovery-to-itinerary journey; report and release integration. See `static/index.html`, `static/style.css`, `static/app.js`, `static/destinations.*` and the screenshot evidence. | UI/UX ownership confirmed by requester; release ownership assigned. Earlier project-plan/Gantt work is recorded in Git. |
| **Harsh Mishra** | **Unit and integration testing; quality review lead** | Service unit tests and controller integration tests; review permission, calendar, duplicate-prevention and financial edge cases; maintain acceptance evidence and defect records. | Testing contribution confirmed by requester and supported by commits `b4db69a` and `880d5ff`. Final release QA ownership assigned. |
| **Abdulrahman Ababneh** | **Interaction and calendar integration reviewer** | Review create/edit trip interactions, day-builder preview, itinerary/calendar consistency, error states and mobile navigation; explain frontend-to-API contracts in the demonstration. | Assigned delivery/review workstream, building on verified frontend prototype commits `5c3f291` and `6f2c16a`. |
| **Harry Hehir** | **Backend, AI and authentication reviewer** | Review controller/service/persistence boundaries, structured AI requests and failure handling, session and email-code authentication, trip access control and input validation. | Assigned delivery/review workstream, building on verified Spring Boot and application implementation history. |
| **Salma Alhusban** | **Product acceptance, collaboration and project coordination lead** | Maintain requirement-to-evidence mapping; review invitation and owner/editor/viewer scenarios; coordinate the backlog, demo narrative, retrospective actions and final acceptance review. | Assigned delivery/review workstream, aligned with the project plan's management and membership role; earlier documentation contributions are recorded in Git. |

**Identification:** The five names are supported by the repository roster, planning document and commit authors. University login names are not student-number SIDs; no unverified student numbers are included.

## Prioritised whole-semester backlog snapshot

**Priority:** P0 = core delivery requirement; P1 = valuable experience improvement; P2 = future deployment or stretch scope.
**State:** Delivered/verified = current implementation plus named evidence; implemented = source is present but the specified final acceptance check is not independently recorded; pending/deferred = not claimed complete. Owners refer to the responsibility allocation above.

The table covers the semester's planning, prototype, core implementation, integration and release work. It is a present-state snapshot, not a substitute for historical Jira activity or a burndown chart.

| ID | User story / deliverable | Priority | Current state | Sprint evolution | Responsible owner | Specific acceptance criteria | Evidence |
|---|---|---|---|---|---|---|---|
| **TD01** | As the team, we need agreed requirements, a layered architecture and a reproducible release. | P0 | Planning delivered; release package prepared | Sprint 0/1 problem definition, prototype and role plan → Sprint 2 Spring Boot foundation → Sprint 3 traceable delivery record | Salma; Guopeng for packaging | Core requirements map to concrete code/evidence; release has source, setup instructions and report; configuration secrets are excluded; final branch/commit identifies the reviewed increment. | Root `readme.md`; `docs/project-planning/`; this record; final Git commit |
| **TD02** | As a traveller, I can access my account securely. | P0 | Delivered/verified locally | Sprint 2 password login → Sprint 3 email-code option and session hardening | Harry | Valid password or valid single-use code creates an authenticated session; login rotates its ID; expired/incorrect codes fail; resend/attempt limits apply; credentials are not returned or logged. | `AuthController`, `AuthService`, `LoginCodeService`; authentication tests; earlier provider delivery check |
| **TD03** | As an organiser, I can create and maintain a trip with valid dates and a budget. | P0 | Delivered/verified | Prototype trip cards → Sprint 2 persisted trips → Sprint 3 validation, real covers and custom destinations | Abdulrahman; Guopeng for UX | A known city receives its matching cover; custom places remain supported; invalid or incomplete date ranges fail; edits persist; only the owner changes trip settings. | `TripService`; `TripDestinationTest`; API scenarios; create-trip screenshot |
| **TD04** | As a group, we can invite members and enforce owner/editor/viewer permissions. | P0 | Delivered/verified | Original collaboration requirement → Sprint 2 membership → Sprint 3 access-control coverage | Salma; Harry for technical review | Only the intended recipient accepts an invitation; a nonmember cannot read a trip; viewers can read but cannot change its content; owner-only changes remain protected. | `MembershipService`; `TripAccessInterceptor`; API role scenarios and access tests |
| **TD05** | As a traveller, I can maintain a shared itinerary and review changes before committing them. | P0 | Delivered/verified | Original collaborative itinerary → Sprint 2 activities and proposals → Sprint 3 reviewed day-building and consistent editing | Abdulrahman | Add/edit/delete/confirm operations persist; day/time/category/duration remain consistent across screens; proposed activities remain distinguishable from confirmed ones. | `TripService`; `CalendarStopEditingTest`; itinerary/calendar browser scenarios |
| **TD06** | As a traveller, I can convert unstructured inspiration into reviewable AI suggestions. | P0 | Delivered/verified for the recorded local scenarios | Original text extraction → Sprint 2 Gemini functionality → Sprint 3 GPT-6 Sol default, structured output and image inputs | Harry; Guopeng for integration | Configured provider returns schema-conforming suggestions; the user reviews them before adding; existing plans survive provider failure; uploaded images are sent as image inputs; failures are visible. | `OpenAiService`; `AiResponseFormat`; `OpenAiServiceTest`; `TripAiFailureTest`; recorded real AI browser run |
| **TD07** | As a traveller, I can inspect and export my trip calendar. | P0 | Delivered/verified | Original calendar export requirement → Sprint 3 month/agenda workspace and editing | Abdulrahman; Harsh for acceptance | Calendar uses persisted itinerary dates; editing updates the same activity; export omits unscheduled/discarded items and preserves tentative/confirmed status, overnight duration and UTF-8 content. | `CalendarService`; `calendar.js`; calendar Java/JS tests; browser/API evidence |
| **TD08** | As a group, we can split expenses fairly and see accurate balances. | P0 | Delivered/verified | Original expense requirement → Sprint 2 ledger → Sprint 3 exact allocation and repayment correction | Harsh | A 100.00 expense divided among three people totals exactly 100.00; selected participants are members; incompatible ledger currency is rejected; repayment changes balances without increasing travel spending. | `ExpenseServiceTest`; API expense scenarios; `demo-expense-evidence.json`; budget screenshot |
| **TD09** | As a developer, I can reproduce the application and validate changes without live service calls in unit tests. | P0 | Delivered/verified locally | Sprint 2 unit/integration foundation and environment friction → Sprint 3 isolated tests, `.env` setup and local persistence | Harsh; Guopeng for release setup | Java/JS suites pass; tests use isolated data and mock external services; documented startup succeeds; local data survives restart; `.env` is ignored and only example configuration is versioned. | `run-local.sh`; `.env.example`; test configuration; `unit-results.json`; JS/API/browser evidence |
| **TD10** | As a traveller, I can use a clear, consistent interface on desktop and phone. | P1 | Delivered/verified at recorded viewports | Sprint 1 interactive prototype → Sprint 2 integrated UI → Sprint 3 full visual/interaction refinement | Guopeng | Main navigation and task actions remain discoverable; destination selection, trip planning and calendar work at desktop width; a 390 px phone viewport has no horizontal overflow. | `index.html`, `style.css`, feature CSS; desktop and mobile screenshots; browser evidence |
| **TD11** | As an undecided traveller, I can search popular places and recognise them from real photographs. | P1 | Delivered/verified | Sprint 3 discovery extension to manual destination entry | Guopeng; Abdulrahman for interaction review | Catalogue exposes 32 countries, 65 cities and 130 attractions; Chinese aliases are searchable; country/city selection is consistent; custom input remains possible; photos carry source/credit/license metadata. | `DestinationService`; `destinations.json`; destination tests; catalogue/HTTP verification; Atlas screenshot |
| **TD12** | As a traveller, I can turn selected attractions into a reviewed day in one action. | P1 | Delivered/verified | Sprint 3 reduction of blank-page planning effort | Abdulrahman; Harry for service review | Selected catalogue attractions preview with a start time and planning buffers; insertion is atomic; repeated selections do not duplicate the same attractions; viewers cannot write. | `TripExperienceService`; starter-pack tests; API and browser day-builder scenarios |
| **TD13** | As a group, we can spot planning problems and carry a concise trip summary. | P1 | Delivered/verified within stated limits | Sprint 3 Trip Pulse and printable brief | Abdulrahman; Salma for product acceptance | An intentional overlap appears in Pulse and disappears when repaired; missing times/unconfirmed activities remain visible; a private print preview summarises the current trip. No booking or real travel-time guarantee is implied. | `trip-experience.js`; Trip Pulse unit/browser checks; conflict and brief screenshots |
| **TD14** | As a group, we can discuss ideas and vote on proposed activities. | P1 | Implemented; final focused voting/chat acceptance review assigned | Original shared decision requirement → Sprint 2 voting/chat/friend features retained | Salma; Abdulrahman for interaction review | A permitted member can add/remove their vote and inspect the count; member conversation is scoped to the trip; friend/invitation interactions respect the intended participants. | `VoteService`; chat/friend models and endpoints; existing friendship tests; final review checklist |
| **TD15** | As the team, we can deploy a repeatable hosted version beyond the local demonstration. | P2 | Pending; local runtime only is evidenced | Sprint 2 hosting evaluation EPG8-20 was To Do → not asserted complete in Sprint 3 | Harry; Salma for decision tracking | Select and document a host; configure HTTPS, production database, private secrets and demo-data policy; record deployment and recovery verification before claiming a public release. | Sprint 2 PDF p5; current local README; no public deployment evidence |
| **TD16** | As a traveller, I could later obtain live availability, optimised routes and automatic external-calendar updates. | P2 | Deferred stretch scope | Original proposal identified advanced integrations as optional | Salma for prioritisation; Harry for feasibility | Before implementation, define provider, costs, permission/data boundaries and measurable acceptance tests. Current `.ics` export and curated planning buffers must not be described as live sync or route optimisation. | Original scope in root README; current feature-boundary documentation |

## Requirement and evidence summary

- **Functional core:** authentication, shared trips, memberships, itinerary management, AI-assisted parsing, expense splitting and calendar export are represented by the P0 backlog above. Voting and discussion remain part of the implemented collaborative feature set, with a focused final review explicitly assigned.
- **Maintainability:** the application keeps controllers, services, repositories and entities separate. The recorded verification bundle contains **136 Java tests**, **14 JavaScript tests**, **19 API scenarios** and **14 browser scenarios**, all passing in the saved 19 October run. Fresh release checks are separately recorded in `output/sprint3/evidence/verification-summary.json`: 136 Java tests, 14 JavaScript tests and 19 API checks passed, including two cleanup checks. This fresh run did not call live AI or email providers.
- **Security implementation correction:** Sprint 2's prose described JWT authentication. The current application actually uses **server-side HTTP sessions**, BCrypt password hashes, login session-ID rotation and membership/role checks. This report supersedes the earlier JWT description; it does not claim a stateless JWT implementation.
- **Usability evidence:** screenshots document the Atlas, creation picker, day preview, itinerary/calendar, conflict feedback, AI review, map, expenses and phone layout. Screenshots support the walkthrough; they do not replace executable checks.
- **External dependencies:** catalogue photo links were checked for availability and attribution; this was not a complete manual image-by-image visual audit. The recorded AI browser scenario made a real request. The automated Java/API suite does not send email or incur model usage. Email delivery was checked earlier and was not resent for the browser evidence run.

## Evidence-based retrospective

These observations derive from the implementation, previous Sprint 2 retrospective and saved test evidence. They are not fabricated meeting minutes or a claim of a team vote.

### What worked

1. **A complete planning journey now replaces isolated features.** Real-photo discovery, reviewed starter packs, itinerary/calendar consistency and live conflict feedback let the demonstration show a continuous user outcome.
2. **Earlier configuration friction has a concrete resolution.** Sprint 2 identified database and secret-configuration differences. The documented Java 21 launcher, environment example, ignored local secrets and persistent local H2 profile now support a repeatable local start.
3. **Regression protection expands beyond happy paths.** Tests cover session/permission failures, malformed AI output, duplicate starter packs, overnight/calendar boundaries and exact expense allocation. API evidence uses independent owner/editor/viewer sessions.
4. **AI remains reviewable.** Structured responses and a review step preserve the user's control over suggestions. Provider errors do not masquerade as a completed plan.

### Challenges and concrete follow-up

| Observation / challenge | Action and owner | Status |
|---|---|---|
| Local setup previously differed between developers and risked secret exposure. | Guopeng maintains `.env.example`, the ignored private `.env`, startup instructions and local database configuration; Harsh verifies a clean setup. | Implementation resolution observed; fresh-machine review assigned. |
| UI fields previously required a user to start with an empty form and manual destination text. | Guopeng added searchable, visual destination selection with a custom-place escape path; Abdulrahman reviews keyboard/mobile interactions. | Implemented; desktop/390 px evidence recorded; additional accessibility review assigned. |
| A split total could lose a smallest currency unit; repayments could distort reported travel spend. | Harsh owns acceptance criteria for exact remainder allocation and separate repayment effects. | Code correction and regression/API evidence recorded. |
| External AI, email and remote photo availability can fail independently of the application. | Harry reviews clear failure paths; document required provider configuration; consider photo caching and shared OTP storage for a future hosted deployment. | Local failure handling implemented; production resilience work proposed. |
| Recorded implementation and Sprint 2 authentication prose diverged. | Harry reviews the session-authentication description; Salma updates requirement/evidence mapping. | Corrected in this delivery record; broader document consistency review assigned. |
| Historical Jira progress, meeting records and individual review sign-off are incomplete in the supplied evidence. | Salma reconciles this snapshot with the real board and collects each member's review/contribution confirmation before submission. | Assigned; no historical burndown, attendance or approval is invented. |
| A local demo is not a hosted production release. | Harry prepares a deployment recommendation; Salma prioritises it against remaining course work. | Pending; hosting is explicitly outside the verified local release claim. |

### Final review and Q&A allocation

- Guopeng explains the user journey, responsive design choices and release setup.
- Abdulrahman explains UI state, frontend/API contracts, itinerary/calendar synchronisation and the day-builder preview.
- Harry explains Spring Boot layering, provider abstraction, structured AI validation, sessions and access enforcement.
- Harsh explains unit versus integration coverage, isolated test dependencies, permission cases and exact financial arithmetic.
- Salma explains backlog priorities, collaborative roles, acceptance evidence, remaining work and retrospective actions.

Each member should also understand the complete application and the main trade-offs. These allocations prepare the team for Q&A; they do not assert that a rehearsal or review meeting has already taken place.

## Historical contribution references

The following references are real repository commits. They establish previous contributions without attributing the current local increment retrospectively.

| Member | Commit | Recorded change |
|---|---|---|
| Guopeng Tan | `1b213d267fddb0738d35a70c3e6d5d58befddb0c` | Added project role allocation and plan. |
| Guopeng Tan | `2d84295217f89e92bff7b7ae4481765b42b13ce7` | Added project Gantt chart. |
| Abdulrahman Ababneh | `5c3f29134d256290268939253d4e1e98e096183c` | Added interactive React frontend demo component. |
| Abdulrahman Ababneh | `6f2c16a` | Added frontend demo styles. |
| Harry Hehir | `e1a1d9b` | Added Spring Boot application. |
| Harry Hehir | `801d474` | Integrated application functionality including AI, chat, budgets and permissions. |
| Harry Hehir | `dd49fe9` | Expanded itinerary/AI workflow and map support. |
| Harsh Mishra | `b4db69a799a7fa50e28cc236e743de3fc47a1299` | Added service unit tests and REST controller integration tests. |
| Harsh Mishra | `880d5ff` | Aligned the self-friending test with the expected exception. |
| Salma Alhusban (`salh0396`) | `37cd495` | Updated README with team members and features. |
| Salma Alhusban (`salh0396`) | `ca8d528` | Added README titles. |

The pre-increment repository HEAD is `668be11`. Implementation commit `c4d8d7413618403d8aca5509a935c7ee2aa94e71` packages the Sprint 3 application and tests. The subsequent report/evidence commit on `sprint3` completes the submission bundle; use `git log -2 sprint3` to inspect both commits.

## Source and evidence index

- **Course requirements:** supplied `ELEC5619-Lab9.pdf`, pp. 1–2; `ELEC5619-Lab7 (1).pdf`, pp. 3–4. Sprint 3 requires a clear prioritised backlog covering semester tasks, individual contribution evidence, a short retrospective and team Q&A. The provided instructions do not require screenshots, a page count or a word count.
- **Sprint 2 baseline:** supplied `TRIPDUMP_SPRINT2 (1).pdf`, pp. 1–3 requirements, pp. 4–5 historical Jira screenshots, p. 6 retrospective. The old board screenshot is not current Sprint 3 status evidence.
- **Planning:** repository `docs/project-planning/EPG8-11_Project_Plan_v0.2.md` and `Sprint01_Retrospective.md`; the role plan explicitly allows reallocation as the project develops.
- **Implementation and runtime:** `TripDump/readme.md`; `src/main/java/com/example/demo/`; `src/main/resources/static/`; `src/test/`.
- **Independent package startup:** `output/sprint3/evidence/clean-package-startup.json` records successful Java 21 JAR startup from an empty temporary directory with a fresh in-memory database and no external API keys. Password login and the three seeded trips worked. This verifies the packaged artifact, not a fresh clone/dependency download.
- **Fresh release verification:** `output/sprint3/evidence/verification-summary.json`, `java-tests-and-build.json`, `javascript-tests.txt`, `api-scenarios.json` and `browser-capture-manifest.json`.
- **Saved verification:** `output/report/unit-results.json`, `javascript-test-results.txt`, `api-results.json`, `browser-results.json`, `demo-expense-evidence.json`.
- **Screenshots:** `output/report/assets/` and the final Sprint 3 report evidence directory, where present.
- **Photo provenance:** `docs/destination-library.md`, `docs/destination-photo-verification.json`, `src/main/resources/static/data/destinations.json`.

No Jira updates, team approvals, historical daily progress measurements or public deployment are asserted without supporting evidence.
