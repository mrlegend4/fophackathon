# CommitWise Backend

Spring Boot 4 / Java 25 backend for CommitWise. Phase 1 provides AI commitment
detection: transactions are analysed in Java for recurring patterns, candidates
are classified by Google Gemini, validated, and stored as pending detections
that the user confirms or dismisses.

## Coding constraints (mandatory)

The backend complies with six strict coding restrictions:

1. **No Java Collections** — no `ArrayList`, `HashMap`, `HashSet`, `List`,
   `Map`, `Set`, streams or `Collectors` anywhere in `src/main`.
2. **Plain arrays only** — every store (`AppUserFileStore`,
   `BankAccountFileStore`, `TransactionFileStore`,
   `CommitmentDetectionFileStore`, `CommitmentFileStore`) keeps its records in
   a plain array with a separate `int` counter, and implements add, search,
   update, remove, sort and growth (doubling) manually.
3. **Inheritance and polymorphism** — the abstract `RecurringObligation` is
   extended by `CommitmentDetection` (AI-detected, pending/confirmed/dismissed)
   and `Commitment` (user-confirmed, always active). Both override
   `nextDueDate()`, `isActive()`, `statusLabel()` and `describe()`; services
   call them polymorphically (duplicate prevention uses `matchesMerchant`,
   workflow logging uses `describe()`).
4. **Custom exceptions** — `com.commitwise.exception` defines
   `InvalidTransactionException`, `InvalidCommitmentException`,
   `CommitmentNotFoundException`, `CommitmentStateException` and
   `FileStorageException` (all extending `CommitWiseException`), plus the
   pre-existing Gemini and auth exceptions. They are thrown from models,
   stores and services, and mapped to HTTP statuses in `ApiExceptionHandler`.
5. **File I/O persistence** — all data lives in pipe-delimited text files
   under the directory configured by `commitwise.data-dir` (default `./data`):
   `users.txt`, `bank-accounts.txt`, `transactions.txt`,
   `commitment-detections.txt`, `commitments.txt`. There is no database.
   Writes are atomic (temp file + move), corrupt lines are skipped with a
   warning on load, and seeding is skipped when data already exists so
   restarts never lose user data.
6. **Clear design** — controllers (HTTP), services (workflow), models,
   file stores (persistence), Gemini integration and exceptions are in
   separate packages.

## Requirements

- Java 25 (LTS)
- Maven (wrapper included)

## Environment variables

The backend reads `GEMINI_API_KEY` and `GEMINI_MODEL` from environment
variables. A `backend/.env` file is also supported (loaded by
`DotenvPostProcessor` before the context starts); real environment variables
always take precedence over `.env`.

Get an API key at <https://aistudio.google.com/apikey>.

```powershell
# Windows PowerShell — set for the current session
$env:GEMINI_API_KEY = "your_actual_api_key"
$env:GEMINI_MODEL   = "gemini-2.0-flash"
```

Or copy the template and fill in real values (`.env` is git-ignored):

```powershell
Copy-Item .env.example .env
```

**Never commit `backend/.env` or the API key.** It is already listed in the
repository `.gitignore`.

- Without `GEMINI_API_KEY`, the application still starts, but detection
  requests return **503 `GEMINI_NOT_CONFIGURED`** and no detections are saved.
- `GEMINI_MODEL` defaults to `gemini-2.0-flash` if unset.
- API call failures surface as **502 `AI_SERVICE_UNAVAILABLE`**; no results are
  saved.

## Start the backend

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

The API listens on `http://localhost:8080`. On first start, `SeedData` creates
demo user id **1** with three bank accounts and 23 seeded transactions
(Netflix, TNB, SPayLater, Car Loan as recurring evidence; Foodpanda/Grab as
discretionary decoys). Data is persisted to text files in `backend/data/`;
seeding only happens when no users exist yet, so restarts keep all user data
(detections, confirmations and dismissals included). Delete the `data/`
directory if you want a fresh demo start.

## Trigger one real Gemini detection run

Run this once with the real key set to verify the integration end to end:

```powershell
curl -X POST "http://localhost:8080/api/commitment-detections/run" -H "X-User-Id: 1"
```

Expected result: `201` with a body like

```json
{
  "candidatesAnalysed": 4,
  "newDetections": 4,
  "created": [...],
  "pending": [...]
}
```

Only a real request like this can verify that the Gemini integration works.
Automated tests always mock `GeminiClient` and never make real API calls.

## Testing

```powershell
cd backend
.\mvnw.cmd test
```

All tests use a mocked `GeminiClient`; no external API calls are made and no
API key is required. The suite covers array-based storage, text-file
persistence across simulated restarts, corrupted-record handling, custom
exception behaviour, the inheritance hierarchy, the detection workflow
(including hallucination rejection and duplicate prevention) and the full
HTTP API workflow.

## API overview

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/commitment-detections/run` | Run detection for the current user |
| GET | `/api/commitment-detections/pending` | Pending detections awaiting review |
| GET | `/api/commitments` | Active (confirmed) commitments |
| GET | `/api/commitments/{id}` | Active commitment details |
| POST | `/api/commitments/{detectionId}/confirm` | Confirm a detection → active commitment |
| POST | `/api/commitments/{detectionId}/dismiss` | Dismiss a detection |
| GET | `/api/commitments/pending` | Pending detections (alias of the above) |
| POST | `/api/salary-detections/run` | Run salary detection for the current user |
| GET | `/api/salary-detections/pending` | Pending salary detections awaiting review |
| GET | `/api/salary-detections/confirmed` | Confirmed salary records (future Safe to Spend income input; never pending or dismissed) |
| POST | `/api/salary-detections/{detectionId}/confirm` | Confirm a salary detection |
| POST | `/api/salary-detections/{detectionId}/dismiss` | Dismiss a salary detection |

All endpoints require the `X-User-Id` header (hackathon-grade auth stand-in —
see `CurrentUser` for the production plan).
