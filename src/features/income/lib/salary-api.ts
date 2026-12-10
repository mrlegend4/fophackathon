"use client";

import { currentUserId } from "@/lib/user-context";
// Backend integration for salary detection. Calls the real Spring Boot
// API on :8080 (endpoints implemented in the salary package and verified
// by the SalaryDetectionServiceTest suite); follows the same conventions
// as the commitments client: X-User-Id auth header, {error, message}
// bodies parsed into an error type exposing the backend's
// machine-readable code. Detection runs involve a Gemini round-trip, so
// the run endpoint gets a longer timeout than reads.
const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL ??
  "http://localhost:8080/api";
const REQUEST_TIMEOUT_MS = 8000;
const RUN_TIMEOUT_MS = 60000;
/** A backend error response: {error, message} JSON, or a network failure. */
export class SalaryApiError extends Error {
  /** Machine-readable backend code, e.g. HTTP_422, NETWORK_ERROR. */
  readonly code: string;
  /** HTTP status, or 0 for network failures. */
  readonly status: number;
  constructor(code: string, message: string, status: number) {
    super(message);
    this.name = "SalaryApiError";
    this.code = code;
    this.status = status;
  }
}
async function toSalaryApiError(response: Response): Promise<SalaryApiError> {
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
  return new SalaryApiError(code, message, response.status);
}
function networkError(cause: unknown): SalaryApiError {
  const detail = cause instanceof Error ? cause.message : String(cause);
  return new SalaryApiError(
    "NETWORK_ERROR",
    `Could not reach the CommitWise backend: ${detail}`,
    0
  );
}
// --- Salary detection contracts (Java: SalaryDtos) ---
// BigDecimal fields serialize as JSON numbers; LocalDate as ISO strings.
/** A salary detection record, pending or confirmed (Java: SalaryDetectionDto). */
export interface SalaryDetectionDto {
  id: number;
  employer: string;
  amount: number;
  /** WEEKLY | BIWEEKLY | MONTHLY | QUARTERLY | YEARLY. */
  payFrequency: string;
  lastReceivedDate: string | null;
  nextPayday: string | null;
  bankName: string;
  confidence: number;
  supportingTransactionIds: number[];
  explanation: string;
  irregularities: string;
  /** SALARY | FREELANCE | OTHER. */
  incomeType: string;
  /** PENDING_CONFIRMATION | CONFIRMED | DISMISSED. */
  status: string;
}
/** Outcome of a detection run (Java: SalaryRunDto). */
export interface SalaryRunResult {
  candidatesAnalysed: number;
  newDetections: number;
  created: SalaryDetectionDto[];
  pending: SalaryDetectionDto[];
}
// --- API functions (paths/methods mirror SalaryDetectionController) ---
/** Pending salary detections awaiting user review. */
export function getPendingSalaries(signal?: AbortSignal): Promise<SalaryDetectionDto[]> {
  return request<SalaryDetectionDto[]>("/salary-detections/pending", REQUEST_TIMEOUT_MS, signal);
}
/**
 * Confirmed salary records â€” the only salary data future financial
 * calculations may consume (pending and dismissed are excluded).
 */
export function getConfirmedSalaries(signal?: AbortSignal): Promise<SalaryDetectionDto[]> {
  return request<SalaryDetectionDto[]>("/salary-detections/confirmed", REQUEST_TIMEOUT_MS, signal);
}
/**
 * Triggers a salary detection run. Involves a Gemini round-trip
 * server-side, hence the long timeout. 201 with the outcome; 422 for
 * insufficient income history; 400 when no accounts are connected.
 */
export function runSalaryDetection(): Promise<SalaryRunResult> {
  return request<SalaryRunResult>("/salary-detections/run", RUN_TIMEOUT_MS, undefined, "POST");
}
/** Confirms a pending salary detection (409 on conflicts). */
export function confirmSalary(
  detectionId: number,
  signal?: AbortSignal
): Promise<SalaryDetectionDto> {
  return request<SalaryDetectionDto>(
    `/salary-detections/${detectionId}/confirm`,
    REQUEST_TIMEOUT_MS,
    signal,
    "POST"
  );
}
/** Dismisses a pending salary detection (409 on state conflicts). */
export function dismissSalary(detectionId: number, signal?: AbortSignal): Promise<void> {
  return request<void>(
    `/salary-detections/${detectionId}/dismiss`,
    REQUEST_TIMEOUT_MS,
    signal,
    "POST"
  );
}
async function request<T>(
  path: string,
  timeoutMs: number,
  signal: AbortSignal | undefined,
  method: "GET" | "POST" = "GET"
): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method,
      headers: { "X-User-Id": currentUserId() },
      signal: signal ?? AbortSignal.timeout(timeoutMs),
    });
  } catch (err) {
    // Network/timeout failures must propagate, never be swallowed.
    throw networkError(err);
  }
  if (!response.ok) {
    throw await toSalaryApiError(response);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return response.json() as Promise<T>;
}
