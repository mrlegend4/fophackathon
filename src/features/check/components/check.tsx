"use client";

import { useMemo, useState, type FormEvent } from "react";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { formatRm } from "@/lib/format";
import { useBanks } from "@/features/banks/lib/use-banks";
import {
  checkPurchase,
  ApiError,
  type PurchaseCheckResponse,
} from "@/features/safetospend/lib/api";
import { useCommitments } from "@/features/commitments/lib/use-commitments";
import { calendarDaysUntil } from "@/features/commitments/data/mock-commitments";

// Quick amounts are presets, not claims about the user's finances.
const QUICK_AMOUNTS = [20, 50, 100, 300];

// Verdict styling derives ONLY from the backend response: safe=true is
// green; unsafe splits amber/red by how negative the backend's safety
// margin is. No TypeScript financial calculation anywhere on this page —
// the Java Purchase Safety calculator is the sole authority.
function verdictOf(result: PurchaseCheckResponse): {
  label: string;
  className: string;
} {
  if (result.safe) {
    return {
      label: "Can buy",
      className: "bg-[#0E9F6E]/10 text-[#0B7A57]",
    };
  }
  if (result.safetyMargin < 0) {
    return {
      label: "Not recommended",
      className: "bg-[#CD3D64]/10 text-[#CD3D64]",
    };
  }
  return {
    label: "Consider waiting",
    className: "bg-[#D97706]/10 text-[#92400E]",
  };
}

// The full purchase check: inputs, quick amounts, the Java engine's
// verdict with its projected balances and safety margin, and practical
// context from the shared commitment store. Submitting calls
// POST /api/safetospend/purchase-check; nothing here writes back to
// balances or transactions. The purchase date defaults to today on the
// backend (no date input exists in the current design).
//
// Account availability gates the form by backend truth: loading disables
// submission, a failed GET shows an honest retry, and zero connected
// accounts shows the connect instruction. These gates are UX only — the
// backend's own validation (422 codes) remains authoritative.
export function Check() {
  const { accounts, loadState, error: accountsError, reload } = useBanks();
  const { commitments } = useCommitments();
  const [product, setProduct] = useState("");
  const [amount, setAmount] = useState("");
  const [result, setResult] = useState<PurchaseCheckResponse | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [configError, setConfigError] = useState<{ code: string; message: string } | null>(null);

  const accountsFailed = loadState === "error";
  const accountsLoading = loadState === "loading";
  const connectedCount = useMemo(
    () => accounts.filter((account) => account.connected).length,
    [accounts]
  );

  // Shared store: confirmed commitments confirmed on the Commitments page
  // appear in this context list on the next render, without a reload.
  // Display context only — the engine's C is calculated in Java.
  const upcoming = useMemo(
    () =>
      [...commitments]
        .filter((c) => c.nextDueDate !== null && calendarDaysUntil(c.nextDueDate, new Date()) <= 7 && calendarDaysUntil(c.nextDueDate, new Date()) >= 0)
        .sort((a, b) => (a.nextDueDate ?? "").localeCompare(b.nextDueDate ?? "")),
    [commitments]
  );

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    // Never submit while the account list is still loading: the backend
    // would answer for state the UI has not confirmed yet.
    if (submitting || accountsLoading) return;
    const parsed = Number(amount);
    if (!product.trim()) {
      setError("Describe what you plan to buy.");
      setResult(null);
      return;
    }
    if (!Number.isFinite(parsed) || parsed <= 0) {
      setError("Enter a valid amount in RM.");
      setResult(null);
      return;
    }
    setError(null);
    setConfigError(null);
    setResult(null);
    setSubmitting(true);
    checkPurchase({ amount: parsed })
      .then((response) => {
        setResult(response);
      })
      .catch((err: unknown) => {
        if (err instanceof ApiError) {
          if (err.status === 422) {
            // Configuration incomplete: the engine's machine-readable
            // reason with its user-facing message. Never a mock result.
            setConfigError({ code: err.code, message: err.message });
          } else {
            setError(err.message);
          }
        } else {
          setError(
            err instanceof Error
              ? err.message
              : "The purchase check could not be completed. Try again."
          );
        }
      })
      .finally(() => {
        setSubmitting(false);
      });
  };

  const verdict = result ? verdictOf(result) : null;

  return (
    <div className="min-h-dvh bg-canvas pb-24 md:pb-8">
      <AppHeader />

      <main className="mx-auto max-w-3xl px-4 py-6 sm:px-8 sm:py-8">
        <h1 className="text-xl font-bold tracking-tight text-navy sm:text-2xl">
          Check
        </h1>
        <p className="mt-1 text-sm text-muted">
          Can you afford it today? A simulated check, nothing is charged.
        </p>

        {accountsFailed ? (
          <div
            role="alert"
            className="mt-6 flex flex-col gap-3 rounded-xl border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3.5 sm:flex-row sm:items-center sm:justify-between"
          >
            <div>
              <p className="text-sm font-semibold text-[#CD3D64]">
                Your bank accounts could not be loaded
              </p>
              <p className="mt-0.5 text-xs text-[#425466]">
                {accountsError ?? "The CommitWise backend is unreachable."}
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
        ) : loadState === "loaded" && connectedCount === 0 ? (
          <section className="mt-6 rounded-xl border border-line bg-white p-6">
            <h2 className="text-base font-semibold text-navy">
              Connect an account to check purchases
            </h2>
            <p className="mt-2 text-sm leading-6 text-[#425466]">
              The check compares the purchase against your safe-to-spend
              amount, which needs at least one connected bank account.
              Connect one on the Accounts page, then come back.
            </p>
          </section>
        ) : (
          <section
            aria-labelledby="check-form-heading"
            className="mt-6 rounded-xl border border-line bg-white p-5 sm:p-6"
          >
            <h2 id="check-form-heading" className="text-base font-semibold text-navy">
              Purchase details
            </h2>

            {accountsLoading && (
              <p role="status" className="mt-2 text-xs text-muted">
                Loading your bank accounts from the CommitWise backend…
              </p>
            )}

            <form onSubmit={handleSubmit} className="mt-4">
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-[1fr_auto]">
                <div>
                  <label
                    htmlFor="purchase-product"
                    className="block text-xs font-medium text-[#425466]"
                  >
                    Purchase name
                  </label>
                  <input
                    id="purchase-product"
                    type="text"
                    value={product}
                    onChange={(event) => setProduct(event.target.value)}
                    placeholder="e.g. New headphones"
                    className="mt-1.5 min-h-[44px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
                  />
                </div>
                <div>
                  <label
                    htmlFor="purchase-amount"
                    className="block text-xs font-medium text-[#425466]"
                  >
                    Amount (RM)
                  </label>
                  <input
                    id="purchase-amount"
                    type="number"
                    inputMode="decimal"
                    min="0"
                    step="0.01"
                    value={amount}
                    onChange={(event) => setAmount(event.target.value)}
                    placeholder="300"
                    className="mt-1.5 min-h-[44px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm tabular-nums text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo sm:w-32"
                  />
                </div>
              </div>

              {/* Quick amounts: presets, clearly labelled. */}
              <div className="mt-3">
                <p className="text-xs font-medium text-[#425466]">
                  Quick amounts
                </p>
                <div className="mt-1.5 flex flex-wrap gap-2">
                  {QUICK_AMOUNTS.map((quick) => (
                    <button
                      key={quick}
                      type="button"
                      onClick={() => setAmount(String(quick))}
                      className="inline-flex min-h-[44px] items-center rounded-full border border-line-strong bg-white px-4 text-xs font-semibold tabular-nums text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
                    >
                      RM {quick}
                    </button>
                  ))}
                </div>
              </div>

              {error && (
                <p role="alert" className="mt-2 text-xs font-medium text-[#CD3D64]">
                  {error}
                </p>
              )}
              <button
                type="submit"
                disabled={submitting || accountsLoading}
                className="mt-4 inline-flex min-h-[44px] w-full items-center justify-center rounded-lg border border-transparent bg-indigo px-4 text-sm font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:bg-indigo/50 sm:w-auto"
              >
                {submitting ? "Checking…" : "Check purchase"}
              </button>
            </form>

            {configError && (
              <div
                role="alert"
                className="mt-4 rounded-lg border border-[#D97706]/30 bg-[#D97706]/5 p-4"
              >
                <p className="text-sm font-semibold text-[#92400E]">
                  Complete your setup to check this purchase
                </p>
                <p className="mt-1.5 text-sm leading-6 text-[#425466]">
                  {configError.message}
                </p>
                <p className="mt-2 text-xs leading-5 text-muted">
                  {configError.code === "SETTINGS_REQUIRED" &&
                    "Set your minimum safety buffer on the Today page first."}
                  {configError.code === "NO_CONNECTED_ACCOUNTS" &&
                    "Connect a bank account on the Accounts page, then come back."}
                  {configError.code === "ACCOUNT_BALANCE_MISSING" &&
                    "One of your connected accounts has no balance configured yet."}
                  {configError.code === "INCOME_REQUIRED" &&
                    "Run salary detection on the Commitments page so your payday can be identified."}
                  {configError.code === "PAYDAY_STALE" &&
                    "Your confirmed salary's payday has passed — re-run salary detection to refresh it."}
                  {configError.code === "COMMITMENT_SCHEDULE_STALE" &&
                    "One of your commitments has an overdue or missing next due date — update its schedule on the Commitments page."}
                </p>
              </div>
            )}

            {result && verdict && (
              <div
                role="status"
                aria-label="Purchase assessment"
                className="mt-5 rounded-lg border border-[#C9DCF0] bg-[#E8F0FA] p-4"
              >
                <div className="flex items-center justify-between gap-3">
                  <span
                    className={`inline-flex items-center rounded-full px-3 py-1 text-xs font-semibold ${verdict.className}`}
                  >
                    {verdict.label}
                  </span>
                  <span className="text-xs text-[#4F5B76]">
                    Calculated by the CommitWise engine
                  </span>
                </div>

                {/* The engine's projected balances — backend values. */}
                <dl className="mt-3 grid grid-cols-2 gap-3">
                  <div>
                    <dt className="text-[12px] text-[#4F5B76]">
                      Projected balance before
                    </dt>
                    <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
                      {formatRm(result.projectedBalanceBefore)}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[12px] text-[#4F5B76]">
                      Projected balance after
                    </dt>
                    <dd
                      className={`mt-0.5 text-sm font-semibold tabular-nums ${
                        result.safe ? "text-navy" : "text-[#8E2B47]"
                      }`}
                    >
                      {formatRm(result.projectedBalanceAfter)}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[12px] text-[#4F5B76]">
                      Safety margin
                    </dt>
                    <dd
                      className={`mt-0.5 text-sm font-semibold tabular-nums ${
                        result.safetyMargin < 0 ? "text-[#8E2B47]" : "text-[#0B7A57]"
                      }`}
                    >
                      {formatRm(result.safetyMargin)}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[12px] text-[#4F5B76]">
                      Purchase
                    </dt>
                    <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
                      {formatRm(result.amount)}
                    </dd>
                  </div>
                </dl>

                <p className="mt-3 text-sm leading-5 text-[#425466]">
                  {result.safe
                    ? `After buying ${product.trim()} for ${formatRm(result.amount)} on ${result.purchaseDate}, your projected balance would keep your minimum safety buffer intact.`
                    : `Buying ${product.trim()} for ${formatRm(result.amount)} on ${result.purchaseDate} would put your safety margin at ${formatRm(result.safetyMargin)} — below the minimum reserve the engine protects for you.`}
                </p>

                {/* Upcoming commitment context: display-only, from the
                    shared store. Not an engine calculation. */}
                {upcoming.length > 0 && (
                  <div className="mt-4 rounded-lg border border-line bg-white p-3.5">
                    <h3 className="text-xs font-semibold text-navy">
                      Commitments due in the next 7 days
                    </h3>
                    <ul className="mt-2 divide-y divide-line">
                      {upcoming.map((c) => {
                        const dueInDays = c.nextDueDate
                          ? calendarDaysUntil(c.nextDueDate, new Date())
                          : c.dueInDays;
                        return (
                          <li
                            key={c.id}
                            className="flex items-center justify-between gap-3 py-1.5 text-xs"
                          >
                            <span className="truncate text-navy">{c.name}</span>
                            <span className="shrink-0 text-muted">
                              Due in {dueInDays}d · {formatRm(c.amount)}
                            </span>
                          </li>
                        );
                      })}
                    </ul>
                  </div>
                )}

                {/* Practical alternatives when the verdict is not safe. */}
                {!result.safe && (
                  <div className="mt-3 rounded-lg border border-line bg-white p-3.5">
                    <h3 className="text-xs font-semibold text-navy">
                      Alternatives to consider
                    </h3>
                    <ul className="mt-1.5 space-y-1 text-xs leading-5 text-[#425466]">
                      <li>
                        Wait until your next salary credit refreshes your
                        safe-to-spend amount.
                      </li>
                      {upcoming.length > 0 && (
                        <li>
                          Check this purchase again after the{" "}
                          {upcoming[0].name} payment ({formatRm(upcoming[0].amount)}){" "}
                          clears.
                        </li>
                      )}
                      <li>
                        Split the cost across two smaller purchases over
                        separate days, if the merchant allows.
                      </li>
                    </ul>
                  </div>
                )}
              </div>
            )}

            <p className="mt-4 text-[12px] leading-4 text-muted">
              Simulated check only: your account balances and transactions are
              never modified. The verdict, projected balances and safety margin
              are calculated by the CommitWise engine.
            </p>
          </section>
        )}
      </main>

      <BottomNav active="check" />
    </div>
  );
}
