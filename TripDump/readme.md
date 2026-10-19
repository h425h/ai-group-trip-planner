# TripDump — local development

Java 21 / Spring Boot 4.1.1, a vanilla JavaScript frontend, and a persistent local H2 database. PostgreSQL remains supported.

## Run locally

1. Install Java 21 (the launch script finds it automatically on macOS).
2. Copy `.env.example` to `.env` and enter your API keys. Keep `.env` private; it is ignored by Git.
3. From this directory run:

```bash
bash run-local.sh
```

Open <http://localhost:8080>. Data is saved in `data/tripdump.mv.db`, so trips survive restarts. The server listens on the loopback interface by default. The first launch downloads Gradle and dependencies.

With `DEMO_DATA=true`, the initial database includes sample trips and activities. Use **Sign in with a password → Try the demo account**, then **Log in**:

- Email: `abdul@example.com`
- Password: `Demo1234`

Demo seeding is disabled by default unless explicitly enabled in the environment. Set `DEMO_DATA=false` for a clean non-demo installation.

## AI

`AI_PROVIDER=openai` and `OPENAI_MODEL=gpt-6-sol` are the defaults. Set `OPENAI_API_KEY` on the server. Requests use the OpenAI Responses API, strict structured output and `store: false`; uploaded images are sent as image inputs. Gemini/Groq remain optional. The account preferences show which providers are configured.

AI suggestions can be reviewed before adding them to the itinerary. Provider failures return actionable errors and preserve existing plans; they are never represented as successful AI output. Provider status indicates configuration, while request success verifies actual access.

## Email-code login

Set `RESEND_API_KEY` and `RESEND_FROM='TripDump <login@your-verified-domain>'`. The Resend sender domain must be verified to send to arbitrary recipients. `onboarding@resend.dev` is a testing fallback with Resend recipient restrictions.

Enter an email address, request a six-digit code, then verify it to sign in. New accounts are created only after successful verification. Codes expire after ten minutes, work once, are bound to an email, and allow five incorrect attempts. Resends have a 60-second cooldown, with hourly limits per email and client IP. Codes are held as salted hashes in memory, so restarting the server invalidates pending codes; scale-out deployments should move challenges and rate limits to a shared store. Codes and credentials are not logged or returned by the API.

Existing password login remains supported. Login rotates the session ID. An unverified password is invalidated when its account is claimed using passwordless login unless verification belongs to the original signup session. Sign-in emails are read-only in account preferences.

## Calendar

Open **Calendar** in the workspace sidebar and choose a trip, or select the **Calendar** tab inside a trip. Month and agenda views use the existing persisted itinerary, with category filters, today/month navigation and per-day activity details. Add, edit, move, confirm or delete activities. Viewer members can browse but cannot edit. Exact dates come from the trip date range; older trips with only display dates show a notice to confirm dates. Times are local to the destination.

Export `.ics` for Apple Calendar, Google Calendar or Outlook. This is a downloadable calendar file, not a live external calendar sync. Exports exclude unscheduled/discarded items, include tentative/confirmed status, and handle overnight events and UTF-8 text correctly.

## Configuration

See `.env.example`. Optional database variables: `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`. For PostgreSQL use a JDBC URL such as `jdbc:postgresql://localhost:5432/tripdump`. Use `SERVER_ADDRESS`, `PORT`, and `COOKIE_SECURE` when configuring a separate deployment. Production requires HTTPS, private credentials and demo data disabled.

## Verification

```bash
# Java 21 must be active
bash ./gradlew test bootJar
node --test src/test/js/*.test.*
node --check src/main/resources/static/app.js
```

Tests cover structured OpenAI requests/errors/images, AI failure recovery, email-code verification and rate limits, session rotation, trip permissions, calendar export, date boundaries, overnight activities, and activity editing. Tests use an isolated in-memory database and mocked external APIs; they do not send real email or incur AI usage.

Official API references: [GPT-6 Sol](https://developers.openai.com/api/docs/models/gpt-6-sol), [Resend send email](https://resend.com/docs/api-reference/emails/send-email).

## Sprint 3 submission

- Final English report: [TRIPDUMP_SPRINT3.pdf](output/pdf/TRIPDUMP_SPRINT3.pdf)
- Backlog, contribution evidence and retrospective: [delivery record](docs/sprint3-delivery.md)
- Fresh release verification: [verification-summary.json](output/sprint3/evidence/verification-summary.json)
- English screenshot evidence: [original-size gallery](output/sprint3/index.html)

The release verification recorded 136 passing Java tests, 14 passing JavaScript tests and 19 passing API checks (including two cleanup checks). The fresh automated run did not call AI or email providers. Earlier real provider and browser checks are identified separately in the report.

Rebuild the English report from its source with Python 3:

```bash
python3 -m pip install -r scripts/requirements-reports.txt
python3 scripts/build_sprint3_report.py
```

The report uses portable built-in fonts and the checked-in evidence/screenshots. PDF rendering tools are only needed to visually re-check the generated pages, not to run the app.


## Destination discovery and experience report (19 October 2026)

The Travel Atlas contains 32 countries, 65 cities and 130 curated attractions with 192 distinct attributed destination photographs. Create/Edit Trip support country search, city photo cards, Chinese aliases, custom destinations and multi-city suggestions. Known destinations get their own real cover; custom places start with a neutral cover and accept uploads.

Discover & plan provides a reviewed day builder with 30-minute planning buffers, duplicate protection, live Trip Pulse checks and a printable private travel brief. It writes proposed activities into the same itinerary and calendar. Suggestions are not booking availability or transport-time guarantees.

Expense shares preserve the exact currency amount, including remainder units. A ledger uses one currency, and repayments affect member balances without inflating travel spending.

- Product and screenshot report: `output/pdf/tripdump-experience-report.pdf`
- Full-size screenshot gallery: `output/report/index.html`
- API acceptance evidence: `output/report/api-results.json`
- Browser acceptance evidence: `output/report/browser-results.json`
- Catalog provenance and refresh: `docs/destination-library.md`
- Photo availability evidence: `docs/destination-photo-verification.json`

Re-run local API scenarios with `python3 scripts/smoke_scenarios.py` after starting the app. The script uses seeded demo accounts and only removes its own temporary QA trips; it does not call email or AI services. Run JS checks with `node --test src/test/js/*.test.*`. The retained local Sydney demo trip contains three members, four activities and an exact three-way expense split for hands-on review; it is a screenshot fixture and is not recreated by the fresh-database initializer.
