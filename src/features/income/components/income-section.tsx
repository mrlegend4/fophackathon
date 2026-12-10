"use client";

import { useState } from "react";
import { formatRm } from "@/lib/format";
import { useSalaries } from "../lib/use-salaries";
import type { SalaryDetectionDto } from "../lib/salary-api";
import { SalaryApiError } from "../lib/salary-api";
import { SparklesIcon } from "@/components/icons";

// The Income tab of the Commitments page — moved from the former
// standalone /income page with its layout, hierarchy and behaviour
// unchanged. Every record comes from the Java salary-detection API
// (GET /api/salary-detections/confirmed + /pending); the Safe to Spend
// engine's eligibility rules are untouched — nothing here feeds or
// rewrites the engine. Confirmed income renders green, pending review
// amber, errors red — the existing palette.

const FREQUENCY_LABEL: Record<string, string> = {
  WEEKLY: "Weekly",
  BIWEEKLY: "Every 2 weeks",
  MONTHLY: "Monthly",
  QUARTERLY: "Quarterly",
  YEARLY: "Yearly",
};

function frequencyLabel(freq: string): string {
  return FREQUENCY_LABEL[freq] ?? freq;
}

/** "7 Dec 2026" from an ISO date; null-safe. */
function formatDate(iso: string | null): string {
  if (!iso) return "—";
  const [y, m, d] = iso.split("-").map(Number);
  return new Intl.DateTimeFormat("en-MY", {
    day: "numeric",
    month: "short",
    year: "numeric",
  }).format(new Date(y, m - 1, d));
}

// Monthly-equivalent factors for the presentation total. These are
// DISPLAY conversions only — the engine always uses each record's raw
// amount and its own eligibility rules. Salaries and other fixed-
// amount recurring sources convert predictably; variable income is
// excluded from the total entirely and shown separately in the list.
const MONTHS_PER: Record<string, number> = {
  WEEKLY: 52 / 12,
  BIWEEKLY: 26 / 12,
  MONTHLY: 1,
  QUARTERLY: 1 / 3,
  YEARLY: 1 / 12,
};

/** Recurring, fixed-amount sources: SALARY records with a known amount. */
function isPredictableRecurring(salary: SalaryDetectionDto): boolean {
  return salary.incomeType === "SALARY";
}

/** Monthly-equivalent estimate for one recurring source (display only). */
function monthlyEquivalent(salary: SalaryDetectionDto): number {
  const factor = MONTHS_PER[salary.payFrequency];
  if (factor === undefined) return salary.amount; // unknown frequency: show as-is
  return salary.amount * factor;
}

export function IncomeSection() {
  const { pending, confirmed, loadState, error, reload, run, confirm, dismiss } =
    useSalaries();
  const [running, setRunning] = useState(false);
  const [runResult, setRunResult] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionPending, setActionPending] = useState<number | null>(null);

  const handleRun = () => {
    if (running) return; // prevent duplicate submissions
    setRunning(true);
    setRunResult(null);
    setActionError(null);
    run()
      .then(({ newDetections }) => {
        setRunResult(
          newDetections > 0
            ? `${newDetections} new income detection${
                newDetections === 1 ? "" : "s"
              } to review below.`
            : "No new recurring income found in your transaction history."
        );
      })
      .catch((err: unknown) => {
        if (err instanceof SalaryApiError && err.status === 422) {
          setRunResult(
            "Not enough income history to analyse yet. Income detection needs at least 3 recurring income transactions."
          );
        } else {
          setActionError(
            err instanceof Error ? err.message : "Income detection failed. Try again."
          );
        }
      })
      .finally(() => setRunning(false));
  };

  const handleConfirm = (detection: SalaryDetectionDto) => {
    if (actionPending !== null) return;
    setActionPending(detection.id);
    setActionError(null);
    confirm(detection.id)
      .catch((err: unknown) => {
        setActionError(
          err instanceof Error ? err.message : "Confirm failed. Try again."
        );
      })
      .finally(() => setActionPending(null));
  };

  const handleDismiss = (detection: SalaryDetectionDto) => {
    if (actionPending !== null) return;
    setActionPending(detection.id);
    setActionError(null);
    dismiss(detection.id)
      .catch((err: unknown) => {
        setActionError(
          err instanceof Error ? err.message : "Dismiss failed. Try again."
        );
      })
      .finally(() => setActionPending(null));
  };

  // Presentation total: predictable recurring sources only, summed as
  // monthly equivalents. Variable income (FREELANCE/OTHER) never joins
  // this figure — it is listed, clearly labelled, but not guaranteed.
  const recurring = confirmed.filter(isPredictableRecurring);
  const variable = confirmed.filter((s) => !isPredictableRecurring(s));
  const totalMonthly = recurring.reduce(
    (sum, s) => sum + monthlyEquivalent(s),
    0
  );
  const hasMixedFrequencies = recurring.some((s) => s.payFrequency !== "MONTHLY");

  return (
    <div className="flex flex-col gap-5">
      <div>
        <h2 className="text-lg font-bold tracking-tight text-navy">
          Income
        </h2>
        <p className="mt-0.5 text-sm text-muted">
          Your recurring income sources, confirmed by you.
        </p>
      </div>

      <div className="flex flex-col gap-5">
        {loadState === "loading" ? (
            <section
              role="status"
              aria-labelledby="income-summary-heading"
              className="rounded-xl border border-line bg-white p-5"
            >
              <h2 id="income-summary-heading" className="text-xs font-semibold uppercase tracking-widest text-muted">
                Confirmed recurring income
              </h2>
              <p className="mt-3 text-sm text-muted">
                Loading your income sources from the CommitWise backend…
              </p>
            </section>
          ) : loadState === "error" ? (
            <div
              role="alert"
              className="flex flex-col gap-3 rounded-xl border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3.5 sm:flex-row sm:items-center sm:justify-between"
            >
              <div>
                <p className="text-sm font-semibold text-[#CD3D64]">
                  Your income records could not be loaded
                </p>
                <p className="mt-0.5 text-xs text-[#425466]">
                  {error ?? "The CommitWise backend is unreachable."}
                </p>
              </div>
              <button
                type="button"
                onClick={() => void reload()}
                className="inline-flex min-h-[34px] shrink-0 items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
              >
                Try again
              </button>
            </div>
          ) : confirmed.length === 0 && pending.length === 0 ? (
            <section
              aria-labelledby="income-empty-heading"
              className="rounded-xl border border-line bg-white p-6 text-center"
            >
              <h2 id="income-empty-heading" className="text-base font-semibold text-navy">
                No income sources yet
              </h2>
              <p className="mt-2 text-sm leading-6 text-[#425466]">
                Run income detection below to scan your transaction history
                for recurring income, or confirm a detected source to add
                your first one.
              </p>
            </section>
          ) : (
            <>
              {/* Summary: combined predictable recurring income,
                  frequency-aware. Hidden while loading/error so no zero
                  is mistaken for a real total. */}
              {recurring.length > 0 && (
                <section
                  aria-labelledby="income-summary-heading"
                  className="rounded-xl border border-line bg-white p-5"
                >
                  <h2
                    id="income-summary-heading"
                    className="text-xs font-semibold uppercase tracking-widest text-muted"
                  >
                    Total confirmed monthly income
                  </h2>                  <p className="mt-3 text-3xl font-bold tabular-nums tracking-tight text-[#0B7A57]">
                    {formatRm(totalMonthly)}
                  </p>
                  <p className="mt-1.5 text-xs text-muted">
                    {recurring.length} recurring{" "}
                    {recurring.length === 1 ? "source" : "sources"}
                    {hasMixedFrequencies
                      ? " · weekly, biweekly, quarterly and yearly amounts are converted to a monthly equivalent estimate"
                      : ""}
                    . Variable income is listed separately below.
                  </p>
                </section>
              )}

              {/* Confirmed sources. */}
              <section
                aria-labelledby="income-sources-heading"
                className="rounded-xl border border-line bg-white"
              >
                <div className="border-b border-line px-4 py-4 sm:px-5">
                  <h2
                    id="income-sources-heading"
                    className="flex items-center gap-1.5 text-sm font-semibold text-navy"
                  >
                    <span
                      aria-hidden="true"
                      className="h-2 w-2 rounded-full bg-[#0E9F6E]"
                    />
                    Confirmed income sources
                  </h2>
                  <p className="mt-0.5 text-xs text-muted">
                    {recurring.length > 0 || variable.length > 0
                      ? "Each source you confirmed. Only eligible salary feeds Safe to Spend projections."
                      : "No confirmed sources yet."}
                  </p>
                </div>
                {confirmed.length > 0 ? (
                  <ul className="divide-y divide-line">
                    {[...recurring, ...variable].map((salary) => (
                      <li
                        key={salary.id}
                        className="flex items-center gap-3.5 px-4 py-4 sm:px-5"
                      >
                        <div className="min-w-0 flex-1">
                          <p className="truncate text-sm font-medium text-navy">
                            {salary.employer}
                            {salary.incomeType !== "SALARY" && (
                              <span className="ml-2 rounded-full bg-faint px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-muted">
                                {salary.incomeType.toLowerCase()}
                              </span>
                            )}
                          </p>
                          <p className="mt-0.5 truncate text-xs text-muted">
                            {frequencyLabel(salary.payFrequency)} · {salary.bankName}
                            {" · "}
                            Last received {formatDate(salary.lastReceivedDate)}
                          </p>
                          {salary.incomeType !== "SALARY" && (
                            <p className="mt-1 text-[12px] leading-4 text-muted">
                              Variable income — not included in Safe to Spend
                              projections.
                            </p>
                          )}
                        </div>
                        <div className="shrink-0 text-right">
                          <p className="text-sm font-semibold tabular-nums text-[#0B7A57]">
                            {formatRm(salary.amount)}
                          </p>
                          <p className="mt-0.5 text-xs text-muted">
                            Next payday {formatDate(salary.nextPayday)}
                          </p>
                        </div>
                      </li>
                    ))}
                  </ul>
                ) : (
                  <div className="px-4 py-8 text-center sm:px-5">
                    <p className="text-sm font-medium text-navy">
                      No confirmed income
                    </p>
                    <p className="mt-1 text-xs leading-5 text-muted">
                      Confirm a detected source below to add your first
                      income record.
                    </p>
                  </div>
                )}
              </section>
            </>
          )}

          {/* Pending detections — always rendered (independent of the
              summary states above so the run button stays reachable). */}
          <section
            aria-labelledby="income-pending-heading"
            className="flex flex-col gap-4"
          >
            <div className="flex flex-col gap-2 rounded-xl border border-line bg-white p-4 sm:flex-row sm:items-center sm:justify-between">
              <div className="min-w-0">
                <p className="text-sm font-semibold text-navy">
                  Income detection
                </p>
                <p className="mt-0.5 text-xs leading-5 text-muted">
                  Scan your transaction history for recurring income,
                  powered by Gemini AI. Detections need your confirmation
                  before they affect anything.
                </p>
              </div>
              <button
                type="button"
                onClick={handleRun}
                disabled={running}
                className="inline-flex min-h-[44px] shrink-0 items-center gap-1.5 rounded-md border border-transparent bg-indigo px-4 text-xs font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:bg-indigo/50"
              >
                <SparklesIcon size={14} className={running ? "animate-pulse" : undefined} />
                {running ? "Detecting…" : "Run Income Detection"}
              </button>
            </div>

            {runResult && (
              <p
                role="status"
                className="rounded-lg border border-indigo/30 bg-indigo/5 px-4 py-3 text-sm text-indigo-pressed"
              >
                {runResult}
              </p>
            )}

            {actionError && (
              <p
                role="alert"
                className="rounded-lg border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3 text-sm text-[#CD3D64]"
              >
                {actionError}
              </p>
            )}

            <section className="rounded-xl border border-line bg-white">
              <div className="border-b border-line px-4 py-4 sm:px-5">
                <h3
                  id="income-pending-heading"
                  className="flex items-center gap-1.5 text-sm font-semibold text-navy"
                >
                  <span
                    aria-hidden="true"
                    className="h-2 w-2 rounded-full bg-[#D97706]"
                  />
                  Pending Income Detections
                </h3>
                <p className="mt-0.5 text-xs text-muted">
                  Detected recurring income awaiting your confirmation.
                  Pending records never affect Safe to Spend.
                </p>
              </div>
              {loadState === "loading" ? (
                <p className="px-4 py-8 text-center text-sm text-muted">
                  Loading income records from the CommitWise backend…
                </p>
              ) : loadState === "error" ? (
                <p className="px-4 py-8 text-center text-xs leading-5 text-muted">
                  Pending detections could not be loaded. Use Try again
                  above.
                </p>
              ) : pending.length > 0 ? (
                <ul className="divide-y divide-line">
                  {pending.map((detection) => (
                    <PendingRow
                      key={detection.id}
                      detection={detection}
                      pending={actionPending === detection.id}
                      onConfirm={handleConfirm}
                      onDismiss={handleDismiss}
                    />
                  ))}
                </ul>
              ) : (
                <div className="px-4 py-8 text-center sm:px-5">
                  <p className="text-sm font-medium text-navy">
                    No pending income detections
                  </p>
                  <p className="mt-1 text-xs leading-5 text-muted">
                    Run income detection to scan your transaction history
                    for recurring income.
                  </p>
                </div>
              )}
            </section>
          </section>
      </div>
    </div>
  );
}

/** One pending income detection: available API fields + confirm/dismiss. */
function PendingRow({
  detection,
  pending,
  onConfirm,
  onDismiss,
}: {
  detection: SalaryDetectionDto;
  pending: boolean;
  onConfirm: (detection: SalaryDetectionDto) => void;
  onDismiss: (detection: SalaryDetectionDto) => void;
}) {
  return (
    <li className="px-4 py-4 sm:px-5">
      <div className="flex items-center gap-3.5">
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-semibold text-navy">
            {detection.employer}
            {detection.incomeType !== "SALARY" && (
              <span className="ml-2 rounded-full bg-faint px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-muted">
                {detection.incomeType.toLowerCase()}
              </span>
            )}
          </p>
          <p className="mt-0.5 truncate text-xs text-muted">
            {frequencyLabel(detection.payFrequency)} · {detection.bankName}
          </p>
        </div>
        <div className="shrink-0 text-right">
          <p className="text-sm font-semibold tabular-nums text-navy">
            {formatRm(detection.amount)}
          </p>
          <p className="mt-0.5 text-xs text-muted">
            {detection.confidence}% confidence
          </p>
        </div>
      </div>

      {detection.explanation && (
        <p className="mt-2 text-xs leading-5 text-[#425466]">
          {detection.explanation}
        </p>
      )}
      {detection.irregularities && (
        <p className="mt-1 text-xs leading-5 text-[#92400E]">
          {detection.irregularities}
        </p>
      )}
      {detection.supportingTransactionIds.length > 0 && (
        <p className="mt-1.5 text-xs text-muted">
          Based on {detection.supportingTransactionIds.length} matching
          transactions.
        </p>
      )}
      <p className="mt-1 text-xs text-muted">
        Last received {formatDate(detection.lastReceivedDate)} · Next payday{" "}
        {formatDate(detection.nextPayday)}
      </p>

      <div className="mt-3 flex items-center justify-end gap-2">
        <button
          type="button"
          disabled={pending}
          onClick={() => onConfirm(detection)}
          className="inline-flex min-h-[44px] items-center rounded-md border border-transparent bg-indigo px-4 text-xs font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:bg-indigo/50"
        >
          Confirm
        </button>
        <button
          type="button"
          disabled={pending}
          onClick={() => onDismiss(detection)}
          className="inline-flex min-h-[44px] items-center rounded-md border border-indigo/40 bg-white px-4 text-xs font-semibold text-indigo-pressed transition-colors hover:bg-indigo/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:opacity-50"
        >
          Dismiss
        </button>
      </div>
    </li>
  );
}
