"use client";

import { ClockIcon } from "@/components/icons";
import { formatRm } from "@/lib/format";
import { useSafeToSpend } from "../lib/use-safe-to-spend";

// Next payday and the income expected on it — both from the Java Safe to
// Spend engine's response (the same single GET /api/safetospend the hero
// uses; no second request). expectedIncomeOnNextPayday is computed in
// Java from the same eligibility-filtered salary array that selected the
// payday: the sum of eligible salaries whose payday equals the next
// payday. The date and amount are never derived in TypeScript.
export function NextPayday() {
  const { data, loading, configError, error } = useSafeToSpend();

  if (loading) {
    return (
      <section
        aria-labelledby="next-payday-heading"
        className="rounded-xl border border-line bg-white p-5"
      >
        <div className="flex items-center gap-2">
          <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[#0E9F6E]/10 text-[#0B7A57]">
            <ClockIcon size={16} />
          </span>
          <div>
            <h2
              id="next-payday-heading"
              className="text-sm font-semibold text-navy"
            >
              Next payday
            </h2>
            <p className="mt-0.5 text-xs text-muted">Checking payday…</p>
          </div>
        </div>
      </section>
    );
  }

  // No payday to show until the engine has confirmed eligible salary:
  // configuration errors and network failures render nothing rather than
  // a fabricated date (the Safe to Spend hero surfaces the reason).
  if (!data) {
    if (configError || error) {
      return null;
    }
    return null;
  }

  return (
    <section
      aria-labelledby="next-payday-heading"
      className="rounded-xl border border-line bg-white p-5"
    >
      <div className="flex items-center gap-2">
        <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[#0E9F6E]/10 text-[#0B7A57]">
          <ClockIcon size={16} />
        </span>
        <div>
          <h2
            id="next-payday-heading"
            className="text-sm font-semibold text-navy"
          >
            Next payday
          </h2>
          <p className="mt-0.5 text-xs text-muted">
            {data.daysUntilNextPayday === 0
              ? "Expected today"
              : `Expected in ${data.daysUntilNextPayday} day${
                  data.daysUntilNextPayday === 1 ? "" : "s"
                }`}
          </p>
        </div>
      </div>
      <p className="mt-3 text-lg font-bold tabular-nums text-navy">
        {data.nextPayday}
      </p>
      {data.expectedIncomeOnNextPayday !== null &&
        data.expectedIncomeOnNextPayday !== undefined && (
          <div className="mt-2 rounded-lg border border-[#C9DCF0] bg-[#E8F0FA] px-3.5 py-2.5">
            <p className="text-xs text-[#1D4E89]">Expected income</p>
            <p className="mt-0.5 text-base font-bold tabular-nums text-[#0B7A57]">
              {formatRm(data.expectedIncomeOnNextPayday)}
            </p>
            <p className="mt-0.5 text-[12px] text-[#4F5B76]">
              From your confirmed salary due on this payday.
            </p>
          </div>
        )}
      <p className="mt-1 text-xs text-muted">
        From your confirmed salary&apos;s next expected payday.
      </p>
    </section>
  );
}
