"use client";

import { useMemo, useState, type FormEvent } from "react";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { formatRm } from "@/lib/format";
import { useBanks } from "@/features/banks/lib/use-banks";
import {
  SAFE_TO_SPEND_TODAY,
  assessPurchase,
  type PurchaseCheckResult,
} from "@/features/today/data/demo-safe-to-spend";
import { INITIAL_COMMITMENTS } from "@/features/commitments/data/mock-commitments";

const VERDICT_STYLES = {
  "can-buy": {
    label: "Can buy",
    className: "bg-[#0E9F6E]/10 text-[#0B7A57]",
  },
  "consider-waiting": {
    label: "Consider waiting",
    className: "bg-[#D97706]/10 text-[#92400E]",
  },
  "not-recommended": {
    label: "Not recommended",
    className: "bg-[#CD3D64]/10 text-[#CD3D64]",
  },
} as const;

// Quick amounts are presets for the demo allowance scale, not claims about
// the user's finances.
const QUICK_AMOUNTS = [20, 50, 100, 300];

// The full purchase check: inputs, quick amounts, before/after comparison,
// verdict, commitment impact and practical alternatives. The calculation
// reuses the existing assessPurchase logic; nothing here writes back to
// balances or transactions.
export function Check() {
  const { banks } = useBanks();
  const connectedCount = banks.filter((bank) => bank.connection).length;
  const [product, setProduct] = useState("");
  const [amount, setAmount] = useState("");
  const [result, setResult] = useState<PurchaseCheckResult | null>(null);
  const [error, setError] = useState<string | null>(null);

  const upcoming = useMemo(
    () =>
      INITIAL_COMMITMENTS.filter((c) => c.dueInDays <= 7).sort(
        (a, b) => a.dueInDays - b.dueInDays
      ),
    []
  );
  const upcomingTotal = upcoming.reduce((sum, c) => sum + c.amount, 0);

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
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
    setResult(
      assessPurchase(
        { product: product.trim(), amount: parsed },
        SAFE_TO_SPEND_TODAY
      )
    );
  };

  // Simulated only: never written to accounts or transactions.
  const safeAfter = result
    ? Math.max(0, SAFE_TO_SPEND_TODAY - (Number(amount) || 0))
    : null;
  const projectedAfterUpcoming =
    safeAfter !== null ? safeAfter - upcomingTotal : null;

  return (
    <div className="min-h-dvh bg-canvas pb-24 md:pb-8">
      <AppHeader onNotifications={() => {}} />

      <main className="mx-auto max-w-3xl px-4 py-6 sm:px-8 sm:py-8">
        <h1 className="text-xl font-bold tracking-tight text-navy sm:text-2xl">
          Check
        </h1>
        <p className="mt-1 text-sm text-muted">
          Can you afford it today? A simulated check, nothing is charged.
        </p>

        {connectedCount === 0 ? (
          <section className="mt-6 rounded-xl border border-line bg-white p-6">
            <h2 className="text-base font-semibold text-navy">
              Connect an account to check purchases
            </h2>
            <p className="mt-2 text-sm leading-6 text-[#425466]">
              The check compares the purchase against your safe-to-spend
              amount, which needs at least one connected account with
              transaction history.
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
                    className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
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
                    className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm tabular-nums text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo sm:w-32"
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
                      className="inline-flex min-h-[32px] items-center rounded-full border border-line-strong bg-white px-3.5 text-xs font-semibold tabular-nums text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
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
                className="mt-4 inline-flex min-h-[40px] w-full items-center justify-center rounded-lg border border-transparent bg-indigo px-4 text-sm font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo sm:w-auto"
              >
                Check purchase
              </button>
            </form>

            {result && (
              <div
                role="status"
                aria-label="Purchase assessment"
                className="mt-5 rounded-lg border border-line bg-faint p-4"
              >
                <div className="flex items-center justify-between gap-3">
                  <span
                    className={`inline-flex items-center rounded-full px-3 py-1 text-xs font-semibold ${VERDICT_STYLES[result.verdict].className}`}
                  >
                    {VERDICT_STYLES[result.verdict].label}
                  </span>
                  <span className="text-xs text-muted">Demo assessment</span>
                </div>

                {/* Before vs after comparison. */}
                <dl className="mt-3 grid grid-cols-2 gap-3">
                  <div>
                    <dt className="text-[11px] text-muted">
                      Safe to spend before
                    </dt>
                    <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
                      {formatRm(result.safeBefore)}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[11px] text-muted">
                      Safe to spend after
                    </dt>
                    <dd
                      className={`mt-0.5 text-sm font-semibold tabular-nums ${
                        result.safeAfter === 0 ? "text-[#CD3D64]" : "text-navy"
                      }`}
                    >
                      {formatRm(result.safeAfter)}
                    </dd>
                  </div>
                </dl>

                <p className="mt-3 text-sm leading-5 text-[#425466]">
                  {result.explanation}
                </p>

                {/* Impact on upcoming commitments. */}
                {upcoming.length > 0 && (
                  <div className="mt-4 rounded-lg border border-line bg-white p-3.5">
                    <h3 className="text-xs font-semibold text-navy">
                      Impact on upcoming commitments
                    </h3>
                    {projectedAfterUpcoming !== null && (
                      <p className="mt-1.5 text-xs leading-5 text-[#425466]">
                        {projectedAfterUpcoming >= 0
                          ? `After this purchase and your ${formatRm(upcomingTotal)} of commitments due in the next 7 days, you would still have ${formatRm(projectedAfterUpcoming)} left.`
                          : `This purchase plus your ${formatRm(upcomingTotal)} of commitments due in the next 7 days would exceed your safe-to-spend amount by ${formatRm(Math.abs(projectedAfterUpcoming))}.`}
                      </p>
                    )}
                    <ul className="mt-2 divide-y divide-line">
                      {upcoming.map((c) => (
                        <li
                          key={c.id}
                          className="flex items-center justify-between gap-3 py-1.5 text-xs"
                        >
                          <span className="truncate text-navy">{c.name}</span>
                          <span className="shrink-0 text-muted">
                            Due in {c.dueInDays}d · {formatRm(c.amount)}
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>
                )}

                {/* Practical alternatives when the verdict is not can-buy. */}
                {result.verdict !== "can-buy" && (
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
                          due in {upcoming[0].dueInDays} days clears.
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

            <p className="mt-4 text-[11px] leading-4 text-muted">
              Simulated check only: your account balances and transactions are
              never modified. Assessment logic is demo data pending the live
              calculation engine.
            </p>
          </section>
        )}
      </main>

      <BottomNav active="check" />
    </div>
  );
}
