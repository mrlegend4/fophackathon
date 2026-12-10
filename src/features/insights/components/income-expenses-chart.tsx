"use client";

import { useState } from "react";
import { formatRm, formatRmCompact } from "@/lib/format";

// One month of actual activity from the Money Overview API
// (month is "YYYY-MM"; values are backend-computed).
export interface MonthlyPoint {
  month: string;
  income: number;
  expenses: number;
  netCashFlow: number;
}

type Period = "1M" | "3M" | "6M" | "1Y" | "ALL";

const PERIODS: { id: Period; label: string }[] = [
  { id: "1M", label: "1M" },
  { id: "3M", label: "3M" },
  { id: "6M", label: "6M" },
  { id: "1Y", label: "1Y" },
  { id: "ALL", label: "All" },
];

const PERIOD_MONTHS: Record<Period, number> = {
  "1M": 1,
  "3M": 3,
  "6M": 6,
  "1Y": 12,
  ALL: Number.POSITIVE_INFINITY,
};

/** Human label for the selected chart period. */
function periodLabel(period: Period, monthCount: number): string {
  const shown = monthCount === 1 ? " · 1 month of history" : "";
  if (period === "ALL") return "All recorded months";
  if (period === "1Y") return "Last 12 months";
  return `Last ${PERIOD_MONTHS[period]} month${PERIOD_MONTHS[period] === 1 ? "" : "s"}${shown}`;
}

/** Compact label for the summary ("Last 3 months") that follows the
 *  selector, used in the Net cash flow summary and screen-reader text. */
function periodLabelShort(period: Period): string {
  if (period === "ALL") return "all time";
  if (period === "1Y") return "last 12 months";
  return `last ${PERIOD_MONTHS[period]} month${PERIOD_MONTHS[period] === 1 ? "" : "s"}`;
}

/** Short month label ("Sep") from a "YYYY-MM" key. */
function monthLabel(month: string): string {
  const [year, m] = month.split("-").map(Number);
  return new Intl.DateTimeFormat("en-MY", { month: "short" }).format(
    new Date(year, m - 1, 1)
  );
}

export function IncomeExpensesChart({ months }: { months: MonthlyPoint[] }) {
  // The period selector slices the ACTUAL months (most recent last);
  // it never fabricates missing months. Default shows the last 3
  // available months (fewer when history is shorter).
  // Period granularity note: the backend aggregates by calendar month
  // ("YYYY-MM" buckets, activity months only), so 1M is the single most
  // recent month bucket — the truest one-month window the data can
  // express without inventing intra-month splits.
  const [period, setPeriod] = useState<Period>("3M");
  const limit = PERIOD_MONTHS[period];
  const series = months.slice(-limit);

  // Summary aggregates every month in the SELECTED period, so the
  // figures match what the bars show. All from backend monthly values;
  // nothing is recalculated beyond summing the selected window.
  const income = series.reduce((sum, m) => sum + m.income, 0);
  const expenses = series.reduce((sum, m) => sum + m.expenses, 0);
  const net = series.reduce((sum, m) => sum + m.netCashFlow, 0);

  return (
    <section
      aria-labelledby="income-expenses-heading"
      className="rounded-xl border border-line bg-white p-5"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 id="income-expenses-heading" className="text-sm font-semibold text-navy">
            Income vs Expenses
          </h2>
          <p className="mt-0.5 text-xs text-muted">
            Chart period: {periodLabel(period, series.length)} — the all-time
            summary above is unaffected.
          </p>
        </div>
        <div role="group" aria-label="Chart period" className="flex gap-1 rounded-lg bg-faint p-1">
          {PERIODS.map((p) => (
            <button
              key={p.id}
              type="button"
              aria-pressed={period === p.id}
              onClick={() => setPeriod(p.id)}
              className={`min-h-[30px] min-w-[40px] rounded-md px-2 text-xs font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-indigo ${
                period === p.id
                  ? "bg-white text-navy shadow-sm"
                  : "text-muted hover:text-navy"
              }`}
            >
              {p.label}
            </button>
          ))}
        </div>
      </div>

      {series.length === 0 ? (
        <p className="mt-6 text-sm text-muted">
          No monthly activity yet — your income and expenses will appear
          here once your accounts have transactions.
        </p>
      ) : (
        <>
          <dl className="mt-4 grid grid-cols-3 gap-2">
            <div className="rounded-lg bg-faint px-3 py-2.5">
              <dt className="text-[12px] text-muted">Income</dt>
              <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
                {formatRmCompact(income)}
              </dd>
            </div>
            <div className="rounded-lg bg-faint px-3 py-2.5">
              <dt className="text-[12px] text-muted">Expenses</dt>
              <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
                {formatRmCompact(expenses)}
              </dd>
            </div>
            <div className="rounded-lg bg-[#0E9F6E]/10 px-3 py-2.5">
              <dt className="text-[12px] text-[#0B7A57]">
                Net cash flow ({periodLabelShort(period)})
              </dt>
              <dd className="mt-0.5 text-sm font-semibold tabular-nums text-[#0B7A57]">
                {net >= 0 ? "+" : ""}
                {formatRmCompact(net)}
              </dd>
            </div>
          </dl>
          <p className="mt-1.5 text-[12px] text-muted">
            Sums all {series.length} month{series.length > 1 ? "s" : ""} shown
            above — the all-time summary is unaffected.
          </p>

          <BarsChart series={series} />

          <p className="sr-only">
            {periodLabelShort(period)} totals: income {formatRm(income)},
            expenses {formatRm(expenses)}, net cash flow {formatRm(net)} over{" "}
            {series.length} month{series.length > 1 ? "s" : ""} of actual
            history.
          </p>
        </>
      )}
    </section>
  );
}

// Grouped bar chart drawn with plain divs: two bars per month, income in
// indigo and expenses in slate. Heights are percentages of the series max.
// Non-zero values too small to register at the true proportional scale
// (e.g. RM 5 against RM 12,345) get a 2px minimum bar so they stay
// discoverable; zero stays at 0px, so zero and non-zero remain visibly
// distinct. The scale itself is untouched — the marker is a discovery
// aid, and each bar carries its exact amount via title tooltip and an
// accessible label for screen readers.
function BarsChart({ series }: { series: MonthlyPoint[] }) {
  const max = Math.max(
    ...series.flatMap((d) => [d.income, d.expenses]),
    1 // avoid division by zero when all values are 0
  );
  return (
    <div>
      <div className="mt-5 flex items-end justify-between gap-1.5 sm:gap-2.5" style={{ height: "120px" }}>
        {series.map((point) => (
          <div key={point.month} className="flex h-full flex-1 flex-col justify-end">
            <div className="flex h-full items-end justify-center gap-[3px] sm:gap-1.5">
              <div
                className="w-full max-w-[14px] rounded-t-[3px] bg-indigo"
                style={{ height: `${Math.max((point.income / max) * 100, point.income > 0 ? 2 : 0)}px` }}
                title={`${monthLabel(point.month)} ${point.month.split("-")[0]} income: ${formatRm(point.income)}`}
                role="img"
                aria-label={`${monthLabel(point.month)} ${point.month.split("-")[0]} income ${formatRm(point.income)}`}
              />
              <div
                className="w-full max-w-[14px] rounded-t-[3px] bg-[#A9B3C6]"
                style={{ height: `${Math.max((point.expenses / max) * 100, point.expenses > 0 ? 2 : 0)}px` }}
                title={`${monthLabel(point.month)} ${point.month.split("-")[0]} expenses: ${formatRm(point.expenses)}`}
                role="img"
                aria-label={`${monthLabel(point.month)} ${point.month.split("-")[0]} expenses ${formatRm(point.expenses)}`}
              />
            </div>
          </div>
        ))}
      </div>
      <div className="mt-2 flex justify-between gap-1.5 sm:gap-2.5">
        {series.map((point) => (
          <span
            key={point.month}
            className="flex-1 text-center text-[12px] text-muted"
          >
            {monthLabel(point.month)}
          </span>
        ))}
      </div>
      <div className="mt-3 flex items-center gap-4 text-xs text-muted">
        <span className="flex items-center gap-1.5">
          <span aria-hidden="true" className="h-2.5 w-2.5 rounded-sm bg-indigo" />
          Income
        </span>
        <span className="flex items-center gap-1.5">
          <span aria-hidden="true" className="h-2.5 w-2.5 rounded-sm bg-[#A9B3C6]" />
          Expenses
        </span>
      </div>
    </div>
  );
}
