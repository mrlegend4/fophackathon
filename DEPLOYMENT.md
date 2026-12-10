# CommitWise — Deployment Configuration (Render Free + Vercel)

Hackathon demonstration deployment only. **Not a production configuration.**
The `X-User-Id` header is a demo stand-in, not authentication — CORS does
not stop non-browser clients (curl, Postman) from calling the API.

## Architecture

```
Browser → https://<project>.vercel.app (Next.js)
              │  fetch NEXT_PUBLIC_API_BASE_URL + /...
              ▼
         https://<service>.onrender.com/api (Spring Boot 4 / Java 25, Docker)
              └── text files under COMMITWISE_DATA_DIR (ephemeral on Free)
```

## Backend (Render, Docker web service)

- Runtime: `backend/Dockerfile` — multi-stage, Java 25 JDK build via the
  project Maven wrapper, Java 25 JRE runtime, non-root user.
- **Port handling:** Render automatically injects a `PORT` environment
  variable for every web service (default `10000`) — you normally do
  **not** need to configure it yourself. The Docker entrypoint passes it
  straight into Spring Boot (`java -jar app.jar --server.port=${PORT:-10000}`),
  falling back to `10000` when `PORT` is unset. No manual port setting is
  required on Render.
- Render settings:
  - Language: **Docker**
  - Health Check Path: `/api/health` (anonymous `{"status":"UP"}`)
- Environment variables to set in Render:

| Variable | Purpose | Notes |
|---|---|---|
| `PORT` | Render-injected service port | **Leave unset — Render injects it** (default 10000). The entrypoint maps it to Spring Boot's server port with a 10000 fallback |
| `COMMITWISE_DATA_DIR` | Runtime text-file data directory | Docker default `/tmp/commitwise-data`; **ephemeral on Free** — data resets on every redeploy/spin-down |
| `COMMITWISE_ALLOWED_ORIGINS` | Comma-separated exact CORS origins | Absent → `http://localhost:3000` only. No wildcards, no `*.vercel.app` |
| `GEMINI_API_KEY` | Gemini API secret | Required for detection features; 503 otherwise, never a mock fallback |
| `GEMINI_MODEL` | Gemini model | e.g. `gemini-2.0-flash` |
| `COMMITWISE_ADMIN_KEY` | Admin panel shared secret | Unset → admin API fails closed (503) |
| `COMMITWISE_ACCOUNT_KEY` | Base64 32-byte HMAC fingerprint key | Optional override of `account-key.bin`. Invalid value aborts startup. **The key must remain stable across restarts/rebuilds for existing account fingerprints to stay verifiable** — if it changes, previously stored fingerprints no longer match (only the conservative last-four duplicate check remains). For a fresh cloud demo generate a fresh key and keep it constant |

Note: `.env`, `backend/data/` (including `account-key.bin`) and
`backend/target/` are excluded from the Docker build via
`backend/.dockerignore` and are git-ignored, so no local secrets or data
ship with the image.

## Frontend (Vercel)

Set this environment variable (Production, and separately for each Preview
environment you want working):

```
NEXT_PUBLIC_API_BASE_URL=https://<service>.onrender.com/api
```

- No trailing slash; the clients append `/bank-accounts` etc.
- Unset → falls back to `http://localhost:8080/api` (local dev needs no
  environment variable).
- Build-time substitution: changing the value requires redeploying the
  frontend.
- The corresponding origin must also be listed in
  `COMMITWISE_ALLOWED_ORIGINS` on Render, or browsers will block requests.

All seven API clients read this one variable:
`src/features/{safetospend,banks,commitments,income,money,transactions}/lib/api.ts`
and `src/features/admin/lib/admin-api.ts`.

## Render Free limitations (verified against Render docs, Dec 2026)

- **Ephemeral filesystem: data is NOT permanently persisted on Render
  Free.** Every redeploy, restart, and 15-minute idle spin-down starts
  from a fresh filesystem — anything written under the data directory is
  lost (this is a platform property, not a CommitWise choice; persistent
  disks require a paid plan).
- Persistent disks are **not available on Free** (paid plans only).
- 750 free instance hours per month; ~1 minute cold start after spin-down.

### Demo data auto-initialization (Task 2 / 2.1)

Data loss on Free is handled by startup auto-seeding, not by paid
infrastructure. On every boot the backend checks the data directory and
the initialization marker, then does exactly one of the following:

| Situation at startup | Behavior |
|---|---|
| Files and `COMPLETE` marker remain (e.g. plain restart) | Simulator data is preserved as-is — user changes are never overwritten |
| `EMPTY` marker (admin Reset cleared the simulator) | Stays empty — auto-init is suppressed until an admin applies a scenario |
| Empty filesystem (after spin-down/redeploy) | Task 2.1 auto-init rebuilds the default `HEALTHY_FINANCES` dataset and marks `COMPLETE` |
| Interrupted initialization (marker `IN_PROGRESS`) | Recovery resets the simulator user's records and rebuilds the default preset |
| Legacy partial data with no marker | Data is preserved untouched (reason logged); Admin Reset Simulator is the recommended recovery |

- The **Demo User** (`SeedData`) additionally reseeds itself whenever
  the user store is empty.
- Marker details: `simulator-init.txt` in the data directory; states
  `IN_PROGRESS <v>` / `COMPLETE <v>` / `EMPTY <v>` (version 1 = the
  `HEALTHY_FINANCES` dataset shape); corrupt content is treated as
  IN_PROGRESS (safe recovery); marker writes are atomic (the same
  temp-file + move mechanism as every data file). `COMPLETE` is only
  written after the dataset is built **and** validated end-to-end
  (including a real Safe to Spend calculation); `EMPTY` is only
  written after a full successful deletion. A failed build or
  recovery leaves `IN_PROGRESS`, so the next boot retries.
- A frontend page refresh never triggers any of this — it is a one-time
  startup event.
- **Admin Reset Simulator** clears ALL of the simulator user's
  financial data — accounts (connected, disconnected and archived),
  transactions, commitments, detections and settings — and **leaves
  the simulator empty**. No preset is applied automatically; applying
  a scenario remains a separate explicit admin action. The reset
  persists an `EMPTY` initialization marker (only after every deletion
  stage succeeded), so restarts and auto-init keep the simulator empty
  until an administrator applies a scenario. The Demo User and all
  other users are never touched. All five scenario presets remain
  available from the Admin panel (Healthy / Low Balance / Multiple
  Income / Commitment Pressure / Clustered Repayment).

## Local development (unchanged)

```powershell
cd backend; .\mvnw.cmd spring-boot:run   # :8080, ./data, CORS localhost:3000
npm run dev                               # :3000 → localhost:8080
```

No environment variables are required locally.
