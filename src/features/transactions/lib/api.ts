"use client";

import { currentUserId } from "@/lib/user-context";
// Backend integration for transaction history. Calls the real Spring
// Boot API on :8080 (GET /api/transactions, verified by the Phase 2A
// TransactionApiTest suite); follows the same conventions as the banks
// client: X-User-Id auth header, 8s request timeout, {error, message}
// bodies parsed into an error type exposing the backend's
// machine-readable code. The response spans ALL of the user's accounts â€”
// connected, disconnected AND archived â€” ordered date desc, id desc.
const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL ??
  "http://localhost:8080/api";
const REQUEST_TIMEOUT_MS = 8000;
/** A backend error response: {error, message} JSON, or a network failure. */
export class TransactionApiError extends Error {
  /** Machine-readable backend code, e.g. HTTP_401. */
  readonly code: string;
  /** HTTP status, or 0 for network failures. */
  readonly status: number;
  constructor(code: string, message: string, status: number) {
    super(message);
    this.name = "TransactionApiError";
    this.code = code;
    this.status = status;
  }
}
async function toTransactionApiError(response: Response): Promise<TransactionApiError> {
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
  return new TransactionApiError(code, message, response.status);
}
function networkError(cause: unknown): TransactionApiError {
  const detail = cause instanceof Error ? cause.message : String(cause);
  return new TransactionApiError(
    "NETWORK_ERROR",
    `Could not reach the CommitWise backend: ${detail}`,
    0
  );
}
/** Transaction record as the backend returns it (Java: TransactionDtos). */
export interface TransactionDto {
  id: number;
  merchant: string;
  category: string;
  /** BigDecimal serialized as a JSON number; signs are NOT encoded â€”
   *  the `type` field determines income/expense/transfer presentation. */
  amount: number;
  /** INCOME | EXPENSE | TRANSFER. */
  type: "INCOME" | "EXPENSE" | "TRANSFER";
  /** ISO date (YYYY-MM-DD). */
  transactionDate: string;
  bankAccountId: number;
  bankName: string;
  maskedAccountNumber: string;
}
/** The authenticated user's complete transaction history, newest first. */
export function getTransactions(signal?: AbortSignal): Promise<TransactionDto[]> {
  let response: Response;
  return fetch(`${API_BASE}/transactions`, {
    headers: { "X-User-Id": currentUserId() },
    signal: signal ?? AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  })
    .then((res) => {
      response = res;
      if (!response.ok) {
        return toTransactionApiError(response).then((err) => {
          throw err;
        });
      }
      return response.json() as Promise<TransactionDto[]>;
    })
    .catch((err: unknown) => {
      if (err instanceof TransactionApiError) {
        throw err;
      }
      // Network/timeout failures must propagate, never be swallowed.
      throw networkError(err);
    });
}
