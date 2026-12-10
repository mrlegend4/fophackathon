"use client";

import { useRef, useState, type FormEvent } from "react";
import {
  applyScenarioPreset,
  AdminApiError,
  type PresetId,
  type PresetResult,
} from "../lib/admin-api";

// Scenario Presets: one-click application of the five server-owned
// demo scenarios. Every record definition lives in the Java backend
// (the client sends only the preset name); after the backend confirms,
// the result is the honest per-stage counts, and all admin sections +
// the normal app (in Simulator Mode) refresh to the new data. Applying
// a preset REPLACES all current simulator financial data — the
// confirmation dialog makes that explicit before any request.

interface PresetOption {
  id: PresetId;
  name: string;
  explanation: string;
  creates: string;
}

const PRESETS: PresetOption[] = [
  {
    id: "HEALTHY_FINANCES",
    name: "Healthy Finances",
    explanation: "Comfortable balances with a positive daily Safe to Spend.",
    creates:
      "2 connected accounts, salary + living-expense history, 1 confirmed salary, 3 modest commitments, settings.",
  },
  {
    id: "LOW_BALANCE_BEFORE_PAYDAY",
    name: "Low Balance Before Payday",
    explanation:
      "A tight cash squeeze: low balance with commitments due before payday.",
    creates:
      "1 low-balance account, 1 confirmed salary a week away, 3 commitments due before payday, settings.",
  },
  {
    id: "MULTIPLE_INCOME_SOURCES",
    name: "Multiple Income Sources",
    explanation:
      "Salary plus freelance and rental income — only the salary feeds Safe to Spend.",
    creates:
      "2 accounts, 5 transactions incl. a transfer, 3 confirmed income records (salary, freelance, rental), 1 commitment, settings.",
  },
  {
    id: "COMMITMENT_PRESSURE",
    name: "Commitment Pressure",
    explanation:
      "Five recurring obligations take a real bite out of Safe to Spend.",
    creates:
      "1 account, 1 confirmed salary, 5 confirmed commitments (loan, BNPL, utilities, broadband, insurance), settings.",
  },
  {
    id: "CLUSTERED_REPAYMENT_DATES",
    name: "Clustered Repayment Dates",
    explanation:
      "Four repayments due within days of each other, right before payday.",
    creates:
      "1 account, 1 confirmed salary, 4 confirmed commitments all due days 5-8 before payday, settings.",
  },
];

type Outcome =
  | { kind: "idle" }
  | { kind: "success"; result: PresetResult }
  | { kind: "partial"; result: PresetResult }
  | { kind: "failure"; detail: string }
  | { kind: "unknown"; detail: string };

export function ScenarioPresets({
  adminKey,
  onPresetApplied,
}: {
  adminKey: string;
  /** Remounts the sibling simulators + refreshes status after an outcome. */
  onPresetApplied: () => void;
}) {
  const [pending, setPending] = useState<PresetOption | null>(null);
  const [applying, setApplying] = useState(false);
  const [outcome, setOutcome] = useState<Outcome>({ kind: "idle" });
  // Synchronous in-flight guard: React state updates are async, so a
  // pathological double-click would otherwise pass the applying check
  // twice before the re-render disables the button. The ref flips
  // synchronously inside the handler.
  const applyingRef = useRef(false);

  const openConfirm = (option: PresetOption) => {
    if (applyingRef.current) return; // locked while an application runs
    setPending(option);
    setOutcome({ kind: "idle" });
  };

  const closeConfirm = () => {
    if (applyingRef.current) return; // never cancel mid-application
    setPending(null);
  };

  const handleApply = (event: FormEvent) => {
    event.preventDefault();
    if (applyingRef.current || pending === null) return;
    applyingRef.current = true;
    setApplying(true);
    setOutcome({ kind: "idle" });
    applyScenarioPreset(adminKey, pending.id)
      .then((result) => {
        setOutcome(
          result.success
            ? { kind: "success", result }
            : { kind: "partial", result }
        );
        setPending(null);
        onPresetApplied();
        announceToNormalApp();
      })
      .catch((err: unknown) => {
        if (err instanceof AdminApiError) {
          if (err.status === 401) {
            setOutcome({
              kind: "failure",
              detail: "The admin key is no longer valid. Lock and unlock again.",
            });
            setPending(null);
            return;
          }
          // Status 0 is a network failure AFTER submission: the request
          // may or may not have been processed, so the outcome is
          // unknown — never a definite failure claim, never auto-retried.
          if (err.status === 0) {
            setOutcome({
              kind: "unknown",
              detail: err.message,
            });
            setPending(null);
            onPresetApplied();
            announceToNormalApp();
            return;
          }
          // 400 unknown preset / other backend error: show the message.
          setOutcome({ kind: "failure", detail: err.message });
          setPending(null);
          return;
        }
        // Network failure after submission: the result is UNKNOWN — the
        // destructive request may or may not have been processed. Never
        // auto-retry; let the user inspect the refreshed state first.
        setOutcome({
          kind: "unknown",
          detail:
            "The preset result could not be confirmed (network failure). The preset may or may not have been applied. The lists and status below were refreshed — check them before applying again.",
        });
        setPending(null);
        onPresetApplied();
        announceToNormalApp();
      })
      .finally(() => {
        applyingRef.current = false;
        setApplying(false);
      });
  };

  /** In Simulator Mode the normal app's stores refetch on these existing
   *  events (banks + DSS via accounts event; transactions + money + the
   *  salaries store via the simulator event; commitments are read fresh
   *  on navigation). In Demo Mode every listener guards the mode —
   *  demo data untouched. */
  const announceToNormalApp = () => {
    if (typeof window === "undefined") return;
    window.dispatchEvent(new Event("commitwise:simulator-transactions-updated"));
    window.dispatchEvent(new Event("commitwise:bank-accounts-updated"));
  };

  return (
    <section
      aria-labelledby="presets-heading"
      className="mt-4 rounded-xl border border-line bg-white p-5"
    >
      <h2 id="presets-heading" className="text-sm font-semibold text-navy">
        Scenario Presets
      </h2>
      <p className="mt-0.5 text-xs text-muted">
        Apply a complete demo scenario in one step. Every record is defined
        and created by the Java backend; applying a preset replaces all
        current simulator financial data.
      </p>

      {/* Outcome banners */}
      {outcome.kind === "success" && (
        <div
          role="status"
          className="mt-3 rounded-lg border border-[#0E9F6E]/30 bg-[#0E9F6E]/5 px-4 py-3 text-sm text-[#0B7A57]"
        >
          <p className="font-semibold">
            {outcome.result.preset} applied.
          </p>
          <ul className="mt-1.5 text-xs leading-5">
            <li>{outcome.result.accountsCreated} accounts created</li>
            <li>{outcome.result.transactionsCreated} transactions created</li>
            <li>
              {outcome.result.salaryRecordsConfirmed} salary/income records
              confirmed
            </li>
            <li>
              {outcome.result.commitmentRecordsConfirmed} commitments confirmed
            </li>
            <li>
              Settings {outcome.result.settingsSaved ? "saved" : "not saved"}
            </li>
          </ul>
          <p className="mt-1.5 text-xs">Demo data unaffected.</p>
        </div>
      )}
      {outcome.kind === "partial" && (
        <div
          role="alert"
          className="mt-3 rounded-lg border border-[#D97706]/40 bg-[#D97706]/10 px-4 py-3 text-sm text-[#92400E]"
        >
          <p className="font-semibold">
            Partial application — stage &apos;{outcome.result.failedStage}&apos;
            failed.
          </p>
          <ul className="mt-1.5 text-xs leading-5">
            <li>{outcome.result.accountsCreated} accounts created</li>
            <li>{outcome.result.transactionsCreated} transactions created</li>
            <li>
              {outcome.result.salaryRecordsConfirmed} income records confirmed
            </li>
            <li>
              {outcome.result.commitmentRecordsConfirmed} commitments confirmed
            </li>
          </ul>
          <p className="mt-1.5 text-xs leading-5">{outcome.result.message}</p>
          <p className="mt-1 text-xs leading-5">
            This was NOT rolled back: use Reset Simulator, then apply the
            preset again to complete the scenario.
          </p>
        </div>
      )}
      {outcome.kind === "failure" && (
        <div
          role="alert"
          className="mt-3 rounded-lg border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3 text-sm text-[#CD3D64]"
        >
          <p className="font-semibold">Preset could not be applied.</p>
          <p className="mt-1 text-xs leading-5">{outcome.detail}</p>
        </div>
      )}
      {outcome.kind === "unknown" && (
        <div
          role="alert"
          className="mt-3 rounded-lg border border-[#D97706]/40 bg-[#D97706]/10 px-4 py-3 text-sm text-[#92400E]"
        >
          <p className="font-semibold">Preset result unknown.</p>
          <p className="mt-1 text-xs leading-5">{outcome.detail}</p>
        </div>
      )}

      {/* Preset list */}
      <ul className="mt-4 divide-y divide-line rounded-lg border border-line">
        {PRESETS.map((preset) => (
          <li key={preset.id} className="flex items-start gap-3.5 px-4 py-3.5">
            <div className="min-w-0 flex-1">
              <p className="text-sm font-medium text-navy">{preset.name}</p>
              <p className="mt-0.5 text-xs leading-5 text-muted">
                {preset.explanation}
              </p>
              <p className="mt-0.5 text-[12px] leading-4 text-muted">
                Creates: {preset.creates}
              </p>
            </div>
            <button
              type="button"
              onClick={() => openConfirm(preset)}
              disabled={applying}
              className="inline-flex min-h-[32px] shrink-0 items-center rounded-md border border-indigo/40 bg-white px-3 text-xs font-semibold text-indigo-pressed transition-colors hover:bg-indigo/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:opacity-50"
            >
              Apply
            </button>
          </li>
        ))}
      </ul>

      {/* Confirmation dialog */}
      {pending && (
        <form
          onSubmit={handleApply}
          role="dialog"
          aria-label={`Apply ${pending.name}`}
          className="mt-4 rounded-lg border border-indigo/30 bg-faint px-4 py-4"
        >
          <p className="text-sm font-semibold text-navy">
            Apply {pending.name}?
          </p>
          <p className="mt-1.5 text-xs leading-5 text-[#425466]">
            This will replace all existing Simulator financial data with the
            selected scenario. Demo data is not affected. The scenario&apos;s
            accounts, transactions, income records, commitments and settings
            are created by the backend with dates relative to today.
          </p>
          <div className="mt-3 flex flex-wrap justify-end gap-2">
            <button
              type="button"
              onClick={closeConfirm}
              disabled={applying}
              className="inline-flex min-h-[34px] items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={applying}
              className="inline-flex min-h-[34px] items-center rounded-md border border-transparent bg-indigo px-3.5 text-xs font-semibold text-white transition-colors hover:bg-indigo-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:bg-indigo/50"
            >
              {applying ? "Applying…" : "Confirm and Apply"}
            </button>
          </div>
        </form>
      )}
    </section>
  );
}
