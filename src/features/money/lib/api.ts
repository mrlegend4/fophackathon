"use client";

import { currentUserId } from "@/lib/user-context";
// Backend integration for the Money Overview aggregation. Calls the real
// Spring Boot API on :8080 (GET /api/money/overview, verified by the
// Phase 2C MoneyOverviewApiTest suite); follows the same conventions as
// the transactions client: X-User-Id auth header, 8s request timeout,
// {error, message} bodies parsed into an error type exposing the
// backend's machine-readable code. The aggregation spans the user's FULL
// transaction history (archived and disconnected accounts included,
// TRANSFER excluded) â€” this client performs no financial arithmetic.
const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL ??
  "http://localhost:8080/api";
const REQUEST_TIMEOUT_MS = 8000;
/** A backend error response: {error, message} JSON, or a network failure. */
export class MoneyApiError extends Error {
  /** Machine-readable backend code, e.g. HTTP_401. */
  readonly code: string;
  /** HTTP status, or 0 for network failures. */
  readonly status: number;
  constructor(code: string, message: string, status: number) {
    super(message);
    this.name = "MoneyApiError";
    this.code = code;
    this.status = status;
  }
}
async function toMoneyApiError(response: Response): Promise<MoneyApiError> {
  let code = `HTTP_${response.status}`;
  let message = `Request failed with status ${response.status}`;
  try {
    const text = await response.text();
    if (text) {
      try {
        const body = JSON.parse(text) as { error?: unknown; message?: unknown };
        if (typeof body.error === "string") {
          code = body.error;
        }
        if (typeof body.message === "string") {
          message = body.message;
        }
      } catch {
        // Non-JSON body: keep the default code/message.
      }
    }
  } catch {
    // Body unreadable: keep the defaults.
  }
  return new MoneyApiError(code, message, response.status);
}
function networkError(cause: unknown): MoneyApiError {
  const detail = cause instanceof Error ? cause.message : String(cause);
  return new MoneyApiError(
    "NETWORK_ERROR",
    `Could not reach the CommitWise backend: ${detail}`,
    0
  );
}
// --- Money Overview contracts (Java: MoneyOverviewDtos) ---
// BigDecimal fields serialize as JSON numbers.
/** Aggregated summary over the full actual transaction history. */
export interface MoneySummary {
  totalIncome: number;
  totalExpenses: number;
  netCashFlow: number;
  transactionCount: number;
}
/** One month of actual income/expense activity; `month` is "YYYY-MM". */
export interface MonthlyCashFlow {
  month: string;
  income: number;
  expenses: number;
  netCashFlow: number;
}
/** One expense category: amount and its share of total expenses. */
export interface CategorySpend {
  category: string;
  amount: number;
  percentage: number;
}
export interface MoneyOverview {
  summary: MoneySummary;
  /** Chronological, oldest first; only months with activity. */
  monthly: MonthlyCashFlow[];
  /** Sorted by amount descending. */
  categories: CategorySpend[];
}
/** The Money Overview aggregation for the authenticated user. */
export function getMoneyOverview(signal?: AbortSignal): Promise<MoneyOverview> {
  let response: Response;
  return fetch(`${API_BASE}/money/overview`, {
    headers: { "X-User-Id": currentUserId() },
    signal: signal ?? AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  })
    .then((res) => {
      response = res;
      if (!response.ok) {
        return toMoneyApiError(response).then((err) => {
          throw err;
        });
      }
      return response.json() as Promise<MoneyOverview>;
    })
    .catch((err: unknown) => {
      if (err instanceof MoneyApiError) {
        throw err;
      }
      // Network/timeout failures must propagate, never be swallowed.
      throw networkError(err);
    });
}
