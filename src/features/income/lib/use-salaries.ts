"use client";

// Shared salary detection state for the Commitments page's Income
// section. Follows the use-commitments.ts pattern: a module-level store
// read through useSyncExternalStore with an SSR-safe server snapshot, a
// load latch that releases on failure, and honest error states — no mock
// fallback. Mutations update the snapshot only after backend success and
// emit a change announcement so the Safe to Spend hook (which consumes
// confirmed eligible salaries through the Java engine) refetches.

import { useCallback, useEffect, useMemo, useSyncExternalStore } from "react";
import {
  getPendingSalaries,
  getConfirmedSalaries,
  runSalaryDetection,
  confirmSalary,
  dismissSalary,
  type SalaryDetectionDto,
} from "./salary-api";
import { currentUserId, currentMode, USER_CONTEXT_EVENT } from "@/lib/user-context";

// --- Store state ---

export type SalariesLoadState = "loading" | "loaded" | "error";

interface SalariesState {
  pending: SalaryDetectionDto[];
  confirmed: SalaryDetectionDto[];
  loadState: SalariesLoadState;
  error: string | null;
}

const STORE_EVENT = "commitwise:salaries-changed";

// Emitted ONLY after a successful backend mutation (confirm/dismiss/run)
// so consumers outside this feature (the Safe to Spend hook) refetch
// their derived data. Distinct from STORE_EVENT (every state patch).
const CHANGE_EVENT = "commitwise:salaries-updated";

let state: SalariesState = {
  pending: [],
  confirmed: [],
  loadState: "loading",
  error: null,
};

const listeners = new Set<() => void>();

function emit() {
  window.dispatchEvent(new Event(STORE_EVENT));
}

function setState(patch: Partial<SalariesState>) {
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

function getSnapshot(): SalariesState {
  return state;
}

const SERVER_SNAPSHOT: SalariesState = {
  pending: [],
  confirmed: [],
  loadState: "loading",
  error: null,
};

// --- Loading ---

let loadStarted = false;
let loadPromise: Promise<void> | null = null;
// Monotonic load sequence: only the NEWEST load's responses may write
// state. A slow older response landing after a newer reload started is
// dropped, so an earlier reload can never overwrite a later one's data
// (the per-user tag below additionally protects across context switches).
let loadSeq = 0;

function loadFromBackend(): Promise<void> {
  if (loadStarted) return loadPromise ?? Promise.resolve();
  loadStarted = true;
  const seq = ++loadSeq;
  // Tag the load with the user it fetches for: a resolve after a context
  // switch is dropped instead of writing another user's data here.
  const loadingForUser = currentUserId();
  loadPromise = Promise.all([
    getPendingSalaries(),
    getConfirmedSalaries(),
  ])
    .then(([pending, confirmed]) => {
      if (loadingForUser !== currentUserId()) {
        return; // stale: context changed while this request was in flight
      }
      if (seq !== loadSeq) {
        return; // stale: a newer reload superseded this load
      }
      setState({ pending, confirmed, loadState: "loaded", error: null });
    })
    .catch(() => {
      if (loadingForUser !== currentUserId()) {
        return; // stale failure for a previous user
      }
      if (seq !== loadSeq) {
        return; // stale failure superseded by a newer reload
      }
      // Honest error state — never mock salary records. Latch releases
      // so a later mount or explicit retry can fetch again.
      loadStarted = false;
      loadPromise = null;
      setState({ loadState: "error", error: "Could not load your salary records" });
    });
  return loadPromise;
}

/** Reloads unconditionally (user-facing retry, or after mutations). */
function reload(): Promise<void> {
  loadStarted = false;
  loadPromise = null;
  return loadFromBackend();
}

// --- User-context switch protection ---
// Clears user-specific data and releases the latch on a context switch;
// in-flight tagging above prevents a previous user's late response from
// ever populating the store.

export function resetForUserChange(): void {
  loadStarted = false;
  loadPromise = null;
  state = {
    pending: [],
    confirmed: [],
    loadState: "loading",
    error: null,
  };
  emit();
}

if (typeof window !== "undefined") {
  window.addEventListener(USER_CONTEXT_EVENT, resetForUserChange);
}

// --- Simulator mutation refresh ---
// The admin Transaction Simulator, Reset Simulator and Scenario Presets
// can replace the simulator user's salary detections server-side (a
// preset confirms income records directly). They announce every
// successful write through the simulator-transactions-updated event;
// this store reloads on it — but only in Simulator Mode, so demo income
// data is never touched by simulator writes (same guard pattern as the
// banks store). Without this, the load latch above would keep serving
// the pre-mutation snapshot on SPA navigation.
if (typeof window !== "undefined") {
  window.addEventListener("commitwise:simulator-transactions-updated", () => {
    if (currentMode() === "simulator") {
      void reload();
    }
  });
}

// --- Mutations (backend first, refresh after success) ---

function confirm(detectionId: number): Promise<SalaryDetectionDto> {
  return confirmSalary(detectionId).then((confirmed) => {
    // Announce before the refresh so consumers refetch even if the
    // refresh GET then fails (mirrors the accounts store).
    window.dispatchEvent(new Event(CHANGE_EVENT));
    return reload().then(() => confirmed);
  });
}

function dismiss(detectionId: number): Promise<void> {
  return dismissSalary(detectionId).then(() => {
    window.dispatchEvent(new Event(CHANGE_EVENT));
    return reload();
  });
}

function run(): Promise<{ newDetections: number }> {
  return runSalaryDetection().then((result) => {
    // Announce the data change (confirm inside the run also mutates
    // confirmed records server-side via created detections? No — a run
    // only creates PENDING records; but the run response is the most
    // current snapshot of pending, so refresh regardless).
    return reload().then(() => ({ newDetections: result.newDetections }));
  });
}

// --- Public subscription for derived-data consumers ---

/** Subscribes to successful salary mutations (CHANGE_EVENT) — for
 *  consumers outside this feature (e.g. the Safe to Spend hook) that
 *  need to refetch when the persisted salary set changed. Returns an
 *  unsubscribe function. */
export function onSalariesChanged(listener: () => void): () => void {
  window.addEventListener(CHANGE_EVENT, listener);
  return () => window.removeEventListener(CHANGE_EVENT, listener);
}

// --- The hook ---

export interface UseSalariesResult extends SalariesState {
  loading: boolean;
  reload: () => Promise<void>;
  run: () => Promise<{ newDetections: number }>;
  confirm: (detectionId: number) => Promise<SalaryDetectionDto>;
  dismiss: (detectionId: number) => Promise<void>;
}

export function useSalaries(): UseSalariesResult {
  const snapshot = useSyncExternalStore(subscribe, getSnapshot, () => SERVER_SNAPSHOT);

  useEffect(() => {
    void loadFromBackend();
  }, []);

  const handleReload = useCallback(() => reload(), []);
  const handleRun = useCallback(() => run(), []);
  const handleConfirm = useCallback((detectionId: number) => confirm(detectionId), []);
  const handleDismiss = useCallback((detectionId: number) => dismiss(detectionId), []);

  return useMemo(
    () => ({
      pending: snapshot.pending,
      confirmed: snapshot.confirmed,
      loadState: snapshot.loadState,
      error: snapshot.error,
      loading: snapshot.loadState === "loading",
      reload: handleReload,
      run: handleRun,
      confirm: handleConfirm,
      dismiss: handleDismiss,
    }),
    [snapshot, handleReload, handleRun, handleConfirm, handleDismiss]
  );
}
