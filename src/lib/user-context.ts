"use client";

// Client-side active-user context: the single place the normal feature
// API clients resolve their X-User-Id from. Two modes — the original
// demo user (id "1", the default and the exact pre-admin behaviour)
// and the dedicated Simulator User whose id is resolved at runtime from
// the Admin status endpoint (never hardcoded, never client-invented).
//
// Persistence: only the mode and the resolved simulator user id are
// stored (localStorage, guarded for unavailability/malformed values).
// The Admin Key is NEVER stored here and never travels through this
// module. A fresh installation or missing/corrupt storage defaults to
// Original Demo Mode.
//
// Switching: setMode validates availability, persists, dispatches ONE
// user-context-changed event, resets user-specific stores (the stores
// subscribe themselves) and reloads the page so every feature component
// starts clean under the new context. Other already-open tabs pick the
// change up through the storage event listener below. Loading
// (initUserContext) runs on client mount only; server prerender never
// touches storage. activeContext() lazily restores on first request if
// no mount-time initializer ran.

export type UserMode = "demo" | "simulator";

export const USER_CONTEXT_EVENT = "commitwise:user-context-changed";

const DEMO_USER_ID = "1";
const STORAGE_KEY = "cw-user-context";

let activeMode: UserMode = "demo";
let simulatorUserId: string | null = null;
let initialised = false;

export interface ActiveContext {
  mode: UserMode;
  /** The user id the normal API clients must send right now. */
  userId: string;
}

/** The currently active context. Call at REQUEST time, never at module
 *  import time, so a mode switch is always reflected immediately. */
export function activeContext(): ActiveContext {
  // Request-time resolution: restore the persisted context lazily if no
  // initializer has run yet (a surface that mounts neither the app shell
  // nor the admin panel), so requests never answer with an un-restored
  // default while a persisted context exists.
  if (!initialised && typeof window !== "undefined") {
    initUserContext();
  }
  return {
    mode: activeMode,
    userId: activeMode === "simulator" && simulatorUserId !== null
      ? simulatorUserId
      : DEMO_USER_ID,
  };
}

/** Convenience: the id for the X-User-Id header. */
export function currentUserId(): string {
  return activeContext().userId;
}

/** The active mode ("demo" by default). */
export function currentMode(): UserMode {
  return activeContext().mode;
}

/**
 * Records the Simulator User id resolved by the Admin status endpoint.
 * Does NOT switch the mode by itself and does not fire the event.
 */
export function setSimulatorUserId(id: string): void {
  if (!/^\d+$/.test(id)) {
    return; // malformed ids are ignored — never invent a target user
  }
  simulatorUserId = id;
  persist();
}

/**
 * Switches the active mode. Simulator Mode requires a previously
 * resolved simulator user id (call setSimulatorUserId after a
 * successful authenticated status response). On success: persists,
 * dispatches the single user-context-changed event (the module stores
 * and the DSS generation subscribe to it), then reloads the page so
 * every feature remounts under the new context. Returns false when the
 * switch was refused (no resolved simulator id yet).
 */
export function setMode(mode: UserMode): boolean {
  if (mode === "simulator" && simulatorUserId === null) {
    return false;
  }
  if (mode === activeMode && initialised) {
    return true; // no-op: same mode, no reload churn
  }
  activeMode = mode;
  persist();
  if (typeof window !== "undefined") {
    window.dispatchEvent(new Event(USER_CONTEXT_EVENT));
    // Full reload: guarantees no stale component-local cache, store or
    // in-flight response survives the switch.
    window.location.reload();
  }
  return true;
}

/** Locks back to Demo Mode (id "1"). */
export function returnToDemoMode(): boolean {
  return setMode("demo");
}

/** True once a simulator user id has been resolved (unlock succeeded). */
export function simulatorResolved(): boolean {
  return simulatorUserId !== null;
}

/**
 * Restores the persisted context on client mount. Missing, malformed or
 * unavailable storage safely falls back to Demo Mode. A persisted
 * simulator context without a stored simulator id is treated as Demo.
 */
export function initUserContext(): void {
  if (initialised || typeof window === "undefined") {
    return;
  }
  initialised = true;
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (raw === null) {
      return; // fresh installation: demo default already set
    }
    const parsed = JSON.parse(raw) as { mode?: unknown; simulatorUserId?: unknown };
    const simId = typeof parsed.simulatorUserId === "string" && /^\d+$/.test(parsed.simulatorUserId)
      ? parsed.simulatorUserId
      : null;
    // Restore the resolved id in both modes so a persisted switch back
    // to Simulator Mode does not require a fresh unlock; only the stored
    // mode decides which user the requests target.
    simulatorUserId = simId;
    if (parsed.mode === "simulator" && simId !== null) {
      activeMode = "simulator";
    } else {
      activeMode = "demo";
    }
    // Anything else (demo, unknown, corrupt) keeps the demo default.
  } catch {
    // Malformed JSON or unavailable storage: demo default stands.
  }
}

// --- Cross-tab synchronisation ---
// setMode reloads the tab that switched, but other already-open tabs
// hold the OLD in-memory context (the user-context-changed event only
// reaches listeners in the same window). The localStorage storage event
// fires in every OTHER tab on the same origin when persist() writes:
// re-read the persisted context there too. Each such tab re-reads, but
// never reloads itself here (in-flight fetches complete; the next
// request already sees the new user, and stale-load protection in the
// feature stores discards responses from the previous user).
if (typeof window !== "undefined") {
  window.addEventListener("storage", (event) => {
    if (event.key !== STORAGE_KEY) return;
    initialised = false;
    activeMode = "demo";
    simulatorUserId = null;
    initUserContext();
    window.dispatchEvent(new Event(USER_CONTEXT_EVENT));
  });
}

function persist(): void {
  if (typeof window === "undefined") {
    return;
  }
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify({
      mode: activeMode,
      simulatorUserId,
    }));
  } catch {
    // Storage unavailable (private mode/quota): context lives in memory
    // only; the app still works, the mode just does not survive reload.
  }
}
