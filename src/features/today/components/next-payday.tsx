"use client";

import { useMemo } from "react";
import { formatRm } from "@/lib/format";
import { INITIAL_TRANSACTIONS } from "@/features/transactions/data/mock-transactions";
import { ClockIcon } from "@/components/icons";

// Next expected income: derived from the salary pattern in the mock
// transaction history (monthly payroll entries), not invented. Returns
// null when no income pattern exists.
export function NextPayday() {
  const next = useMemo(() => {
    const salaryEntries = INITIAL_TRANSACTIONS.filter(
      (t) => t.type === "income" && t.merchant === "Salary Credit"
    ).sort((a, b) => a.daysAgo - b.daysAgo);
    if (salaryEntries.length < 2) return null;
    // Most recent salary and the one before it give the interval.
    const latest = salaryEntries[0];
    const previous = salaryEntries[1];
    const intervalDays = previous.daysAgo - latest.daysAgo;
    if (intervalDays <= 0) return null;
    const daysUntil = intervalDays - latest.daysAgo;
    if (daysUntil < 0) return null;
    return { daysUntil, amount: latest.amount };
  }, []);

  if (!next) return null;

  return (
    <section
      aria-labelledby="next-payday-heading"
      className="rounded-xl border border-line bg-white p-5"
    >
      <div className="flex items-center gap-2">
        <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[#0E9F6E]/10 text-[#0E6E3C]">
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
            {next.daysUntil === 0
              ? "Expected today"
              : `Expected in ${next.daysUntil} day${next.daysUntil === 1 ? "" : "s"}`}
          </p>
        </div>
      </div>
      <p className="mt-3 text-lg font-bold tabular-nums text-navy">
        {formatRm(next.amount)}
      </p>
      <p className="mt-1 text-xs text-muted">
        Derived from the monthly salary pattern in your transaction history.
      </p>
    </section>
  );
}
