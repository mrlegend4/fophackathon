"use client";

import { useState, type FormEvent } from "react";
import { AlertCircleIcon } from "@/components/icons";
import { resetSimulator, AdminApiError, type ResetResult } from "../lib/admin-api";

// Reset Simulator: clears ALL financial records belonging to the
// dedicated Simulator User (the user identity itself is preserved — the
// backend resolves it server-side) and leaves the simulator EMPTY —
// no preset is applied. Destructive and irreversible, so the
// confirmation dialog requires typing RESET SIMULATOR exactly; the
// backend request fires only after that explicit confirmation. Partial
// failures are reported honestly: the backend offers no cross-file
// atomicity, and a stage failure means earlier stages may already be
// cleared — the UI never claims a rollback.

const CONFIRM_PHRASE = "RESET SIMULATOR";

type Outcome =
  | { kind: "idle" }
  | { kind: "success"; result: ResetResult }
  | { kind: "partial"; detail: string }
  | { kind: "failure"; detail: string }
  | { kind: "unknown"; detail: string };

export function ResetSimulator({
  adminKey,
  onResetCompleted,
}: {
  adminKey: string;
  /** Refresh status + sibling simulator lists after a reset outcome. */
  onResetCompleted: () => void;
}) {
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [phrase, setPhrase] = useState("");
  const [resetting, setResetting] = useState(false);
  const [outcome, setOutcome] = useState<Outcome>({ kind: "idle" });

  const openConfirm = () => {
    if (resetting) return;
    setConfirmOpen(true);
    setPhrase("");
    setOutcome({ kind: "idle" });
  };

  const closeConfirm = () => {
    if (resetting) return; // never cancel mid-reset
    setConfirmOpen(false);
    setPhrase("");
  };

  const handleReset = (event: FormEvent) => {
    event.preventDefault();
    if (resetting) return; // duplicate submission prevention
    if (phrase.trim() !== CONFIRM_PHRASE) return;
    setResetting(true);
    setOutcome({ kind: "idle" });
    resetSimulator(adminKey)
      .then((result) => {
        // HTTP 200 with per-stage counts: the backend completed every
        // stage (a stage failure would have thrown as an error
        // response). Show the honest counts, refresh everything.
        setOutcome({ kind: "success", result });
        setConfirmOpen(false);
        setPhrase("");
        onResetCompleted();
        announceResetToNormalApp();
      })
      .catch((err: unknown) => {
        if (err instanceof AdminApiError) {
          if (err.status === 401) {
            setOutcome({
              kind: "failure",
              detail: "The admin key is no longer valid. Lock and unlock again.",
            });
            setConfirmOpen(false);
            return;
          }
          // 500 STORAGE_ERROR from a failed stage: the backend's message
          // names the stage and states earlier stages may be cleared.
          // Truthful partial state — never a green success.
          setOutcome({
            kind: "partial",
            detail: err.message,
          });
          setConfirmOpen(false);
          onResetCompleted(); // refresh so the UI shows remaining data
          announceResetToNormalApp();
          return;
        }
        // Network failure after submission: the result is UNKNOWN — the
        // request may or may not have been processed. Never auto-retry
        // the destructive request; refresh state first.
        setOutcome({
          kind: "unknown",
          detail:
            "The reset result could not be confirmed (network failure). The reset may or may not have completed. The lists and status below were refreshed — re-check them before deciding whether to reset again.",
        });
        setConfirmOpen(false);
        onResetCompleted();
        announceResetToNormalApp();
      })
      .finally(() => setResetting(false));
  };

  /** In Simulator Mode the normal app's stores must drop the cleared
   *  data: the existing events drive banks, DSS, transactions and
   *  money to refetch. In Demo Mode they ignore the events entirely. */
  const announceResetToNormalApp = () => {
    if (typeof window === "undefined") return;
    window.dispatchEvent(new Event("commitwise:simulator-transactions-updated"));
    window.dispatchEvent(new Event("commitwise:bank-accounts-updated"));
  };

  return (
    <section
      aria-labelledby="reset-sim-heading"
      className="mt-4 rounded-xl border border-[#CD3D64]/30 bg-white p-5"
    >
      <h2
        id="reset-sim-heading"
        className="flex items-center gap-1.5 text-sm font-semibold text-navy"
      >
        <AlertCircleIcon size={15} className="text-[#CD3D64]" />
        Reset Simulator
      </h2>
      <p className="mt-1 text-xs leading-5 text-muted">
        Permanently clears ALL simulator financial data: bank accounts
        (connected, disconnected and archived), transactions,
        commitments, commitment detections, salary detections and user
        settings. The simulator is left EMPTY — no default scenario is
        restored. The Simulator User identity is preserved and the
        original Demo User&apos;s data is never affected. The cleared
        data cannot be recovered; apply a scenario preset separately to
        restore demo data.
      </p>

      {/* Outcome banners */}
      {outcome.kind === "success" && (
        <div
          role="status"
          className="mt-3 rounded-lg border border-[#0E9F6E]/30 bg-[#0E9F6E]/5 px-4 py-3 text-sm text-[#0B7A57]"
        >
          <p className="font-semibold">Simulator data completely cleared.</p>
          <ul className="mt-1.5 text-xs leading-5">
            <li>{outcome.result.salaryDetectionsDeleted} salary detections cleared</li>
            <li>{outcome.result.commitmentDetectionsDeleted} commitment detections cleared</li>
            <li>{outcome.result.commitmentsDeleted} commitments cleared</li>
            <li>{outcome.result.transactionsDeleted} transactions cleared</li>
            <li>{outcome.result.bankAccountsDeleted} bank accounts removed</li>
            <li>
              User settings {outcome.result.settingsDeleted ? "cleared" : "were already absent"}
            </li>
          </ul>
          <p className="mt-1.5 text-xs">
            {outcome.result.simulatorEmpty
              ? "The simulator is now empty — no preset was applied. Apply a scenario preset to restore demo data."
              : "The simulator could not be confirmed empty; re-run the reset."}
          </p>
          <p className="mt-1 text-xs">
            Simulator User preserved · Demo data unaffected.
          </p>
        </div>
      )}
      {outcome.kind === "partial" && (
        <div
          role="alert"
          className="mt-3 rounded-lg border border-[#D97706]/40 bg-[#D97706]/10 px-4 py-3 text-sm text-[#92400E]"
        >
          <p className="font-semibold">Partial reset — some stages failed.</p>
          <p className="mt-1 text-xs leading-5">{outcome.detail}</p>
          <p className="mt-1.5 text-xs leading-5">
            The lists and status were refreshed to show the actual
            remaining data. This was NOT rolled back; re-running the reset
            completes the cleanup.
          </p>
        </div>
      )}
      {outcome.kind === "failure" && (
        <div
          role="alert"
          className="mt-3 rounded-lg border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3 text-sm text-[#CD3D64]"
        >
          <p className="font-semibold">Reset failed.</p>
          <p className="mt-1 text-xs leading-5">{outcome.detail}</p>
        </div>
      )}
      {outcome.kind === "unknown" && (
        <div
          role="alert"
          className="mt-3 rounded-lg border border-[#D97706]/40 bg-[#D97706]/10 px-4 py-3 text-sm text-[#92400E]"
        >
          <p className="font-semibold">Reset result unknown.</p>
          <p className="mt-1 text-xs leading-5">{outcome.detail}</p>
        </div>
      )}

      {!confirmOpen ? (
        <button
          type="button"
          onClick={openConfirm}
          disabled={resetting}
          className="mt-4 inline-flex min-h-[40px] items-center rounded-lg border border-transparent bg-[#CD3D64] px-4 text-sm font-semibold text-white transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#CD3D64] disabled:pointer-events-none disabled:opacity-50"
        >
          {resetting ? "Resetting…" : "Reset Simulator"}
        </button>
      ) : (
        <form
          onSubmit={handleReset}
          role="dialog"
          aria-label="Confirm simulator reset"
          className="mt-4 rounded-lg border border-[#CD3D64]/30 bg-faint px-4 py-4"
        >
          <p className="text-sm font-semibold text-[#CD3D64]">
            This permanently clears simulator financial data and leaves
            the simulator empty.
          </p>
          <ul className="mt-2 list-inside list-disc text-xs leading-5 text-[#425466]">
            <li>All simulator bank accounts will be removed.</li>
            <li>Simulator transactions will be deleted.</li>
            <li>Simulator commitments and commitment detections will be deleted.</li>
            <li>Simulator salary detections will be deleted.</li>
            <li>Simulator user settings will be cleared.</li>
            <li>No default scenario is restored — the simulator stays empty.</li>
            <li>The Simulator User identity remains.</li>
            <li>Demo User data is not affected.</li>
            <li>This operation cannot be undone.</li>
          </ul>
          <label
            htmlFor="reset-confirm-phrase"
            className="mt-3 block text-xs font-medium text-[#425466]"
          >
            Type {CONFIRM_PHRASE} to confirm
          </label>
          <input
            id="reset-confirm-phrase"
            type="text"
            autoComplete="off"
            value={phrase}
            onChange={(event) => setPhrase(event.target.value)}
            disabled={resetting}
            className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm font-semibold tracking-wide text-navy placeholder:text-muted focus:border-[#CD3D64] focus:outline-2 focus:outline-offset-1 focus:outline-[#CD3D64] sm:max-w-xs"
          />
          <div className="mt-4 flex flex-wrap justify-end gap-2">
            <button
              type="button"
              onClick={closeConfirm}
              disabled={resetting}
              className="inline-flex min-h-[38px] items-center rounded-md border border-line-strong bg-white px-4 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={resetting || phrase.trim() !== CONFIRM_PHRASE}
              className="inline-flex min-h-[38px] items-center rounded-md border border-transparent bg-[#CD3D64] px-4 text-xs font-semibold text-white transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#CD3D64] disabled:pointer-events-none disabled:opacity-40"
            >
              {resetting ? "Resetting…" : "Yes, Reset Simulator"}
            </button>
          </div>
        </form>
      )}
    </section>
  );
}
