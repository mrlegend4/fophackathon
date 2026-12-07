# CommitWise Backend

Spring Boot 4 / Java 25 backend for CommitWise. Phase 1 provides AI commitment
detection: transactions are analysed in Java for recurring patterns, candidates
are classified by Google Gemini, validated, and stored as pending detections
that the user confirms or dismisses.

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
demo user id **1** with three bank accounts and 24 seeded transactions
(Netflix, TNB, SPayLater, Car Loan as recurring evidence; Foodpanda/Grab as
discretionary decoys).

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
.\mvnw.cmd verify
```

All tests use a mocked `GeminiClient`; no external API calls are made and no
API key is required.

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

All endpoints require the `X-User-Id` header (hackathon-grade auth stand-in —
see `CurrentUser` for the production plan).
