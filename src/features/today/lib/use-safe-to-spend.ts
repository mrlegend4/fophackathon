"use client";

import { useCallback, useEffect, useState } from "react";
import {
  ApiError,
  fetchSafeToSpend,
  type DssResponse,
} from "@/features/safetospend/lib/api";
import { onCommitmentsChanged } from "@/features/commitments/lib/use-commitments";
import { onAccountsChanged } from "@/features/banks/lib/use-banks";
import { onSalariesChanged } from "@/features/income/lib/use-salaries";
import { USER_CONTEXT_EVENT } from "@/lib/user-context";

// The Today page's Safe to Spend data, straight from the Java engine.
// The response is the sole source of truth for every financial figure
// shown; nothing here recalculates or transforms the values. Handles the
// three UI states explicitly: loading, success, and failure — where
// failure distinguishes the backend's machine-readable configuration
// codes (422) from network/server errors, so the page can prompt the
// right action instead of inventing numbers.
//
// The engine's inputs (confirmed commitments) can change while the page
// is open: confirming or dismissing a detection on the Commitments page
// alters C and therefore DSS. The hook subscribes to the commitment
// store's change announcement — emitted only AFTER a successful backend
// confirm/dismiss — and refetches in response. The event never fires
// from this hook's own fetches, so the loop cannot self-sustain.

export interface SafeToSpendState {
  /** The backend response; null until the first successful fetch. */
  data: DssResponse | null;
  /** True while the initial GET is pending. */
  loading: boolean;
  /**
   * A configuration-required state: the backend's 422 error code
   * (SETTINGS_REQUIRED, NO_CONNECTED_ACCOUNTS, INCOME_REQUIRED,
   * PAYDAY_STALE, COMMITMENT_SCHEDULE_STALE, ACCOUNT_BALANCE_MISSING) with
   * its user-facing message. Null when the request succeeded.
   */
  configError: { code: string; message: string } | null;
  /** Network/server failure message; null otherwise. */
  error: string | null;
  /** Reloads from the backend (also used after settings changes). */
  refresh: () => void;
}

// Coalesces concurrent GET /api/safetospend calls into one request,
// freshness-aware via a module-level generation counter.
//
// Every data-mutation event (commitment confirm/dismiss, account
// connect/disconnect/reconnect/remove) invalidates the current
// generation: the next fetch must observe post-mutation backend state.
// A request records the generation it started at:
//   - concurrent consumers at the SAME generation share one Promise
//     (the Today hero and Next Payday still coalesce into one GET);
//   - a consumer at a NEWER generation starts its own request instead
//     of joining an older in-flight Promise (which would deliver stale
//     pre-mutation data);
//   - an older Promise's finally handler never clears a newer Promise's
//     slot (guarded by identity comparison).
// No loop is possible: fetching never bumps the generation — only
// external mutation events do.
let dssGeneration = 0;

interface DssInFlight {
  promise: Promise<DssResponse>;
  generation: number;
}

let inFlight: DssInFlight | null = null;

/** Invalidates the current generation: the next fetch must reflect
 *  post-mutation state. Called only by external data-change events. */
function invalidateDssGeneration(): void {
  dssGeneration++;
}

function fetchDssShared(): Promise<DssResponse> {
  const generation = dssGeneration;
  if (inFlight !== null && inFlight.generation === generation) {
    // Same-generation callers share the in-flight request.
    return inFlight.promise;
  }
  // Either nothing is in flight, or it belongs to an older generation:
  // start a fresh request for the current generation.
  const promise = fetchSafeToSpend().finally(() => {
    // An older request must never clear a newer one's slot.
    if (inFlight !== null && inFlight.promise === promise) {
      inFlight = null;
    }
  });
  inFlight = { promise, generation };
  return promise;
}

export function useSafeToSpend(): SafeToSpendState {
  const [data, setData] = useState<DssResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [configError, setConfigError] = useState<{ code: string; message: string } | null>(null);
  const [error, setError] = useState<string | null>(null);
  // Bumped by refresh() to re-run the fetch effect.
  const [reloadToken, setReloadToken] = useState(0);

  useEffect(() => {
    let cancelled = false;
    fetchDssShared()
      .then((result) => {
        if (cancelled) return;
        setData(result);
        setConfigError(null);
        setError(null);
      })
      .catch((err) => {
        if (cancelled) return;
        setData(null);
        if (err instanceof ApiError && err.status === 422) {
          // Configuration incomplete: show the honest reason, never a
          // fabricated number.
          setConfigError({ code: err.code, message: err.message });
          setError(null);
        } else if (err instanceof ApiError) {
          setError(err.message);
          setConfigError(null);
        } else {
          setError(
            err instanceof Error
              ? err.message
              : "Could not reach the CommitWise backend."
          );
          setConfigError(null);
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [reloadToken]);

  // A confirmed commitment change (confirm/dismiss succeeded on the
  // backend) makes the engine's C — and therefore DSS — stale. The
  // invalidation bumps the shared generation so any in-flight (or
  // about-to-start) fetch cannot serve post-mutation consumers
  // pre-mutation data; the reload token then re-runs the fetch effect.
  // The commitment store emits this event only after its own successful
  // API call, and never in response to this hook, so no fetch loop can
  // form (fetching itself never bumps the generation).
  useEffect(() => {
    const unsubscribe = onCommitmentsChanged(() => {
      invalidateDssGeneration();
      setReloadToken((token) => token + 1);
    });
    return unsubscribe;
  }, []);

  // An account mutation (connect/disconnect/reconnect/remove succeeded
  // on the backend) changes the engine's B — the aggregate balance — and
  // can flip DSS to a configuration state (e.g. NO_CONNECTED_ACCOUNTS).
  // Same invalidation + refetch mechanism. Same-token consumers still
  // coalesce into one GET.
  useEffect(() => {
    const unsubscribe = onAccountsChanged(() => {
      invalidateDssGeneration();
      setReloadToken((token) => token + 1);
    });
    return unsubscribe;
  }, []);

  // A salary mutation (confirm/dismiss succeeded on the backend) changes
  // the engine's eligible income and next payday — and therefore DSS.
  // Same invalidation + refetch mechanism; the salary store emits only
  // after its own successful API call, never in response to this hook.
  useEffect(() => {
    const unsubscribe = onSalariesChanged(() => {
      invalidateDssGeneration();
      setReloadToken((token) => token + 1);
    });
    return unsubscribe;
  }, []);

  // A user-context switch (Demo <-> Simulator) makes every engine figure
  // stale. The generation bump guarantees an in-flight request started
  // under the previous user can never be joined by post-switch
  // consumers; the reload token re-runs the fetch under the new context.
  // (The setMode flow also reloads the page, making this belt-and-braces.)
  useEffect(() => {
    const handler = () => {
      invalidateDssGeneration();
      setReloadToken((token) => token + 1);
    };
    window.addEventListener(USER_CONTEXT_EVENT, handler);
    return () => window.removeEventListener(USER_CONTEXT_EVENT, handler);
  }, []);

  const refresh = useCallback(() => {
    // A user- or settings-triggered refresh must observe current state:
    // invalidate so it cannot join an older in-flight request. This is
    // user-driven, never fired by the fetch itself, so no loop.
    invalidateDssGeneration();
    setReloadToken((token) => token + 1);
  }, []);

  return { data, loading, configError, error, refresh };
}
