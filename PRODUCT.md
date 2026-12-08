# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Stack

Next.js 16 (App Router, React 19, Tailwind CSS 4) frontend at the repo root; Spring Boot 4 / Java 25 backend in `backend/` with the Google Gen AI Java SDK (Gemini). Frontend dev: `npm run dev` on :3000; backend: `cd backend && .\mvnw.cmd spring-boot:run` on :8080.

## Users

Primary: young Malaysian salaried workers managing multiple recurring financial commitments — bills, loans and BNPL instalments (SPayLater appears in seed data). Secondary (future, not excluded): the broader Malaysian banking customer who wants visibility into upcoming obligations. The initial positioning focuses on young working adults without limiting the eventual audience to that segment. Demo users reach the app as the single seeded demo user (id 1) via the `X-User-Id` header; real authentication is out of scope for the current phase.

## Product Purpose

CommitWise identifies recurring financial obligations directly from a user's bank transactions (Gemini AI commitment detection), shows the upcoming cash-flow pressure those commitments create, and tells the user how much they can safely spend after accounting for them. Success for a session: the user understands what they owe, when, and what is genuinely safe to spend today.

## Positioning

AI-powered commitment detection *before* you spend — not after-the-fact category budgeting. Typical budgeting apps mainly track past spending and enforce category budgets; CommitWise's meaningfully different mechanism is detecting recurring obligations from transaction evidence (grounded, validated AI — never fabricated), then building safe-to-spend advice on top of the detected commitment load. No mock or hardcoded AI results: if the Gemini connection is absent, detection says so and produces nothing.

## Operating Context

- Single-user demo today: seeded demo user with 3 Malaysian bank accounts (Maybank, CIMB, GXBank) and 23 transactions containing genuine recurring evidence (Netflix, TNB, SPayLater, car loan) plus discretionary decoys (Foodpanda, Grab) and salary income.
- Currency is Malaysian Ringgit (RM); format via `src/lib/format.ts`.
- Primary navigation is a 5-tab bottom nav: Today (dashboard), Check (purchase check), Money (history/insights), Commitments, Accounts.
- Detection workflow: run detection → review pending detections (with confidence and explanation) → confirm or dismiss; dismissed merchants are not re-detected. Detections persist across backend restarts (text-file storage).
- Backend persistence is plain text files (no database, no Java Collections — strict coding constraints for this phase). API key comes from `GEMINI_API_KEY` (env or `backend/.env`), never logged.

## Capabilities and Constraints

**Implemented (backend live):** Gemini AI Commitment Detection — pre-filtering of recurring candidates in Java, real Gemini classification, response validation (merchant grounding, transaction-id evidence, enum/category checks, confidence 0–100), pending/confirm/dismiss workflow, duplicate prevention, text-file persistence across restarts. Endpoints: `POST /api/commitment-detections/run`, `GET /api/commitment-detections/pending`, `GET /api/commitments`, `GET /api/commitments/{id}`, `POST /api/commitments/{detectionId}/confirm`, `POST /api/commitments/{detectionId}/dismiss`, `GET /api/commitments/pending`. Frontend Commitments screen consumes these live and falls back to labelled mock data when the backend is unreachable.

**Frontend-only, clearly labelled as mock (backend NOT implemented):** Safe to Spend (`src/features/today/data/demo-safe-to-spend.ts` — preview-only derived figures), Purchase Check (`assessPurchase` demo logic), bank connections/balances (`src/features/banks/data/mock-banks.ts`; connected ids persist in localStorage but balances are illustrative), financial insights (`mock-financials.ts`), transaction history (`mock-transactions.ts`).

**Planned, not started:** Safe to Spend real calculation engine (next priority per product decision), Purchase Check real engine, Financial Recovery Planner, live bank aggregation.

**Constraints:** hackathon-phase backend must obey strict coding restrictions (no Java Collections, plain arrays, text-file persistence, inheritance + polymorphism, custom exceptions, no database). Auth is a header stand-in, not security. Frontend must never present mock data as live — the commitments feature explicitly labels its data source.

## Brand Commitments

Name: CommitWise. Logo mark and wordmark are embedded in the app shell. No other binding brand assets, voice guidelines, or identity constraints have been confirmed.

## Evidence on Hand

- Working backend with 43 passing tests (workflow, detection validation, persistence, inheritance, exceptions).
- Real Gemini API integration verified to make genuine API calls (during verification, Google returned capacity-related 503s; a successful end-to-end detection run is still pending re-verification when Gemini capacity recovers — do not claim it as confirmed).
- Seed data that demonstrates the detection value proposition (recurring commitments vs. discretionary spending vs. income).
- No real customer data, testimonials, metrics, or case studies exist. Future work must not fabricate them.

## Product Principles

1. **Obligations before spending.** Every money decision surface starts from what the user has already committed to, not from past category totals.
2. **Honest data provenance.** Live and mock data are always distinguishable; the UI never claims a live connection it does not have, and AI detection never fabricates results.
3. **Grounded AI only.** Gemini findings must trace to real transaction evidence (validated merchants, transaction ids, enums); anything ungrounded is rejected.
4. **Demo now, product later.** Build flows and architecture so mock services can be replaced with real APIs without redesign; do not hard-code demo assumptions into the UX.
5. **Safe-to-spend is the destination.** Commitment detection exists to feed an accurate "what can I safely spend" answer; the next feature priority is the real Safe to Spend calculation.

## Accessibility & Inclusion

No product-specific accessibility standard has been confirmed yet; follow WCAG AA as the project baseline (already a binding rule in `CLAUDE.md`'s antislop-human guidance for this repo).
