"use client";

// Backend integration for bank accounts. Calls the real Spring Boot API
// on :8080 (endpoints verified by the Phase A BankAccountApiTest suite);
// follows the same conventions as the Safe to Spend client: X-User-Id
// auth header, 8s request timeout, {error, message} bodies parsed into
// an error type that exposes the backend's machine-readable code
// (DUPLICATE_ACCOUNT, ACCOUNT_IN_USE, STATE_CONFLICT, INVALID_DATA...).
//
// The backend only ever returns MASKED account numbers — the full number
// exists solely inside the POST connect request body. Nothing here logs
// request bodies or account numbers.
//
// X-User-Id is resolved at REQUEST time from the shared user context
// (demo user by default; the simulator user while Simulator Mode is
// active), so a mode switch is reflected by the very next call.

import { currentUserId } from "@/lib/user-context";

const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL ??
  "http://localhost:8080/api";
const REQUEST_TIMEOUT_MS = 8000;

// --- Error type: exposes the backend error code ---
// Named BankApiError (not ApiError) because the safetospend client
// already exports an ApiError; importers of both must not collide.

/** A backend error response: {error, message} JSON, or a network failure. */
export class BankApiError extends Error {
  /** Machine-readable backend code, e.g. DUPLICATE_ACCOUNT, INVALID_DATA. */
  readonly code: string;
  /** HTTP status, or 0 for network failures. */
  readonly status: number;

  constructor(code: string, message: string, status: number) {
    super(message);
    this.name = "BankApiError";
    this.code = code;
    this.status = status;
  }
}

async function toBankApiError(response: Response): Promise<BankApiError> {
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
  return new BankApiError(code, message, response.status);
}

function networkError(cause: unknown): BankApiError {
  const detail = cause instanceof Error ? cause.message : String(cause);
  return new BankApiError(
    "NETWORK_ERROR",
    `Could not reach the CommitWise backend: ${detail}`,
    0
  );
}

async function request<T>(
  path: string,
  init?: {
    method?: "GET" | "POST" | "DELETE";
    body?: unknown;
    signal?: AbortSignal;
  }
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
    throw await toBankApiError(response);
  }
  // 204 No Content (DELETE): nothing to parse.
  if (response.status === 204) {
    return undefined as T;
  }
  return response.json() as Promise<T>;
}

// --- Bank account contracts (Java: BankAccountDtos) ---
// BigDecimal fields serialize as JSON numbers.

/**
 * A connected bank account as the backend returns it. The account number
 * is ALWAYS masked — the full number is never in any GET response.
 * availableBalance is null when the account's balance has not been
 * configured (legacy records); it is manually entered demo data, never
 * bank-verified.
 */
export interface BankAccount {
  id: number;
  bankName: string;
  accountHolderName: string;
  maskedAccountNumber: string;
  accountType: string;
  availableBalance: number | null;
  connected: boolean;
}

/**
 * Connection request. accountNumber is the full number and exists only
 * in this POST body — the backend masks and fingerprints it, then
 * discards it. openingBalance is manually entered demo data, not
 * bank-verified.
 */
export interface ConnectBankAccountRequest {
  bankName: string;
  accountHolderName: string;
  accountNumber: string;
  accountType: string;
  openingBalance: number;
}

// --- API functions (paths/methods mirror BankAccountController) ---

/** The user's bank accounts, newest first. */
export function getBankAccounts(signal?: AbortSignal): Promise<BankAccount[]> {
  return request<BankAccount[]>("/bank-accounts", { signal });
}

/**
 * Connects a new (mock) bank account. 201 with the created account —
 * masked number only. 409 DUPLICATE_ACCOUNT on an exact or conservative
 * legacy conflict; 400 INVALID_DATA on validation failures.
 */
export function connectBankAccount(
  payload: ConnectBankAccountRequest,
  signal?: AbortSignal
): Promise<BankAccount> {
  return request<BankAccount>("/bank-accounts", {
    method: "POST",
    body: payload,
    signal,
  });
}

/** Disconnects: record retained, excluded from Safe to Spend. */
export function disconnectBankAccount(
  id: number,
  signal?: AbortSignal
): Promise<BankAccount> {
  return request<BankAccount>(`/bank-accounts/${id}/disconnect`, {
    method: "POST",
    signal,
  });
}

/** Reconnects the existing account record. */
export function reconnectBankAccount(
  id: number,
  signal?: AbortSignal
): Promise<BankAccount> {
  return request<BankAccount>(`/bank-accounts/${id}/reconnect`, {
    method: "POST",
    signal,
  });
}

/**
 * Permanently removes the account. Resolves with no value on 204.
 * 409 ACCOUNT_IN_USE when transactions, detections or salary records
 * still reference the account.
 */
export function removeBankAccount(
  id: number,
  signal?: AbortSignal
): Promise<void> {
  return request<void>(`/bank-accounts/${id}`, {
    method: "DELETE",
    signal,
  });
}
