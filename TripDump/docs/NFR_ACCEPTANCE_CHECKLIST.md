# TripDump: final non-functional requirements acceptance checklist

This tracks the requirements in the submitted ELEC5619 proposal (section 2.2, page 6). **A successful build alone does not establish compliance.** Record actual measurements and any changes from the proposal in the final report.

| Proposal requirement | Evidence to collect | Status before testing |
|---|---|---|
| Security: BCrypt, access control, validation, no committed secrets | Run `gradlew test`, direct API negative tests for owner/editor/viewer/stranger, inspect Git tracked files for secrets | Partially verified; do not claim exhaustive validation |
| Usability: responsive and first trip + invitation in less than 2 minutes | Time a new user performing the complete workflow; repeat at desktop and 375px width | Not measured |
| Performance: 20 concurrent users, 100 trips and up to 100 itinerary items per trip, non-AI p95 under 500ms, UI interactions under 2s | Test with seeded workload and 20 distinct test accounts, capture p95 HTTP and browser timings, hardware and network | **Not measured; use the script below only for preliminary evidence** |
| AI: text up to 2,000 characters, target 10s, timeout 30s, retryable error preserving input | Record 10 representative inputs and duration; force provider timeout and verify the input remains on screen | Provider HTTP call timeout now 30s; end-to-end and 10s target not yet verified |
| Reliability: transaction safety and graceful AI failure | Run regression tests for expense shares, votes and failed AI; force 429, 500 and timeout responses and verify no bad writes | Automated coverage is partial |
| Maintainability: layered architecture and unit/integration tests | Capture test counts, test reports and code review evidence | Automated tests available; pull request review not yet performed |
| Portability: H2 locally, MySQL in deployment; Gradle/Docker capable | Document actual local/deployment environments; test MySQL and Docker only if truly supported | H2 local confirmed; MySQL/Docker not verified in this integration |
| Privacy: trip data only members; send only intended user-supplied inspirations to AI | Test cross-trip API access and image/audio upload URL access from logged-out and non-member sessions | Private upload access control implemented: `/uploads/{filename}` now requires a valid session and checks trip membership or profile ownership. Existing linked files are imported at startup; orphan files must be reuploaded. **Run logged-out, non-member and member browser tests before claiming compliance.** |

## Local preliminary API latency check

With TripDump running against **development/demo data only**, from the `TripDump` directory:

```powershell
java scripts/NfrApiLoad.java
```

The script prompts for the local demo user's password, creates 20 separate authenticated sessions, warms up the endpoint, then measures 400 GET requests to `/api/trips` and reports mean, p95, maximum and error count. Run only with local demo credentials and a throwaway database. The script accepts `http://127.0.0.1:8080` or `http://localhost:8080` and refuses remote hosts.

**Limitations:** 20 sessions of the *same user* are not 20 distinct users. The script does not create 100 trips or 100 itinerary stops per trip, and it does not measure browser UI interactions. Do not cite its results as proof of the full performance requirement.

## Test record (fill in after running)

- Date / operating system / Java version:
- CPU, RAM, storage, and database profile:
- Dataset size: trips / itinerary stops / users:
- Endpoint and number of requests:
- p95 non-AI latency and errors:
- 375px mobile usability observations:
- 10 AI-text request latencies, input size and timeout behaviour:
- Privacy and role-based access test results:
- Remaining deficiencies or documented deviations:
