"use client";

import { currentUserId } from "@/lib/user-context";
// Backend integration for Safe to Spend and user settings. Calls the real
// Spring Boot API on :8080 (endpoints verified by Stage 3e tests); follows
// the same conventions as the commitments API client. Backend errors are
// surfaced as ApiError with the machine-readable backend code (e.g.
// SETTINGS_REQUIRED) so callers can render configuration prompts. No
// financial formulas are calculated here â€” the Java backend is the only
// authority.
const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL ??
  "http://localhost:8080/api";
const REQUEST_TIMEOUT_MS = 8000;
// --- Error type: exposes the backend error code ---
/** A backend error response: {error, message} JSON, or a network failure. */
export class ApiError extends Error {
  /** Machine-readable backend code, e.g. SETTINGS_REQUIRED, INVALID_DATA. */
  readonly code: string;
  /** HTTP status, or 0 for network failures. */
  readonly status: number;
  constructor(code: string, message: string, status: number) {
    super(message);
    this.name = "ApiError";
    this.code = code;
    this.status = status;
  }
}
async function toApiError(response: Response): Promise<ApiError> {
  // Parse {error, message} when present; fall back to the status text for
  // non-JSON bodies. Never throws from the error path itself.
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
  return new ApiError(code, message, response.status);
}
function networkError(cause: unknown): ApiError {
  const detail = cause instanceof Error ? cause.message : String(cause);
  return new ApiError(
    "NETWORK_ERROR",
    `Could not reach the CommitWise backend: ${detail}`,
    0
  );
}
async function request<T>(
  path: string,
  init?: { method?: "GET" | "POST" | "PUT"; body?: unknown; signal?: AbortSignal }
): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method: init?.method ?? "GET",
      headers: {
        "X-User-Id": currentUserId(),
        ...(init?.body !== undefined ? { "Content-Type": "application/json" } : {}),
      },
      body: init?.body !== undefined ? JSON.stringify(init.body) : undefined,
      signal: init?.signal ?? AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    });
  } catch (err) {
    // Network/timeout failures must propagate, never be swallowed.
    throw networkError(err);
  }
  if (!response.ok) {
    throw await toApiError(response);
  }
  return response.json() as Promise<T>;
}
// --- Safe to Spend contracts (Java: SafeToSpendDtos) ---
// BigDecimal fields serialize as JSON numbers; LocalDate as ISO strings.
export interface DssResponse {
  asOf: string;
  startingBalance: number;
  upcomingCommitments: number;
  minimumSafetyBuffer: number;
  daysUntilNextPayday: number;
  nextPayday: string;
  /** Sum of eligible salaries due exactly on nextPayday (Java-computed). */
  expectedIncomeOnNextPayday: number | null;
  dailySafeToSpend: number;
  overCommitted: boolean;
  connectedAccountCount: number;
  eligibleSalaryCount: number;
}
export interface PurchaseCheckRequest {
  amount: number;
  /** ISO date string; null/omitted means today (backend defaults). */
  purchaseDate?: string | null;
}
export interface PurchaseCheckResponse {
  asOf: string;
  amount: number;
  purchaseDate: string;
  projectedBalanceBefore: number;
  projectedBalanceAfter: number;
  safetyMargin: number;
  safe: boolean;
}
export interface EarliestSafeDateRequest {
  amount: number;
}
export interface EarliestSafeDateResponse {
  asOf: string;
  amount: number;
  found: boolean;
  /** Present only when found is true. */
  earliestSafeDate?: string | null;
  /** Present only when found is true. */
  safetyMarginOnDate?: number | null;
  horizonDays: number;
}
// --- User settings contracts (Java: UserSettingsDtos) ---
export interface UserSettingsResponse {
  userId: number;
  minimumSafetyBuffer: number | null;
  minimumSafetyBufferConfigured: boolean;
}
export interface UpdateUserSettingsRequest {
  minimumSafetyBuffer: number;
}
// --- API functions ---
/** Formula 1: the current Daily Safe to Spend with its breakdown. */
export function fetchSafeToSpend(signal?: AbortSignal): Promise<DssResponse> {
  return request<DssResponse>("/safetospend", { signal });
}
/** Formula 2: purchase safety margin and verdict. */
export function checkPurchase(
  payload: PurchaseCheckRequest,
  signal?: AbortSignal
): Promise<PurchaseCheckResponse> {
  return request<PurchaseCheckResponse>("/safetospend/purchase-check", {
    method: "POST",
    body: payload,
    signal,
  });
}
/** Formula 3: the earliest safe purchase date within 30 days. */
export function findEarliestSafeDate(
  payload: EarliestSafeDateRequest,
  signal?: AbortSignal
): Promise<EarliestSafeDateResponse> {
  return request<EarliestSafeDateResponse>("/safetospend/earliest-safe-date", {
    method: "POST",
    body: payload,
    signal,
  });
}
/** The user's persisted reserve settings. */
export function fetchUserSettings(
  signal?: AbortSignal
): Promise<UserSettingsResponse> {
  return request<UserSettingsResponse>("/user-settings", { signal });
}
/** Creates or replaces the user's reserve settings. */
export function updateUserSettings(
  payload: UpdateUserSettingsRequest,
  signal?: AbortSignal
): Promise<UserSettingsResponse> {
  return request<UserSettingsResponse>("/user-settings", {
    method: "PUT",
    body: payload,
    signal,
  });
}
