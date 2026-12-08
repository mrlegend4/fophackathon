"use client";

import { ClockIcon } from "@/components/icons";
import { useSafeToSpend } from "../lib/use-safe-to-spend";

// Next payday from the Java Safe to Spend engine's response — the same
// single GET /api/safetospend the hero uses (no second request). The
// backend does not return the salary amount, so none is displayed; the
// payday date is never derived from transaction history here.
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
      <p className="mt-1 text-xs text-muted">
        From your confirmed salary&apos;s next expected payday.
      </p>
    </section>
  );
}
