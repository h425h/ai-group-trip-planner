# TripDump

**ELEC5619 Object-Oriented Application Frameworks — Practical 02, Group 8 — Semester 2, 2026**

TripDump is a collaborative travel planner for discovering destinations, organising a shared itinerary, using AI-assisted suggestions, coordinating trip members, and tracking expenses.

## Quick start (markers)

**Requirements:** JDK **21** (`java -version`), an internet connection for the initial Gradle download and online services, and a browser. **No separate Gradle or database installation is needed.** Open the extracted submission in your IDE, then open a terminal at the **repository root**; the commands below enter `TripDump/`.

The application uses `TripDump/.env` for configuration. **If the submission already includes `.env`, keep it**: do not replace it with the empty template. If it is missing, create it from `.env.example`; the demo password login and core planning still work without API keys.

### Windows (PowerShell)

```powershell
cd TripDump
if (-not (Test-Path .env)) { Copy-Item .env.example .env }

# Load .env into this PowerShell process before launching Gradle.
Get-Content .env | ForEach-Object {
    if ($_ -match '^\s*([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
        $key = $matches[1]
        $value = $matches[2].Trim().Trim("'").Trim('"')
        [Environment]::SetEnvironmentVariable($key, $value, 'Process')
    }
}

.\gradlew.bat bootRun
```

### macOS / Linux / Git Bash

```bash
cd TripDump
[ -f .env ] || cp .env.example .env
bash run-local.sh
```

Open **http://localhost:8080** when the server has started. Leave the terminal open while using TripDump; press **Ctrl+C** to stop it. The default database is a persistent local **H2** database (`TripDump/data/tripdump.mv.db`). If port 8080 is unavailable, set `PORT` in `.env` and open that port instead.

### Demo login

With `DEMO_DATA=true` (the default template setting) and a fresh local database, choose **Sign in with a password → Try the demo account**.

- **Email:** `abdul@example.com`
- **Password:** `Demo1234`

## OpenAI and email configuration

The `.env` settings used by the project are:

```dotenv
AI_PROVIDER=openai
OPENAI_MODEL=gpt-6-sol
OPENAI_API_KEY=YOUR_OPENAI_API_KEY
RESEND_API_KEY=YOUR_RESEND_API_KEY
RESEND_FROM='TripDump <uni-proj@bittool.ai>'
PORT=8080
DEMO_DATA=true
```

If `.env` was supplied as part of the demonstration package, its configured keys are loaded automatically by the launch instructions above. Otherwise, enter authorised OpenAI and Resend keys in `.env` and restart the application. **OpenAI** enables AI-assisted planning and image-based suggestions; **Resend** enables email-code login, subject to the configured sender's permissions. Password-based demo login and the core travel-planning features do not require either provider.

## Working functionality

- **Accounts:** password sign-in, optional email-code sign-in and password recovery, session-based authentication.
- **Trips and destinations:** browse and search a destination atlas, select or customise destinations, create/edit trips, and work with multiple cities.
- **Itineraries:** add, edit, reorder, schedule, vote on, and manage activities; review activity status and planning conflicts.
- **AI assistance:** request, review, and selectively accept AI-generated itinerary suggestions; supported image-based inputs; provider error handling.
- **Collaboration:** invitations, shared discussions, and owner/editor/viewer permissions.
- **Calendar:** monthly and agenda views, activity editing and filtering, and `.ics` calendar export.
- **Maps and travel materials:** destination photographs, location views, and printable travel briefs.
- **Expenses:** enter shared expenses, choose custom shares, track balances, and record repayments with exact amount allocation.
- **Persistence:** local H2 database keeps trip data across application restarts; PostgreSQL is supported through configuration.

## Libraries, frameworks, and versions

The versions below come from the project's `TripDump/build.gradle`. Dependencies without an explicit version are **managed by the Spring Boot 4.1.1 dependency-management BOM**, so Gradle resolves the matching individual library versions. The resolved version list can be generated with the command below.

| Dependency / tool | Version | Purpose |
| --- | --- | --- |
| Java (JDK) | **21** | Application language/runtime |
| Spring Boot Gradle plugin and starters | **4.1.1** | Web MVC, JPA persistence, actuator, testing |
| Spring dependency-management Gradle plugin | **1.1.7** | Managed dependency versions |
| jsoup (`org.jsoup:jsoup`) | **1.18.1** | HTML parsing |
| Spring Security Crypto (`spring-security-crypto`) | Managed by Boot **4.1.1** | Password hashing |
| Spring Data JPA / Hibernate | Managed by Boot **4.1.1** | Data persistence |
| H2 (`com.h2database:h2`) | Managed by Boot **4.1.1** | Default local database |
| PostgreSQL JDBC driver (`org.postgresql:postgresql`) | Managed by Boot **4.1.1** | Optional PostgreSQL database |
| Project Lombok (`org.projectlombok:lombok`) | Managed by Boot **4.1.1** | Java boilerplate generation |
| Spring Boot test starters (Actuator, Data JPA, Web MVC, core) | **4.1.1** | Automated tests |
| JUnit Platform launcher | Managed by Boot **4.1.1** | Test execution |
| HTML, CSS, vanilla JavaScript | Browser-native (no frontend framework) | Frontend |

**Complete dependency/version inventory:** From `TripDump/`, run the commands below to list the exact resolved artifact versions (including transitive libraries). `build.gradle` is the authoritative list of directly declared dependencies.

**Windows:**

```powershell
.\gradlew.bat dependencies --configuration runtimeClasspath
.\gradlew.bat dependencies --configuration testRuntimeClasspath
```

**macOS/Linux:**

```bash
bash ./gradlew dependencies --configuration runtimeClasspath
bash ./gradlew dependencies --configuration testRuntimeClasspath
```

## Run tests

From `TripDump/` with Java 21:

```powershell
# Windows
.\gradlew.bat test
```

```bash
# macOS/Linux
bash ./gradlew test
```

## Troubleshooting

- **`bash` fails on Windows with a WSL error:** Use the Windows PowerShell launch instructions above.
- **Incorrect Java version:** Run `java -version` and select JDK 21 in your terminal/IDE.
- **AI/email unavailable:** Check the corresponding `.env` values and restart the server; the API accounts need valid access.
- **No demo account:** Use `DEMO_DATA=true` with a fresh local database. Existing data is not automatically replaced.

## API credentials for markers

The following team credentials are provided for assessment.
Copy these settings into `TripDump/.env`.

~~~dotenv
AI_PROVIDER=openai
OPENAI_MODEL=gpt-6-sol
OPENAI_API_KEY=your-openai-api-key
RESEND_API_KEY=your-resend-api-key
RESEND_FROM='TripDump <uni-proj@bittool.ai>'
DEMO_DATA=true
PORT=8080
~~~

## Unit Test Coverage

The JUnit tests and JaCoCo coverage report are included in this submission.
Open the [HTML coverage report](TripDump/docs/coverage/html/index.html) to inspect instruction and branch coverage.
