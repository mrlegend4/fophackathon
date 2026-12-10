"use client";

// Admin Simulator API client. Separate from every normal feature
// client: these requests carry X-Admin-Key (never X-User-Id for a
// target user — the backend resolves the simulator user server-side)
// and are only called from the /admin route after an explicit unlock.
//
// The Admin Key is a runtime value supplied by the person operating the
// panel. It lives in the admin component's state (and optionally the
// current tab's sessionStorage for convenience) — never in source code,
// never in NEXT_PUBLIC_*, never in URLs, never logged, and never sent
// to normal feature APIs. Hackathon-grade shared-secret authentication;
// not a replacement for real auth.

const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL ??
  "http://localhost:8080/api";
const REQUEST_TIMEOUT_MS = 8000;

export class AdminApiError extends Error {
  /** Machine-readable code, or HTTP_<status> for non-JSON bodies. */
  readonly code: string;
  /** HTTP status; 0 for network failures. */
  readonly status: number;

  constructor(code: string, message: string, status: number) {
    super(message);
    this.name = "AdminApiError";
    this.code = code;
    this.status = status;
  }
}

async function toAdminApiError(response: Response): Promise<AdminApiError> {
  let code = `HTTP_${response.status}`;
  let message = `Request failed with status ${response.status}`;
  try {
    const text = await response.text();
    if (text) {
      try {
        const body = JSON.parse(text) as { error?: unknown; message?: unknown };
        if (typeof body.error === "string") code = body.error;
        if (typeof body.message === "string") message = body.message;
      } catch {
        // Non-JSON body: keep defaults.
      }
    }
  } catch {
    // Body already consumed: defaults stand.
  }
  return new AdminApiError(code, message, response.status);
}

function networkError(): AdminApiError {
  return new AdminApiError(
    "NETWORK_ERROR",
    "Could not reach the CommitWise backend.",
    0
  );
}

// --- Status contract (Java: SimulatorDtos.SimulatorStatusDto) ---
// Exact fields from the backend DTO — nothing invented:
// simulatorUserExists, simulatorUserId, adminKeyConfigured,
// connectedAccounts, transactions, commitments,
// pendingIncomeDetections, confirmedIncomeDetections.

export interface SimulatorStatus {
  simulatorUserExists: boolean;
  simulatorUserId: number;
  adminKeyConfigured: boolean;
  connectedAccounts: number;
  transactions: number;
  commitments: number;
  pendingIncomeDetections: number;
  confirmedIncomeDetections: number;
}

/**
 * Fetches the simulator status. NOTE: this call CREATES the simulator
 * user on the backend's first successful invocation (idempotent after).
 * Call only on an explicit unlock attempt — never on app startup or
 * page navigation.
 */
export function getSimulatorStatus(adminKey: string): Promise<SimulatorStatus> {
  return fetch(`${API_BASE}/admin/simulator/status`, {
    headers: { "X-Admin-Key": adminKey },
    signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  })
    .then(async (response) => {
      if (!response.ok) {
        throw await toAdminApiError(response);
      }
      return response.json() as Promise<SimulatorStatus>;
    })
    .catch((err: unknown) => {
      if (err instanceof AdminApiError) throw err;
      throw networkError();
    });
}

// --- Bank simulator contracts (Java: SimulatorDtos) ---

/** One simulated account — masked number only, exactly the backend DTO. */
export interface SimulatedAccount {
  id: number;
  bankName: string;
  accountHolderName: string;
  maskedAccountNumber: string;
  accountType: string;
  availableBalance: number;
  connected: boolean;
}

export interface CreateAccountRequest {
  bankName: string;
  accountHolderName: string;
  accountNumber: string;
  accountType: string;
  openingBalance: number;
}

/** Connection state result for disconnect/reconnect. */
export interface AccountStateResult {
  id: number;
  connected: boolean;
}

/**
 * The Simulator User's active (non-archived) accounts. Admin-key
 * guarded; the simulator user is resolved server-side. Disconnected
 * accounts are included; archived ones are not.
 */
export function listSimulatorAccounts(adminKey: string): Promise<SimulatedAccount[]> {
  return fetch(`${API_BASE}/admin/simulator/accounts`, {
    headers: { "X-Admin-Key": adminKey },
    signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  })
    .then(async (response) => {
      if (!response.ok) {
        throw await toAdminApiError(response);
      }
      return response.json() as Promise<SimulatedAccount[]>;
    })
    .catch((err: unknown) => {
      if (err instanceof AdminApiError) throw err;
      throw networkError();
    });
}

/**
 * Creates a simulated account through the same validation, HMAC
 * fingerprinting and masking pipeline as the user-facing connect.
 * Duplicate accounts (409) and validation errors (400) surface as
 * AdminApiError with the backend's message.
 */
export function createSimulatorAccount(
  adminKey: string,
  request: CreateAccountRequest
): Promise<SimulatedAccount> {
  return fetch(`${API_BASE}/admin/simulator/accounts`, {
    method: "POST",
    headers: { "X-Admin-Key": adminKey, "Content-Type": "application/json" },
    body: JSON.stringify(request),
    signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  })
    .then(async (response) => {
      if (!response.ok) {
        throw await toAdminApiError(response);
      }
      return response.json() as Promise<SimulatedAccount>;
    })
    .catch((err: unknown) => {
      if (err instanceof AdminApiError) throw err;
      throw networkError();
    });
}

/** Disconnects a connected simulator account (record retained). */
export function disconnectSimulatorAccount(
  adminKey: string,
  accountId: number
): Promise<AccountStateResult> {
  return mutateAccount(adminKey, accountId, "disconnect");
}

/** Reconnects a disconnected simulator account (same Account ID). */
export function reconnectSimulatorAccount(
  adminKey: string,
  accountId: number
): Promise<AccountStateResult> {
  return mutateAccount(adminKey, accountId, "reconnect");
}

function mutateAccount(
  adminKey: string,
  accountId: number,
  action: "disconnect" | "reconnect"
): Promise<AccountStateResult> {
  return fetch(`${API_BASE}/admin/simulator/accounts/${accountId}/${action}`, {
    method: "POST",
    headers: { "X-Admin-Key": adminKey },
    signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  })
    .then(async (response) => {
      if (!response.ok) {
        throw await toAdminApiError(response);
      }
      return response.json() as Promise<AccountStateResult>;
    })
    .catch((err: unknown) => {
      if (err instanceof AdminApiError) throw err;
      throw networkError();
    });
}

// --- Transaction simulator contracts (Java: SimulatorDtos) ---

/** The Simulator User's transaction list item — includes transferRef so
 *  the two legs of one transfer can be grouped reliably. */
export interface SimulatorTransaction {
  id: number;
  merchant: string;
  category: string;
  amount: number;
  type: "INCOME" | "EXPENSE" | "TRANSFER" | string;
  transactionDate: string;
  bankAccountId: number;
  bankName: string;
  maskedAccountNumber: string;
  transferRef: string | null;
}

export interface CreateTransactionRequest {
  type: "INCOME" | "EXPENSE" | "TRANSFER";
  accountId: number;
  destinationAccountId?: number;
  merchant?: string;
  category?: string;
  amount: number;
  transactionDate: string;
}

/** INCOME / EXPENSE creation result. */
export interface SimulatedTransactionResult {
  id: number;
  merchant: string;
  category: string;
  amount: number;
  type: string;
  transactionDate: string;
  bankAccountId: number;
  bankName: string;
  maskedAccountNumber: string;
  transferRef: string | null;
  resultingBalance: number;
}

/** TRANSFER result: both legs plus both resulting balances. */
export interface SimulatedTransferResult {
  outgoing: SimulatedTransactionResult;
  incoming: SimulatedTransactionResult;
  sourceBalance: number;
  destinationBalance: number;
}

/** The Simulator User's transactions, newest first. */
export function listSimulatorTransactions(
  adminKey: string
): Promise<SimulatorTransaction[]> {
  return fetch(`${API_BASE}/admin/simulator/transactions`, {
    headers: { "X-Admin-Key": adminKey },
    signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  })
    .then(async (response) => {
      if (!response.ok) {
        throw await toAdminApiError(response);
      }
      return response.json() as Promise<SimulatorTransaction[]>;
    })
    .catch((err: unknown) => {
      if (err instanceof AdminApiError) throw err;
      throw networkError();
    });
}

/**
 * Creates one simulator transaction. The backend owns the operation:
 * INCOME/EXPENSE update one balance and persist one record; TRANSFER
 * moves money between two accounts as two paired legs under one
 * transferRef — the frontend never creates the legs independently.
 */
export function createSimulatorTransaction(
  adminKey: string,
  request: CreateTransactionRequest
): Promise<SimulatedTransactionResult | SimulatedTransferResult> {
  return fetch(`${API_BASE}/admin/simulator/transactions`, {
    method: "POST",
    headers: { "X-Admin-Key": adminKey, "Content-Type": "application/json" },
    body: JSON.stringify(request),
    signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  })
    .then(async (response) => {
      if (!response.ok) {
        throw await toAdminApiError(response);
      }
      return response.json() as Promise<SimulatedTransactionResult | SimulatedTransferResult>;
    })
    .catch((err: unknown) => {
      if (err instanceof AdminApiError) throw err;
      throw networkError();
    });
}

// --- Reset simulator contract (Java: SimulatorDtos.ResetDto) ---

/** Per-stage deletion counts from a successful reset. The reset is
 *  deletion-only: no preset is applied and the simulator is left
 *  empty (simulatorEmpty=true). */
export interface ResetResult {
  salaryDetectionsDeleted: number;
  commitmentDetectionsDeleted: number;
  commitmentsDeleted: number;
  transactionsDeleted: number;
  bankAccountsDeleted: number;
  settingsDeleted: boolean;
  /** True when the simulator is confirmed empty after the clear. */
  simulatorEmpty: boolean;
  message: string;
}

/**
 * Clears the Simulator User's financial data completely (admin-key
 * guarded; the backend resolves the target user server-side). No
 * preset is applied — the simulator stays empty until an
 * administrator applies a scenario. HTTP 200 returns the per-stage
 * deletion counts. A stage failure surfaces as an error response
 * naming the failed stage — the backend honestly reports that earlier
 * stages may already have been cleared (no atomic rollback exists).
 */
export function resetSimulator(adminKey: string): Promise<ResetResult> {
  return fetch(`${API_BASE}/admin/simulator/reset`, {
    method: "POST",
    headers: { "X-Admin-Key": adminKey },
    signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  })
    .then(async (response) => {
      if (!response.ok) {
        throw await toAdminApiError(response);
      }
      return response.json() as Promise<ResetResult>;
    })
    .catch((err: unknown) => {
      if (err instanceof AdminApiError) throw err;
      throw networkError();
    });
}

// --- Scenario preset contract (Java: SimulatorDtos.PresetId / PresetResultDto) ---

/** The five fixed server-owned presets; the client sends only this name. */
export type PresetId =
  | "HEALTHY_FINANCES"
  | "LOW_BALANCE_BEFORE_PAYDAY"
  | "MULTIPLE_INCOME_SOURCES"
  | "COMMITMENT_PRESSURE"
  | "CLUSTERED_REPAYMENT_DATES";

/** Exact backend result: per-stage counts, failed stage, guidance. */
export interface PresetResult {
  preset: string;
  success: boolean;
  failedStage: string | null;
  accountsCreated: number;
  transactionsCreated: number;
  salaryDetectionsCreated: number;
  salaryRecordsConfirmed: number;
  commitmentRecordsConfirmed: number;
  settingsSaved: boolean;
  message: string;
}

/**
 * Applies one of the five server-owned presets to the Simulator User.
 * Only the preset name is sent — never a user id or any record data
 * (the backend owns every definition and resolves the user
 * server-side). HTTP 200 returns the honest per-stage counts; a stage
 * failure returns success=false with the failedStage and recovery
 * guidance in the message.
 */
export function applyScenarioPreset(
  adminKey: string,
  preset: PresetId
): Promise<PresetResult> {
  return fetch(`${API_BASE}/admin/simulator/presets`, {
    method: "POST",
    headers: { "X-Admin-Key": adminKey, "Content-Type": "application/json" },
    body: JSON.stringify({ preset }),
    signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  })
    .then(async (response) => {
      if (!response.ok) {
        throw await toAdminApiError(response);
      }
      return response.json() as Promise<PresetResult>;
    })
    .catch((err: unknown) => {
      if (err instanceof AdminApiError) throw err;
      throw networkError();
    });
}
