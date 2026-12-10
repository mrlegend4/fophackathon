"use client";

// Backend-backed bank account store. The Java Bank Account API
// (GET/POST /api/bank-accounts, POST …/{id}/disconnect|reconnect,
// DELETE …/{id}) is the ONLY source of truth: backend numeric account ids
// are canonical, no localStorage, no mock fallback, no fabricated
// balances. Follows the use-commitments.ts pattern: module-level state
// read through useSyncExternalStore with an SSR-safe server snapshot, a
// load latch that releases on failure, and an explicit reload().
//
// Mutations never optimistically change state: each action calls the API
// first and only then refreshes the account list from the backend, so a
// failed request leaves the card exactly as it was. Pending mutations are
// tracked to prevent duplicate submissions.
//
// A legacy-shape `banks` view (Bank[] from types.ts) is derived for the
// existing Today / Check / Onboarding consumers, which read
// definition/account/connection — those pages keep working unchanged while
// now seeing backend truth.

import { useCallback, useEffect, useMemo, useSyncExternalStore } from "react";
import type { Bank, BankDefinition } from "@/features/banks/types";
import { bankFromCatalogue } from "@/features/banks/data/bank-catalogue";
import { currentUserId, activeContext, USER_CONTEXT_EVENT } from "@/lib/user-context";
import {
  getBankAccounts,
  connectBankAccount,
  disconnectBankAccount,
  reconnectBankAccount,
  removeBankAccount,
  BankApiError,
  type BankAccount,
  type ConnectBankAccountRequest,
} from "./api";

// --- Store state ---

export type AccountsLoadState = "loading" | "loaded" | "error";

interface AccountsState {
  /** Backend accounts, newest first. */
  accounts: BankAccount[];
  loadState: AccountsLoadState;
  error: string | null;
  /** Backend account ids with an in-flight mutation. */
  mutatingIds: number[];
}

const STORE_EVENT = "commitwise:bank-accounts-changed";

// A separate change announcement for consumers outside the banks feature:
// emitted ONLY after a successful backend mutation (connect/disconnect/
// reconnect/remove), BEFORE the follow-up list refresh, so the
// notification fires even when that refresh later fails. Distinct from
// STORE_EVENT (which fires on every state patch, including plain loads).
// Mirrors the commitments store's commitwise:commitments-updated event.
const CHANGE_EVENT = "commitwise:bank-accounts-updated";

let state: AccountsState = {
  accounts: [],
  loadState: "loading",
  error: null,
  mutatingIds: [],
};

const listeners = new Set<() => void>();

function emit() {
  window.dispatchEvent(new Event(STORE_EVENT));
}

function setState(patch: Partial<AccountsState>) {
  state = { ...state, ...patch };
  emit();
}

function subscribe(callback: () => void) {
  window.addEventListener(STORE_EVENT, callback);
  listeners.add(callback);
  return () => {
    window.removeEventListener(STORE_EVENT, callback);
    listeners.delete(callback);
  };
}

function getSnapshot(): AccountsState {
  return state;
}

const SERVER_SNAPSHOT: AccountsState = {
  accounts: [],
  loadState: "loading",
  error: null,
  mutatingIds: [],
};

// --- Loading ---

let loadStarted = false;
let loadPromise: Promise<void> | null = null;
// Monotonic load sequence: only the NEWEST load's response may write
// state, so an older reload's late response cannot overwrite a newer
// reload's accounts (rapid simulator creations each announce and reload).
let loadSeq = 0;

function loadFromBackend(): Promise<void> {
  if (loadStarted) return loadPromise ?? Promise.resolve();
  loadStarted = true;
  const seq = ++loadSeq;
  // Tag the load with the user it fetches for: a resolve after a context
  // switch is dropped instead of writing another user's data here.
  const loadingForUser = currentUserId();
  loadPromise = getBankAccounts()
    .then((accounts) => {
      if (loadingForUser !== currentUserId()) {
        return; // stale: the context changed while this request was in flight
      }
      if (seq !== loadSeq) {
        return; // stale: a newer reload superseded this load
      }
      setState({ accounts, loadState: "loaded", error: null });
    })
    .catch((err) => {
      if (loadingForUser !== currentUserId()) {
        return; // stale failure for a previous user: not this store's state
      }
      if (seq !== loadSeq) {
        return; // stale failure superseded by a newer reload
      }
      // Honest error state — never mock accounts. Latch releases so a
      // later mount or explicit retry can fetch again.
      loadStarted = false;
      loadPromise = null;
      setState({
        loadState: "error",
        error: err instanceof BankApiError ? err.message : "Could not load your bank accounts",
      });
    });
  return loadPromise;
}

/** Reloads unconditionally (user-facing retry). */
function reload(): Promise<void> {
  loadStarted = false;
  loadPromise = null;
  setState({ loadState: "loading", error: null });
  return loadFromBackend();
}

// External mutation announcer: the admin simulator (Bank Simulator
// mutations happen through the admin API, outside this store's own
// action functions) dispatches the same CHANGE_EVENT after a successful
// backend write — but only in Simulator Mode (see bank-simulator.tsx),
// so the event always concerns the currently active user. The store
// reloads itself so the normal app's account list reflects the change
// without a page reload; the DSS hook also listens to this event and
// invalidates its generation.
if (typeof window !== "undefined") {
  window.addEventListener(CHANGE_EVENT, () => {
    if (activeContext().mode === "simulator") {
      reload();
    }
  });
}

// --- User-context switch protection ---
// The store's loads are tagged with the user they fetch for (see
// loadFromBackend): a load started under one user can never write into
// the store after the context switched to another user (in-flight
// stale protection), and a context switch resets the data + latch so
// the next load fetches the new user's records.

/** Clears user-specific data and releases the load latch on a user
 *  context switch. Exported for the user-context module wiring; the
 *  page reload that follows the switch makes this belt-and-braces. */
export function resetForUserChange(): void {
  loadStarted = false;
  loadPromise = null;
  state = {
    accounts: [],
    loadState: "loading",
    error: null,
    mutatingIds: [],
  };
  emit();
}

if (typeof window !== "undefined") {
  window.addEventListener(USER_CONTEXT_EVENT, resetForUserChange);
}

/** Synchronous read of the store's load state. Lets mutation callers
 *  check whether the post-mutation refresh GET succeeded without waiting
 *  for a re-render (the module state updates synchronously inside
 *  loadFromBackend). Read-only; not a second loading mechanism. */
export function readAccountsLoadState(): AccountsLoadState {
  return state.loadState;
}

// --- Mutations (backend first, refresh after success) ---

function withMutation<T>(id: number, action: () => Promise<T>): Promise<MutationOutcome<T>> {
  // Prevent double-submission while a mutation is in flight.
  if (state.mutatingIds.includes(id)) {
    return Promise.reject(new Error("An action is already in progress for this account"));
  }
  setState({ mutatingIds: [...state.mutatingIds, id] });
  return action()
    .then((result) => {
      // The backend mutation succeeded: announce the data change NOW,
      // before the refresh, so consumers refetch their derived data
      // (e.g. Safe to Spend) even if the refresh GET then fails.
      window.dispatchEvent(new Event(CHANGE_EVENT));
      return refreshAfterMutation().then(() => ({
        result,
        // loadFromBackend records success or the error state
        // synchronously; the refresh outcome tells the caller whether
        // the visible list is current without hiding the mutation's own
        // result.
        listRefreshed: readAccountsLoadState() === "loaded",
      }));
    })
    .finally(() => {
      setState({ mutatingIds: state.mutatingIds.filter((x) => x !== id) });
    });
}

/** Refreshes the list from the backend after a successful mutation —
 *  never trusts a locally-patched copy. */
function refreshAfterMutation(): Promise<void> {
  loadStarted = false;
  loadPromise = null;
  return loadFromBackend();
}

function connectAccount(request: ConnectBankAccountRequest): Promise<MutationOutcome<BankAccount>> {
  return connectBankAccount(request).then((created) => {
    // Backend mutation succeeded: announce before the refresh (which may
    // fail) so consumers still refetch their derived data.
    window.dispatchEvent(new Event(CHANGE_EVENT));
    return refreshAfterMutation().then(() => ({
      result: created,
      listRefreshed: readAccountsLoadState() === "loaded",
    }));
  });
}

function disconnectAccount(id: number): Promise<MutationOutcome<BankAccount>> {
  return withMutation(id, () => disconnectBankAccount(id));
}

function reconnectAccount(id: number): Promise<MutationOutcome<BankAccount>> {
  return withMutation(id, () => reconnectBankAccount(id));
}

function removeAccount(id: number): Promise<MutationOutcome<void>> {
  return withMutation(id, () => removeBankAccount(id));
}

// --- Legacy-shape compat view (Today / Check / Onboarding) ---

function toCompatBank(account: BankAccount): Bank {
  const definition = bankFromCatalogue(account.bankName) as BankDefinition;
  const hasBalance = account.availableBalance !== null;
  return {
    definition,
    // Null-balance accounts carry no balance to display or sum: the
    // compat view shows them without account data rather than RM0.
    account: hasBalance
      ? {
          id: String(account.id),
          bankId: definition.id,
          accountName: account.accountHolderName,
          accountType: account.accountType,
          maskedNumber: account.maskedAccountNumber,
          balance: account.availableBalance as number,
        }
      : null,
    connection: account.connected
      ? {
          accountId: String(account.id),
          status: "connected" as const,
          connectedAt: "",
          lastSyncedAt: null,
        }
      : null,
  };
}

/** Subscribes to successful account mutations (CHANGE_EVENT) — for
 *  consumers outside the banks feature (e.g. the Safe to Spend hook)
 *  that need to refetch derived data when the persisted account set
 *  changed. Returns an unsubscribe function. */
export function onAccountsChanged(listener: () => void): () => void {
  window.addEventListener(CHANGE_EVENT, listener);
  return () => window.removeEventListener(CHANGE_EVENT, listener);
}

// --- The hook ---

export interface MutationOutcome<T> {
  /** The backend mutation response (authoritative, even when the
   *  follow-up list refresh failed). */
  result: T;
  /** False when the post-mutation GET failed: the visible list may be
   *  stale until the user retries (the store's error state and Retry
   *  action are already exposed for exactly this). */
  listRefreshed: boolean;
}

export interface UseBanksResult {
  /** Raw backend accounts, newest first (Accounts page). */
  accounts: BankAccount[];
  /** Legacy-shape view for existing consumers (Today/Check). */
  banks: Bank[];
  loadState: AccountsLoadState;
  error: string | null;
  /** True while the initial GET is pending. */
  loading: boolean;
  reload: () => Promise<void>;
  connect: (request: ConnectBankAccountRequest) => Promise<MutationOutcome<BankAccount>>;
  disconnect: (id: number) => Promise<MutationOutcome<BankAccount>>;
  reconnect: (id: number) => Promise<MutationOutcome<BankAccount>>;
  remove: (id: number) => Promise<MutationOutcome<void>>;
  /** True while a mutation is in flight for the account. */
  isMutating: (id: number) => boolean;
}

export function useBanks(): UseBanksResult {
  const snapshot = useSyncExternalStore(subscribe, getSnapshot, () => SERVER_SNAPSHOT);

  // Mount triggers the initial load (idempotent via the latch).
  useEffect(() => {
    void loadFromBackend();
  }, []);

  const banks = useMemo(() => snapshot.accounts.map(toCompatBank), [snapshot.accounts]);

  const handleReload = useCallback(() => reload(), []);
  const handleConnect = useCallback(
    (request: ConnectBankAccountRequest) => connectAccount(request),
    []
  );
  const handleDisconnect = useCallback((id: number) => disconnectAccount(id), []);
  const handleReconnect = useCallback((id: number) => reconnectAccount(id), []);
  const handleRemove = useCallback((id: number) => removeAccount(id), []);
  const isMutating = useCallback(
    (id: number) => snapshot.mutatingIds.includes(id),
    [snapshot.mutatingIds]
  );

  return useMemo(
    () => ({
      accounts: snapshot.accounts,
      banks,
      loadState: snapshot.loadState,
      error: snapshot.error,
      loading: snapshot.loadState === "loading",
      reload: handleReload,
      connect: handleConnect,
      disconnect: handleDisconnect,
      reconnect: handleReconnect,
      remove: handleRemove,
      isMutating,
    }),
    [snapshot, banks, handleReload, handleConnect, handleDisconnect, handleReconnect, handleRemove, isMutating]
  );
}
