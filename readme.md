# TripDump

**ELEC5619 Object-Oriented Application Frameworks · Group 8 · Semester 2, 2026**

TripDump is a collaborative travel planner for discovering destinations, building shared itineraries, getting AI suggestions, managing calendars, and splitting trip expenses.

## Run the application

**Requirements:** Java 21 and an internet connection for the first Gradle download. No separate Gradle or database installation is required.

1. Clone the repository and open a terminal in the `TripDump/` directory (inside the repository).
2. Copy `.env.example` to `.env`.
3. Add the provided API credentials to `.env` if you want to test AI suggestions or email-code login.
4. Start the application using the instructions for your operating system below.
5. Open **http://localhost:8080**.

### Windows PowerShell

Run these commands from `TripDump/`:

```powershell
Copy-Item .env.example .env
notepad .env
```

After saving `.env`, load its settings and start Spring Boot:

```powershell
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

From `TripDump/`:

```bash
cp .env.example .env
# Edit .env to supply API credentials, if testing those features.
bash run-local.sh
```

The launcher reads `.env` automatically. Stop the server using **Ctrl+C**.

## Demo login

For a new local database, the supplied environment template sets `DEMO_DATA=true`. Choose **Sign in with a password → Try the demo account**:

- **Email:** `abdul@example.com`
- **Password:** `Demo1234`

The demo account works without external API credentials. Trip data is saved to a local H2 database and persists between restarts.

## AI and email configuration

Edit `TripDump/.env` to use the team's supplied credentials:

```dotenv
AI_PROVIDER=openai
OPENAI_MODEL=gpt-6-sol
OPENAI_API_KEY=YOUR_TEAM_OPENAI_KEY
RESEND_API_KEY=YOUR_TEAM_RESEND_KEY
RESEND_FROM='TripDump <uni-proj@bittool.ai>'
PORT=8080
DEMO_DATA=true
```

Replace the two `YOUR_TEAM_..._KEY` placeholders with the credentials provided by the team. Restart the server after editing `.env`. OpenAI powers the AI suggestions; Resend enables email-code login. **Core features and the demo password login work without either key.**

The `.env` file is ignored by Git and is not included in the repository. For live provider testing, use the team's credentials supplied separately.

## Main features

- Destination discovery and a shared, day-by-day itinerary
- AI-assisted suggestions and image input
- Trip members, invitations, discussions, and permissions
- Calendar views and `.ics` export
- Group expenses, balances, and repayments

## Run tests

From `TripDump/` with Java 21:

**Windows PowerShell:**

```powershell
.\gradlew.bat test
```

**macOS / Linux / Git Bash:**

```bash
bash ./gradlew test
```

## Troubleshooting

- **Java error:** Run `java -version` and confirm Java 21 is active.
- **Port in use:** Change `PORT` in `.env` and open the corresponding localhost address.
- **AI or email unavailable:** Check the corresponding key and restart the application. For email delivery, the sender must be authorised by the team's Resend account.
- **Windows `bash` / WSL error:** Use the PowerShell startup commands above instead of `bash run-local.sh`.
- **Missing demo data:** Confirm `DEMO_DATA=true`. Demo seeding occurs on a fresh database.

TripDump uses Java 21, Spring Boot, vanilla JavaScript, and an embedded persistent H2 database.
