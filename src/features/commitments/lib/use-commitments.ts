"use client";

// Shared commitment state so Today, Check and Commitments agree on what is
// confirmed. Follows the use-banks.ts pattern: a module-level store read
// through useSyncExternalStore with an SSR-safe server snapshot, so no
// provider needs to wrap the tree. Backend contracts are unchanged — the
// store only calls the existing api.ts functions and updates its snapshot
// when they succeed.
//
// No mock fallback: backend failures surface as an error state with a
// Retry action, never as silently-substituted demo commitments. The store
// also emits a change event after every successful confirm/dismiss so the
// Safe to Spend hook can refetch (see use-safe-to-spend.ts).

import { useCallback, useEffect, useMemo, useSyncExternalStore } from "react";
import type {
  Commitment,
  CommitmentCategory,
  Frequency,
} from "@/features/commitments/data/mock-commitments";
import {
  fetchCommitments,
  confirmDetection,
  dismissDetection,
  type BackendCommitment,
  type BackendDetection,
} from "./api";
import { currentUserId, currentMode, USER_CONTEXT_EVENT } from "@/lib/user-context";

// A detection as the UI renders it, unified across backend and mock.
export interface DetectionView {
  key: string;
  backendId: number | null;
  merchant: string;
  amount: number;
  frequency: string;
  category: string;
  bank: string;
  confidence: number;
  explanation: string;
  evidenceIds: number[];
}

// --- Backend -> UI mapping (moved from commitments.tsx, behaviour preserved) ---

export function mapFrequency(
  freq: string
): Frequency {
  const map: Record<string, Frequency> = {
    MONTHLY: "Monthly",
    WEEKLY: "Weekly",
    QUARTERLY: "Quarterly",
    YEARLY: "Annual",
  };
  return map[freq] ?? "Monthly";
}

export function bankOf(bankName: string): string {
  // The backend bank name is preserved as-is; unknown banks are NOT
  // mapped to Maybank (that would mislabel commitments). The bank-logo
  // catalogue handles display, with a generic fallback for unknown names.
  return bankName;
}

function dueInDaysFrom(iso: string): number {
  const due = new Date(iso);
  const now = new Date();
  return Math.max(
    0,
    Math.round((due.getTime() - now.getTime()) / (1000 * 60 * 60 * 24))
  );
}

// Unmapped merchants fall back to "Others", matching the original
// commitments.tsx mapping; it renders under the Subscriptions bucket in
// the category filter (no "Others" entry exists in CATEGORIES).
function categoryForMerchant(merchant: string): CommitmentCategory {
  const known: Record<string, CommitmentCategory> = {
    Netflix: "Subscriptions",
    Spotify: "Subscriptions",
    "Gym Membership": "Subscriptions",
    "Mobile Plan": "Subscriptions",
    "TNB Electricity": "Utilities",
    SPayLater: "BNPL",
    "Car Loan Repayment": "Loans",
  };
  return (known[merchant] ?? "Others") as CommitmentCategory;
}

// The ISO next-due date is preserved exactly as the backend reported it;
// dueInDays stays only as a legacy fallback for mock fixtures without a
// schedule. Renderers derive day counts from nextDueDate at render time
// using calendar-date semantics (see calendarDaysUntil).
function backendCommitmentToView(c: BackendCommitment): Commitment {
  return {
    id: `be-${c.id}`,
    name: c.merchant,
    category: categoryForMerchant(c.merchant),
    amount: c.amount,
    frequency: mapFrequency(c.frequency),
    bank: bankOf(c.bankName),
    dueInDays: dueInDaysFrom(c.nextDueDate),
    nextDueDate: c.nextDueDate,
    origin: "detected" as const,
  };
}

function backendDetectionToView(d: BackendDetection): DetectionView {
  return {
    key: `be-${d.id}`,
    backendId: d.id,
    merchant: d.merchant,
    amount: d.estimatedAmount,
    frequency: d.estimatedFrequency,
    category: d.category,
    bank: d.bankName,
    confidence: d.confidence,
    explanation: d.explanation,
    evidenceIds: d.supportingTransactionIds,
  };
}

// --- The store ---

interface CommitmentsState {
  // Confirmed commitments only — a record enters this list exclusively
  // through a successful confirm API call or a successful list fetch,
  // never from pending or dismissed detections.
  commitments: Commitment[];
  detections: DetectionView[];
  dismissed: DetectionView[];
  /** "loading" until the first fetch resolves, "loaded" on success,
   *  "error" when the backend could not be reached. */
  loadState: "loading" | "loaded" | "error";
  /** The fetch failure message; null otherwise. */
  error: string | null;
}

// In-tab notification: the same custom-event pattern use-banks.ts uses,
// so every useCommitments() subscriber re-renders on any store change.
const STORE_EVENT = "commitwise:commitments-changed";

// A separate change announcement for consumers outside the commitment
// feature: emitted ONLY after a successful confirm or dismiss, so e.g.
// the Safe to Spend hook can refetch the engine's numbers without
// subscribing to commitment snapshots. Distinct from STORE_EVENT (which
// fires on every state patch, including load-state transitions).
const CHANGE_EVENT = "commitwise:commitments-updated";

let state: CommitmentsState = {
  commitments: [],
  detections: [],
  dismissed: [],
  loadState: "loading",
  error: null,
};

const listeners = new Set<() => void>();

function emit() {
  window.dispatchEvent(new Event(STORE_EVENT));
}

function setState(patch: Partial<CommitmentsState>) {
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

function getSnapshot(): CommitmentsState {
  return state;
}

// The server snapshot: nothing loaded yet. Prerendered HTML matches the
// first client render before the fetch resolves.
const SERVER_SNAPSHOT: CommitmentsState = {
  commitments: [],
  detections: [],
  dismissed: [],
  loadState: "loading",
  error: null,
};

// Loads from the real backend; on failure records an honest error state.
// A failed load unlatches so a later mount or an explicit retry can fetch
// again — live data already in state is preserved, only the error
// surfaces. No retry loop runs in the background: retries happen only
// when a component mounts or the user asks for one.
let loadStarted = false;
let loadPromise: Promise<void> | null = null;
// Monotonic load sequence: only the NEWEST load's response may write
// state, so an older reload's late response cannot overwrite a newer
// reload's data (mutation reloads and the simulator-event reload can
// overlap).
let loadSeq = 0;

function loadFromBackend(): Promise<void> {
  if (loadStarted) return loadPromise ?? Promise.resolve();
  loadStarted = true;
  const seq = ++loadSeq;
  // Tag the load with the user it fetches for: a resolve after a context
  // switch is dropped instead of writing another user's data here.
  const loadingForUser = currentUserId();
  loadPromise = fetchCommitments()
    .then((result) => {
      if (loadingForUser !== currentUserId()) {
        return; // stale: context changed while this request was in flight
      }
      if (seq !== loadSeq) {
        return; // stale: a newer reload superseded this load
      }
      if (result.source === "live") {
        setState({
          commitments: result.commitments.map(backendCommitmentToView),
          detections: result.detections.map(backendDetectionToView),
          dismissed: [],
          loadState: "loaded",
          error: null,
        });
      } else {
        // Backend unreachable: honest error state, never mock data.
        loadStarted = false;
        loadPromise = null;
        setState({
          loadState: "error",
          error: result.error ?? "Backend unreachable",
        });
      }
    })
    .catch(() => {
      if (loadingForUser !== currentUserId()) {
        return; // stale failure for a previous user
      }
      if (seq !== loadSeq) {
        return; // stale failure superseded by a newer reload
      }
      loadStarted = false;
      loadPromise = null;
      setState({ loadState: "error", error: "Could not load commitments" });
    });
  return loadPromise;
}

// User-facing Retry: refetches from the backend.
function reload(): Promise<void> {
  loadStarted = false;
  loadPromise = null;
  setState({ loadState: "loading", error: null });
  return loadFromBackend();
}

// --- User-context switch protection ---
// Clears user-specific data and releases the latch on a context switch;
// the in-flight tagging above prevents a previous user's late response
// from ever populating the store.

export function resetForUserChange(): void {
  loadStarted = false;
  loadPromise = null;
  state = {
    commitments: [],
    detections: [],
    dismissed: [],
    loadState: "loading",
    error: null,
  };
  emit();
}

if (typeof window !== "undefined") {
  window.addEventListener(USER_CONTEXT_EVENT, resetForUserChange);
}

// --- Simulator mutation refresh ---
// Scenario presets and simulator resets replace the simulator user's
// commitments server-side; the Transaction Simulator / Reset / Preset
// components announce every successful write via this event. The store
// reloads on it — but only in Simulator Mode, so demo commitments are
// never touched by simulator writes (same guard pattern as the banks
// store). Without this, the load latch above would keep serving the
// pre-mutation snapshot on SPA navigation.
if (typeof window !== "undefined") {
  window.addEventListener("commitwise:simulator-transactions-updated", () => {
    if (currentMode() === "simulator") {
      void reload();
    }
  });
}

function confirm(detection: DetectionView): Promise<void> {
  if (detection.backendId === null) return Promise.resolve();
  return confirmDetection(detection.backendId).then((created) => {
    // State mutates only on API success; failures propagate to the caller.
    setState({
      detections: state.detections.filter((d) => d.key !== detection.key),
      commitments: [...state.commitments, backendCommitmentToView(created)],
    });
    // Announce the data change so Safe to Spend (and any other
    // non-commitment consumer) refetches its now-stale numbers.
    window.dispatchEvent(new Event(CHANGE_EVENT));
  });
}

function dismiss(detection: DetectionView): Promise<void> {
  if (detection.backendId === null) return Promise.resolve();
  return dismissDetection(detection.backendId).then(() => {
    setState({
      detections: state.detections.filter((d) => d.key !== detection.key),
      dismissed: [...state.dismissed, detection],
    });
    window.dispatchEvent(new Event(CHANGE_EVENT));
  });
}

export interface UseCommitmentsResult extends CommitmentsState {
  confirm: (detection: DetectionView) => Promise<void>;
  dismiss: (detection: DetectionView) => Promise<void>;
  reload: () => Promise<void>;
}

export function useCommitments(): UseCommitmentsResult {
  const snapshot = useSyncExternalStore(subscribe, getSnapshot, () => SERVER_SNAPSHOT);

  useEffect(() => {
    loadFromBackend();
  }, []);

  const handleConfirm = useCallback((detection: DetectionView) => confirm(detection), []);
  const handleDismiss = useCallback((detection: DetectionView) => dismiss(detection), []);
  const handleReload = useCallback(() => reload(), []);

  return useMemo(
    () => ({
      ...snapshot,
      confirm: handleConfirm,
      dismiss: handleDismiss,
      reload: handleReload,
    }),
    [snapshot, handleConfirm, handleDismiss, handleReload]
  );
}

/** Subscribes to successful confirm/dismiss changes (CHANGE_EVENT) — for
 *  consumers outside the commitments feature that need to know the
 *  persisted commitment set changed, without committing to the store's
 *  snapshot shape. Returns an unsubscribe function. */
export function onCommitmentsChanged(listener: () => void): () => void {
  window.addEventListener(CHANGE_EVENT, listener);
  return () => window.removeEventListener(CHANGE_EVENT, listener);
}
