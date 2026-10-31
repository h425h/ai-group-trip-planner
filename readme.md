# TripDump

**ELEC5619 Object-Oriented Application Frameworks · Practical 02, Group 8 · Semester 2, 2026**

TripDump is a collaborative travel planner that turns scattered travel ideas into a shared itinerary. Travellers can discover destinations, review AI suggestions, coordinate activities with friends, see their schedule on a calendar and map, and split trip expenses.

## Sprint 3 delivery

The repository contains the Sprint 3 implementation, automated tests, local acceptance evidence and demonstration screenshots. See the [Sprint 3 final report](TripDump/output/pdf/TRIPDUMP_SPRINT3.pdf) for the sprint review, team responsibilities and core user journeys.

The main journey is **discover a destination → create a trip → review and schedule activities → collaborate → track expenses → take the plan with you**.

| Area | Delivered functionality |
| --- | --- |
| Destination discovery | Searchable Travel Atlas with 32 countries, 65 cities, 130 attractions and 192 distinct attributed photographs; English/Chinese aliases, custom destinations and multi-city suggestions. |
| Planning | Day-by-day itinerary, reviewed attraction starter packs, duplicate protection, activity status and voting, maps, and Trip Pulse checks for conflicts and incomplete plans. |
| AI assistance | GPT-6 Sol through the OpenAI Responses API by default; structured text and image suggestions reviewed before adding them to the itinerary. Gemini and Groq remain optional providers. |
| Collaboration | Trip invitations, member roles, shared discussions, and server-side owner/editor/viewer access checks. |
| Calendar | Month and agenda views, activity editing, category filters and downloadable `.ics` files. |
| Expenses | Shared expenses, exact allocation of currency remainder units, member balances and repayments that do not inflate trip spending. |
| Access and presentation | Password or emailed-code login, responsive interface, real destination covers and a printable private travel brief. |

Calendar export is a file download rather than live external synchronisation. Attraction durations and planning buffers are suggestions; booking, live pricing and route-time guarantees are outside the delivered scope. Images are hosted remotely. The application currently runs locally; it is not a production deployment.

## Run locally

The Spring Boot application is in [`TripDump/`](TripDump/). Install **Java 21**, then run:

```bash
cd TripDump
cp .env.example .env
bash run-local.sh
```

Open [http://localhost:8080](http://localhost:8080). The first launch downloads Gradle and dependencies. The checked-in Gradle wrapper is used; a separate Gradle installation is unnecessary.

The [environment template](TripDump/.env.example) enables sample data. For the seeded demo, choose password login and use `abdul@example.com` / `Demo1234`. Core planning and password login work without external API keys. Add your own OpenAI and Resend settings to the private `.env` file to enable AI and email-code delivery; a verified Resend sender domain is needed for unrestricted recipients.

Local data persists in `TripDump/data/tripdump.mv.db`. Environment files, runtime databases, uploads and logs are excluded from Git. Set `DEMO_DATA=false` for a clean installation. See the [development guide](TripDump/readme.md) and [local launcher](TripDump/run-local.sh) for configuration, provider behaviour and PostgreSQL options.

## Architecture

| Layer | Implementation |
| --- | --- |
| Frontend | HTML, CSS and vanilla JavaScript; browser modules communicate with JSON REST endpoints. |
| Backend | Java 21, Spring Boot 4.1.1, Spring MVC controllers, service-layer business logic, and Spring Data JPA repositories. |
| Persistence | Hibernate with persistent H2 by default; PostgreSQL can be configured using environment variables. |
| Authentication | Server-side `HttpSession`, BCrypt password hashes, email-code challenges and session-ID rotation. Trip membership is enforced by a request interceptor and service checks. |
| External services | Server-side OpenAI Responses requests and Resend email delivery; Wikimedia-sourced destination metadata and attributed photographs. |
| Build and verification | Gradle wrapper, JUnit/Spring tests, Node.js tests and local API acceptance scenarios. |

Controllers, services, domain entities and repositories separate HTTP handling, business rules and persistence. API credentials remain on the server. Email challenges are held in memory and expire on restart; a multi-instance deployment would need shared challenge and rate-limit storage.

## Verification and evidence

With Java 21 active, run from `TripDump/`:

```bash
bash ./gradlew test bootJar
node --test src/test/js/*.test.*
node --check src/main/resources/static/app.js
```

With the demo-enabled server running, use Python 3 to exercise local API scenarios:

```bash
python3 scripts/smoke_scenarios.py
```

The API checks use separate demo sessions and remove only the temporary trips they create. Automated tests use mocked external services; the smoke scenarios do not send email or call AI providers.

- [Sprint 3 final report](TripDump/output/pdf/TRIPDUMP_SPRINT3.pdf)
- [English Sprint 3 screenshot gallery](TripDump/output/sprint3/index.html)
- [Fresh release verification](TripDump/output/sprint3/evidence/verification-summary.json) and [API acceptance evidence](TripDump/output/sprint3/evidence/api-scenarios.json)
- [Earlier browser acceptance evidence](TripDump/output/report/browser-results.json) and [product experience gallery](TripDump/output/report/index.html)
- [Destination sources and photo verification](TripDump/docs/destination-library.md)
- [Earlier project planning](docs/project-planning/README.md)

The earlier planning documents are historical records. The Sydney showcase in the screenshots is a local demonstration fixture; a fresh demo database seeds Tokyo, Athens and Adelaide.

## Team and Sprint 3 responsibilities

The table distinguishes confirmed contributions from the delivery and review responsibilities allocated for Sprint 3. An allocated responsibility is not a claim of exclusive historical code authorship or individual Git commits.

| Member | Sprint 3 responsibility | Basis |
| --- | --- | --- |
| Guopeng Tan (Tom) | Overall UI/UX redesign, visual destination discovery, responsive user journeys and demonstration presentation. | Confirmed UI/UX contribution. |
| Harsh Mishra | Unit and integration testing, regression checks and verification of critical user scenarios. | Confirmed testing contribution. |
| Abdulrahman Ababneh | Application integration review, frontend/API consistency and end-to-end demonstration readiness. | Allocated delivery/review responsibility. |
| Harry Hehir | Backend review covering authentication, permissions, persistence and service behaviour. | Allocated delivery/review responsibility. |
| Salma Alhusban | Sprint coordination, requirements traceability, acceptance review and report consolidation. | Allocated delivery/review responsibility. |

TripDump is an academic project at The University of Sydney. The project addresses the coordination overhead of managing group travel across chats, spreadsheets, booking sites, notes and calendars.
