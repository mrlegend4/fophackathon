"use client";

import { useRef, useState, type FormEvent } from "react";
import { LockIcon, CheckCircleIcon, AlertCircleIcon } from "@/components/icons";
import {
  getSimulatorStatus,
  AdminApiError,
  type SimulatorStatus,
} from "../lib/admin-api";
import { BankSimulator } from "./bank-simulator";
import { TransactionSimulator } from "./transaction-simulator";
import { ResetSimulator } from "./reset-simulator";
import { ScenarioPresets } from "./scenario-presets";
import {
  currentMode,
  initUserContext,
  setMode,
  setSimulatorUserId,
  returnToDemoMode,
} from "@/lib/user-context";

// The /admin entry: Admin Key unlock + Simulator status + the Demo /
// Simulator mode switch. Bank, transaction and scenario simulators
// arrive in later phases — nothing here fabricates data. This surface
// controls an ISOLATED mock user; normal demo data is never touched.

const KEY_STORAGE = "cw-admin-key"; // sessionStorage: current tab only

// /admin does not mount the app shell, so the user-context module would
// otherwise never initialise on this page — and a re-unlock here would
// re-persist the module's default (demo) over a persisted simulator
// context. Initialise on first admin mount, exactly once (guarded
// internally), before any unlock can write.
let adminContextInitialised = false;
if (typeof window !== "undefined" && !adminContextInitialised) {
  adminContextInitialised = true;
  initUserContext();
}

export function AdminPanel() {
  const [key, setKey] = useState("");
  const [unlocked, setUnlocked] = useState(false);
  const [status, setStatus] = useState<SimulatorStatus | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  // Monotonic sequence for status refreshes: a slow older /status
  // response landing after a newer one is dropped, so concurrent
  // simulator mutations cannot regress the displayed counts.
  const statusSeq = useRef(0);

  const handleUnlock = (event: FormEvent) => {
    event.preventDefault();
    if (loading || key.trim() === "") return;
    setLoading(true);
    setError(null);
    setErrorCode(null);
    getSimulatorStatus(key.trim())
      .then((result) => {
        // 200: authenticated. Record the resolved simulator user id in
        // the shared user context (never a client-invented id) and keep
        // the key for this tab's session only.
        setSimulatorUserId(String(result.simulatorUserId));
        try {
          window.sessionStorage.setItem(KEY_STORAGE, key.trim());
        } catch {
          // Storage unavailable: key lives in memory only.
        }
        setStatus(result);
        setUnlocked(true);
      })
      .catch((err: unknown) => {
        if (err instanceof AdminApiError) {
          setError(err.message);
          setErrorCode(err.code);
        } else {
          setError("Could not reach the CommitWise backend.");
          setErrorCode("NETWORK_ERROR");
        }
      })
      .finally(() => setLoading(false));
  };

  const handleLock = () => {
    try {
      window.sessionStorage.removeItem(KEY_STORAGE);
    } catch {
      // Storage unavailable: nothing to clear.
    }
    setUnlocked(false);
    setStatus(null);
    setKey("");
    setError(null);
    setErrorCode(null);
  };

  /** Refreshes the status counts after a simulator mutation (connected
   *  accounts etc.) — one extra /status call per mutation, not per render.
   *  Stale responses are dropped via the monotonic sequence. */
  const refreshStatus = () => {
    const storedKey = key.trim();
    if (storedKey === "") return;
    const seq = ++statusSeq.current;
    getSimulatorStatus(storedKey)
      .then((result) => {
        if (seq !== statusSeq.current) return; // superseded by a newer refresh
        setStatus(result);
      })
      .catch(() => {
        // Status refresh failure is non-fatal: the mutation already
        // succeeded; the counts refresh on the next successful call.
      });
  };

  // Bumped after a reset or preset outcome so the Bank and Transaction
  // simulators remount and refetch their lists from the actual new state.
  const [simulatorVersion, setSimulatorVersion] = useState(0);

  /** After a reset: refresh status AND remount the sibling simulators so
   *  their lists reflect the cleared (or partially cleared) data. */
  const handleResetCompleted = () => {
    refreshStatus();
    setSimulatorVersion((v) => v + 1);
  };

  /** After a preset outcome: same remount + status refresh — the preset
   *  replaced the simulator dataset with the scenario's records. */
  const handlePresetApplied = () => {
    refreshStatus();
    setSimulatorVersion((v) => v + 1);
  };

  const enterSimulatorMode = () => {
    // setMode persists, dispatches user-context-changed (stores reset,
    // DSS generation invalidates) and reloads the page.
    setMode("simulator");
  };

  const backToDemo = () => {
    returnToDemoMode();
  };

  return (
    <div className="min-h-dvh bg-canvas pb-12">
      <main className="mx-auto max-w-3xl px-4 py-6 sm:px-8 sm:py-8">
        <h1 className="text-xl font-bold tracking-tight text-navy sm:text-2xl">
          CommitWise Admin Simulator
        </h1>
        <p className="mt-1 text-sm text-muted">
          Create and manage isolated mock financial data for the simulator
          user. The original demo data is never modified.
        </p>

        {!unlocked ? (
          <section
            aria-labelledby="admin-unlock-heading"
            className="mt-6 rounded-xl border border-line bg-white p-5"
          >
            <h2
              id="admin-unlock-heading"
              className="flex items-center gap-1.5 text-sm font-semibold text-navy"
            >
              <LockIcon size={15} className="text-muted" />
              Admin access
            </h2>
            <p className="mt-1.5 text-xs leading-5 text-muted">
              Enter the admin key configured on the backend
              (COMMITWISE_ADMIN_KEY). Hackathon-grade shared-secret access —
              not production authentication.
            </p>
            <form onSubmit={handleUnlock} className="mt-4">
              <label
                htmlFor="admin-key-input"
                className="block text-xs font-medium text-[#425466]"
              >
                Admin key
              </label>
              <input
                id="admin-key-input"
                type="password"
                autoComplete="off"
                value={key}
                onChange={(event) => setKey(event.target.value)}
                className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm text-navy focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo sm:max-w-sm"
              />
              <button
                type="submit"
                disabled={loading || key.trim() === ""}
                className="mt-4 inline-flex min-h-[40px] items-center rounded-lg border border-transparent bg-indigo px-4 text-sm font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:bg-indigo/50"
              >
                {loading ? "Checking…" : "Unlock"}
              </button>
            </form>

            {error && (
              <div
                role="alert"
                className="mt-4 rounded-lg border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3 text-sm text-[#CD3D64]"
              >
                <p className="font-semibold">
                  {errorCode === "ADMIN_NOT_CONFIGURED"
                    ? "Admin key not configured on the backend"
                    : errorCode === "ADMIN_NOT_AUTHORIZED"
                      ? "Invalid admin key"
                      : "Could not unlock"}
                </p>
                <p className="mt-0.5 text-xs text-[#425466]">{error}</p>
                {errorCode === "ADMIN_NOT_CONFIGURED" && (
                  <p className="mt-1 text-xs text-[#425466]">
                    Set COMMITWISE_ADMIN_KEY in the backend environment or
                    backend/.env and restart the backend, then try again.
                  </p>
                )}
              </div>
            )}
          </section>
        ) : (
          status && (
            <>
              {/* Simulator status — every figure straight from the
                  backend response; nothing invented. */}
              <section
                aria-labelledby="admin-status-heading"
                className="mt-6 rounded-xl border border-line bg-white p-5"
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <h2
                      id="admin-status-heading"
                      className="flex items-center gap-1.5 text-sm font-semibold text-navy"
                    >
                      <CheckCircleIcon size={15} className="text-[#0B7A57]" />
                      Admin API connected
                    </h2>
                    <p className="mt-0.5 text-xs text-muted">
                      Simulator User ID {status.simulatorUserId} (resolved by
                      the backend, never assumed).
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={handleLock}
                    className="inline-flex min-h-[34px] items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
                  >
                    Lock admin
                  </button>
                </div>

                <dl className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-3">
                  <div className="rounded-lg bg-faint px-3 py-2.5">
                    <dt className="text-[11px] text-muted">Connected accounts</dt>
                    <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
                      {status.connectedAccounts}
                    </dd>
                  </div>
                  <div className="rounded-lg bg-faint px-3 py-2.5">
                    <dt className="text-[11px] text-muted">Transactions</dt>
                    <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
                      {status.transactions}
                    </dd>
                  </div>
                  <div className="rounded-lg bg-faint px-3 py-2.5">
                    <dt className="text-[11px] text-muted">Commitments</dt>
                    <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
                      {status.commitments}
                    </dd>
                  </div>
                  <div className="rounded-lg bg-faint px-3 py-2.5">
                    <dt className="text-[11px] text-muted">Pending income detections</dt>
                    <dd className="mt-0.5 text-sm font-semibold tabular-nums text-[#92400E]">
                      {status.pendingIncomeDetections}
                    </dd>
                  </div>
                  <div className="rounded-lg bg-faint px-3 py-2.5">
                    <dt className="text-[11px] text-muted">Confirmed income detections</dt>
                    <dd className="mt-0.5 text-sm font-semibold tabular-nums text-[#0B7A57]">
                      {status.confirmedIncomeDetections}
                    </dd>
                  </div>
                </dl>
                <p className="mt-3 text-xs leading-5 text-muted">
                  Operations on this page affect only the dedicated Simulator
                  User. The original demo user&apos;s data is never modified.
                </p>
              </section>

              {/* Mode switch */}
              <section
                aria-labelledby="admin-mode-heading"
                className="mt-4 rounded-xl border border-line bg-white p-5"
              >
                <h2
                  id="admin-mode-heading"
                  className="flex items-center gap-1.5 text-sm font-semibold text-navy"
                >
                  <AlertCircleIcon size={15} className="text-[#D97706]" />
                  Application mode
                </h2>
                <p className="mt-1.5 text-xs leading-5 text-muted">
                  {currentMode() === "simulator"
                    ? "The normal app is currently viewing SIMULATOR data."
                    : "The normal app is currently viewing the original demo data."}
                  {" "}
                  Switching resets loaded data and reloads the app under the
                  selected user.
                </p>
                <div className="mt-4 flex flex-wrap gap-2.5">
                  <button
                    type="button"
                    onClick={enterSimulatorMode}
                    disabled={currentMode() === "simulator"}
                    className="inline-flex min-h-[38px] items-center rounded-md border border-transparent bg-indigo px-4 text-xs font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:bg-indigo/50"
                  >
                    Enter Simulator Mode
                  </button>
                  <button
                    type="button"
                    onClick={backToDemo}
                    disabled={currentMode() === "demo"}
                    className="inline-flex min-h-[38px] items-center rounded-md border border-line-strong bg-white px-4 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:opacity-50"
                  >
                    Return to Demo Mode
                  </button>
                </div>
              </section>

              {/* Bank Simulator: list + create + disconnect/reconnect for
                  the Simulator User's accounts. Keyed by simulatorVersion
                  so a reset remounts it against cleared data. */}
              <BankSimulator
                key={`bank-${simulatorVersion}`}
                adminKey={key.trim()}
                onAccountsChanged={refreshStatus}
              />

              {/* Transaction Simulator: income/expense/transfer creation
                  + grouped history for the Simulator User. */}
              <TransactionSimulator
                key={`tx-${simulatorVersion}`}
                adminKey={key.trim()}
                onAccountsChanged={refreshStatus}
              />

              {/* Reset Simulator: destructive, typed-confirmation reset of
                  the Simulator User's financial data. */}
              <ResetSimulator
                adminKey={key.trim()}
                onResetCompleted={handleResetCompleted}
              />

              {/* Scenario Presets: one-click application of the five
                  server-owned demo scenarios (replaces simulator data). */}
              <ScenarioPresets
                adminKey={key.trim()}
                onPresetApplied={handlePresetApplied}
              />

              <p className="mt-6 text-xs text-muted">
                The Admin Simulator is complete: unlock, bank and transaction
                simulators, reset and scenario presets.
              </p>
            </>
          )
        )}
      </main>
    </div>
  );
}
