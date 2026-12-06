# Folio — Mutual Fund Analyzer

React/TypeScript dashboard, Java 21 financial engine, Spring Boot REST API, and PostgreSQL persistence. The full application runs locally. An isolated sample-only frontend runs in a browser without accepting real documents or credentials.

## Start locally

Requires a Java 21 JDK and Node.js 22. On this Windows machine:

```powershell
cd D:\Job\practice\mutual-fund-analyzer
powershell -ExecutionPolicy Bypass -File .\run-local.ps1
```

The script builds the frontend, runs Java tests, packages the application, and serves it at **http://127.0.0.1:8080**. It detects the installed Android Studio JDK if `JAVA_HOME` is unset. The embedded development database lives under the ignored `private/` directory. Stop with Ctrl+C. Pass `-SkipBuild` to use an already verified JAR.

On macOS/Linux, set `JAVA_HOME` and run `sh ./run-local.sh`. The Gradle wrapper downloads its pinned distribution on first use.

Create an account with a password of 12–64 characters (maximum 72 UTF-8 bytes), then select **Explore a sample portfolio**. The sample has three funds, 22 transactions, historical prices and a redemption. All values are synthetic and labeled.

For frontend development, run `npm run dev` inside `frontend/` while the API runs on port 8080. Vite proxies `/api` to the backend.

## PostgreSQL and Docker

```powershell
Copy-Item .env.example .env
# Replace DB_PASSWORD in .env with a long random value.
docker compose up --build
```

Compose exposes only loopback port 8080. PostgreSQL is not exposed to the host. Flyway applies versioned migrations and the Java container runs as a non-root user. Configure HTTPS and `SECURE_COOKIES=true` before external access. `NAV_ENABLED=false` disables network ingestion for offline use. Sites hosts the static sample frontend, not this Java/PostgreSQL backend.

## Render container demo

`render.yaml` deploys one Docker web service on Render's **free** plan. It runs the React frontend and real Java backend together, with an in-memory H2 database in PostgreSQL compatibility mode. No paid database is provisioned. Real PDF uploads and live NAV downloads are disabled. Use a dummy email and test password; accounts and sample portfolios disappear on restart or service sleep.

1. Push this project to a GitHub repository.
2. In Render, create a **Blueprint**, connect that repository, and select its deployment branch. Render reads `render.yaml` from the repository root.
3. Check that the proposed service is **Free**, then deploy. No database or disk is required.
4. Open the resulting `https://...onrender.com` URL, create a dummy account, and choose **Explore a sample portfolio** or **Try sample import**. Share that URL for interviews.

Render terminates HTTPS; forwarded headers and secure cookies are enabled in the hosted profile. `/actuator/health` is the health endpoint. Render supplies `PORT`. The container runs as a non-root user and sizes its Java heap to 60% of its memory limit.

Free services sleep after 15 minutes without traffic; the first visit afterward can take about a minute. Open the link before an interview and recreate the sample workspace if needed. See [Render free-service limits](https://render.com/docs/free). Live demo: https://folio-container-demo.onrender.com . The hosted browser workflow passed on 6 December 2026, including registration, duplicate sample imports, CSV export, comparison, mobile layout and account deletion.

To run the same disposable profile locally:

```powershell
docker compose -f compose.demo.yml up --build
# Open http://127.0.0.1:18080
```

This local Compose file disables secure cookies for loopback HTTP. The Render configuration enables them. To run its browser check, set `HOSTED_ONLY=true` and `APP_URL=http://127.0.0.1:18080` before `npm run test:e2e` in `frontend/`.

## Working features

| Area | Implementation |
| --- | --- |
| Accounts | Email/password authentication, bcrypt hashes, opaque sessions stored as hashes, expiry, HttpOnly/SameSite cookies, CSRF verification, sign-in rate limiting, logout, account/data deletion |
| Imports | Encrypted PDF extraction in memory; conservative CAMS/KFintech text adapter; opening/running/closing unit checks; atomic persistence; occurrence-aware repeat/overlap deduplication; conflicting merged balances rejected |
| Engine | Decimal monetary inputs, calendar dates, FIFO per folio/scheme, partial sales and residual-cost conservation, ACT/365 XIRR with safeguarded numerical solving |
| Dashboard | Holdings, cost, valuation, per-fund/portfolio XIRR, allocation, available historical values, stale/missing-price indicators |
| Reports | Financial-year selection, disposal rows, CSV export, user-confirmed asset classes, effective-dated indicative tax policy and review notes |
| NAV | Old six-column and current eight-column AMFI feeds; ISIN matching; price history; startup and daily 22:30 IST refresh; bounded downloads, retries, persisted status, visible failures |
| Comparisons | Regular/direct growth plans; unique-name twin matching; annualized relative growth across common NAV dates after 180 days; editable assumptions otherwise |
| Delivery | OpenAPI `/v3/api-docs`, Swagger UI `/api/docs` after login, `/actuator/health`, Gradle wrapper, Docker Compose, GitHub Actions, browser tests |

Persistence uses Spring JDBC with explicit transactions rather than JPA. Financial engine classes do not depend on Spring or database code. Source PDFs, passwords, PAN, address and statement contact details are not persisted. Imported folio/scheme identifiers, transactions and account email are retained until deletion.

## Verify

Latest local verification: 28 Java/H2 tests, 7 PostgreSQL integration tests, 3 frontend tests, 3 full-application browser tests, and 2 sample-only browser tests passed. The production frontend build and executable JAR build succeeded. The multi-stage Docker image built successfully. Its hosted-demo profile passed a browser workflow covering registration, duplicate imports, session persistence, CSV export, comparison, mobile layout and deletion under a 512 MiB container limit; observed memory use was about 198 MiB. Docker health checks passed. The sample-only Sites deployment succeeded on 6 December 2026 with owner-only access: https://folio-mutual-fund-sample.artisticnutmeg256.chatgpt.site . The Java backend is also hosted on Render with disposable H2 storage for the sample demo; PostgreSQL remains available through local Docker Compose.

```powershell
.\gradlew.bat test          # Engine and integration tests using H2
.\gradlew.bat postgresTest  # Integration contract against real PostgreSQL; Docker required
cd frontend
npm ci
npm test
npm run build
npx playwright install chromium
npm run test:e2e            # Local app must be running at port 8080
```

Tests cover independently worked FIFO/XIRR results, decimal residues, account separation, same-day ordering, encrypted PDFs, unsupported rows, unit reconciliation, financial-year/tax boundaries, repeat/overlap/conflict imports, CSRF, deletion/session revocation, NAV retries, and browser workflows.

Java tests generate `build/test-fixtures/synthetic-cas.pdf` for browser upload testing. Run them first. The PDF uses fictional identifiers and produces ₹560 of realized gains. Reports are under `build/reports/tests/`; browser screenshots and traces are under `frontend/test-results/`. `APP_URL` changes the test origin; `CHROMIUM_PATH` optionally selects an existing browser. CI installs its browser and runs both database suites before the browser workflow.

## Sample-only demo

The user chose dummy values and a sample-data demo. Real CAS compatibility has not been certified against personal statements.

```powershell
cd frontend
$env:VITE_DEMO_MODE = 'true'
npm run dev -- --port 4173
```

This build uses synthetic outputs exported from the Java engine. Real uploads and application account creation are disabled. Re-imports, CSV downloads, classification examples, projections and reset are interactive. Only sample choices are stored in the browser tab; no backend API calls occur.

`scripts/export-demo.mjs` creates a temporary local account, exports synthetic calculations and tax variants, then deletes the account. `scripts/prepare-sample-site.mjs` copies only selected frontend source and built sample assets into `sample-site/`; it excludes databases, credentials, PDFs, logs and backend code. Build with `VITE_DEMO_MODE=true` before preparing that directory. The isolated site's own build script always uses demo mode.

To run sample browser tests, set `SAMPLE_ONLY=true` and `APP_URL=http://127.0.0.1:4173`, then run `npm run test:e2e`.

## Boundaries before real financial use

- **CAS formats:** recognizable folio/ISIN sections and dated amount/units/NAV/running-balance columns are required. Limited wrapped descriptions and bracketed negatives are supported. Real layout variants need independent anonymized fixtures. MFCentral, NSDL/CDSL, summaries, scans and reprinted layouts are unsupported.
- **Transactions:** purchases/SIPs and redemptions are supported. Switches, reversals, dividend/IDCW, bonus and tax/fee rows reject the import as needing review. Complete acquisition history is required; nonzero opening balances must reconcile against previous imports. Unsupported activity is never silently discarded.
- **XIRR:** monetary inputs remain decimal; numerical root finding uses floating point. Multiple sign-change cases require review. Missing/stale prices suppress return calculations. Storage uses scale 10; proportional allocations use DECIMAL128 and retain residual cost.
- **Tax:** this is not a final liability calculator. Fund tax classification and STT must be confirmed. Pre-February 2018 equity acquisitions need grandfathered-cost review. Indexation, exemptions, losses, surcharge, cess and special cases are not computed. Dated indicative rules end on 31 March 2027; out-of-range dates require review.
- **History/comparison:** charts omit incomplete price dates. Relative NAV growth is not an invoiced distributor commission. Ambiguous twins fall back to assumptions. No investment recommendations, switches or payments are executed.
- **Acceptance:** two weeks of unattended NAV operation and independent real-user tests require elapsed time. Those checks and real parser/tax coverage review remain prerequisites for accepting strangers' statements. The sample demo demonstrates the implemented workflow now.

## Sources

- [AMFI daily NAV feed](https://portal.amfiindia.com/spages/NAVAll.txt): current and older schemas supported.
- [Income Tax Department guidance](https://www.incometaxindia.gov.in/w/capital-gain): recorded in `src/main/resources/tax-rules.json`.
- [Microsoft XIRR example](https://support.microsoft.com/en-us/excel/functions/xirr-function?nochrome=true): independent test oracle.
- [Apache PDFBox](https://pdfbox.apache.org/3.0/getting-started.html) and [Spring Boot](https://docs.spring.io/spring-boot/3.5/system-requirements.html): implementation documentation.

Never commit real CAS files or extracted personal text. Private files, environment secrets, local databases, caches and browser artifacts are ignored.
