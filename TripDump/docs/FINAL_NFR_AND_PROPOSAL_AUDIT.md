# TripDump: final NFR verification and proposal deviations

This is an **evidence worksheet**, not a certification that the system meets all targets. Use the submitted proposal's section 2.2 (page 6) as the reference. Keep results, screenshots and test reports from your own machine; do not substitute estimates for measurements.

## Automated commands (Windows, from the `TripDump` directory)

1. Stop the running TripDump server using `Ctrl+C` in its terminal.
2. Stop Gradle and clean only generated outputs:

```powershell
.\gradlew.bat --stop
Remove-Item -Recurse -Force .\build -ErrorAction SilentlyContinue
.\gradlew.bat test
```

3. Or run **one complete automated sweep** (standard Java tests, full workload benchmark, JavaScript tests, Git whitespace checks):

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\final-checks.ps1
```

The script stops Gradle daemons, deletes only generated `build` files, and uses no API keys. Stop a running TripDump server first. The benchmark can also run separately:

```powershell
.\gradlew.bat nfrFullTest --console=plain
```

This opt-in benchmark creates **20 distinct verified test users**, **100 trips**, **100 activities per trip (10,000 total)** in its **own in-memory H2 database**, and runs two separate sets of 400 concurrent requests with 20 independent authenticated clients. It uses a random local server port and will not alter your normal `data/tripdump` database or GitHub branches. It records the measured p95 for `GET /api/trips` and `GET /api/trips/{id}` (100-stop response), the hardware profile, throughput and HTTP errors. Results depend on the computer and should be reported with system specifications. On slower hardware the 500 ms target may not be met; document the actual value rather than altering results.

### Previous lightweight benchmark (31 October 2026)

The team observed **20 distinct sessions of the same demo account**, 400 requests and zero errors, mean **18.4 ms**, p95 **51.1 ms**, maximum **129.4 ms**, throughput **978.9 req/s** for `GET /api/trips`. That smoke test **does not** satisfy the proposal's 20-distinct-user, 100-trip, 100-activities-per-trip workload. Record the separate full benchmark result below.

- Full test date and machine (CPU/RAM/Windows/Java):
- 20 distinct users and 100-trip / 10,000-activity setup confirmed:
- `/api/trips`: p95, errors, throughput:
- `/api/trips/{id}` (100 activities): p95, errors, throughput:
- Result versus proposed non-AI p95 under 500 ms:

## Remaining manual NFR checks

**Privacy** — Use an upload URL copied from a trip. Signed out: `401`; member: image loads; signed-in non-member: denied; removed member: denied after removal. Also try accessing a trip via `/api/trips/{id}` as a stranger; expect `403` or a non-disclosing denial. A logged-out case and an authorised-member (Maya) case were observed on 31 October; outsider and removed-member flows need separate evidence.

**Mobile responsiveness** — This means **the website in a mobile phone browser**, not a native mobile app. In Chrome DevTools (`F12` -> Toggle device toolbar, `Ctrl+Shift+M`), test widths **375 px** and **768 px**, then desktop. Confirm navigation, create-trip form, inviting, itinerary, calendar, budget and AI preview can all be operated without unreadable text, clipped controls or horizontal scrolling. Record screenshots. Target for ordinary page interactions: under **2 seconds** under the documented local test conditions.

**Usability** — Time a new tester starting from the welcome screen, creating a trip and inviting a valid email. Proposal: under **2 minutes** without instructions. New code rejects malformed invitations, reserves owner-only inviting, permits well-formed emails not yet registered, and lets first-time email-code users choose a display name; browser-check all of these.

**AI reliability** — Send representative inputs up to **2,000 characters**. Record the elapsed time of 10 representative text-parsing requests; proposal target **10 seconds**. Simulate provider 429, 500 and timeout; verify an understandable error, a retry option and that the original input is preserved. Provider HTTP timeout is **30 seconds**, but full UI timing under network faults is not yet measured.

**Security** — Run tests, check password reset and login rate limits, session revocation, CSRF rejection, owner/editor/viewer permissions, and upload authorization. Confirm `.env`, `application.properties`, and API secrets are not Git-tracked: `git ls-files | Select-String '\.env$|application\.properties$|api[_-]?key'` (inspect matches; do not post secrets).

**Reliability and maintainability** — Confirm expense splitting, repayments, itinerary ordering, AI preview non-duplication, source traceability, calendar export and two-person membership. Capture the Java and JS test reports, plus pull-request review evidence. Check that H2 local startup works; **do not claim MySQL/Docker deployment** unless separately demonstrated.

## Proposal-to-final change log (include in final report)

- **FR1:** Server-side session auth replaces proposed JWT. Defend with tokenised CSRF protection, session rotation/revocation, protected cookies, login throttling and tests. This is an architectural deviation, not JWT equivalence by default.
- **Frontend:** Spring Boot-served HTML/CSS/JavaScript replaces the proposed React UI. Report the actual implementation.
- **FR7:** Persistent up/down activity ordering instead of drag-and-drop; satisfies reordering.
- **FR9:** AI quick actions provide reviewable suggestions; confirmed/voted activities are protected; no duplicate insertion.
- **FR14:** Explicit repayment ledger replaces one-click mark-settled behaviour; totals remain historical, balances reflect payments.
- **FR18:** Generated itinerary proposals retain the source inspiration reference.
- **FR19:** Equal and custom shares validated to sum precisely to the expense amount.
- **Invitations:** Owner-only Editor/Viewer invitations; valid email format required, even if recipient not registered yet. **Creating a pending invitation does not itself prove an email was delivered**; report actual delivery functionality accurately.
- **Travel Atlas:** Developer-curated collection rather than a comprehensive destination database.
- **Deployment:** H2 used locally. Production database and containerization need evidence if claimed.

## Final sign-off

- [ ] Normal Gradle suite passed after final patch
- [ ] Full 20-user, 100-trip, 10,000-stop benchmark recorded
- [ ] Email-name creation, invalid invitation, existing-invite and role scenarios browser-tested
- [ ] Logged-out, member and non-member upload access tested
- [ ] Mobile widths (375 px, 768 px) and desktop browser checks recorded
- [ ] AI fault, retry and input preservation documented
- [ ] Final Git diff checked for secrets and incidental edits
- [ ] Team reviews integration PR before updating `main`

**Localization note:** No visible Chinese text remains in HTML/JS/CSS. Non-visible Chinese **search aliases** in `data/destinations.json` remain to support international destination searches; they are not UI translations.
