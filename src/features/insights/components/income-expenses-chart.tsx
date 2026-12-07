"use client";

import { useState } from "react";
import {
  getIncomeExpenseSeries,
  type IncomeExpensePoint,
  type Period,
} from "../data/mock-financials";
import { formatRm, formatRmCompact } from "@/lib/format";

const PERIODS: Period[] = ["1M", "3M", "6M", "1Y"];

export function IncomeExpensesChart() {
  const [period, setPeriod] = useState<Period>("3M");
  const series = getIncomeExpenseSeries(period);

  const income = series.at(-1)!.income;
  const expenses = series.at(-1)!.expenses;
  const net = income - expenses;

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
          <p className="mt-0.5 text-xs text-muted">Monthly cash flow comparison</p>
        </div>
        <div role="group" aria-label="Chart period" className="flex gap-1 rounded-lg bg-faint p-1">
          {PERIODS.map((p) => (
            <button
              key={p}
              type="button"
              aria-pressed={period === p}
              onClick={() => setPeriod(p)}
              className={`min-h-[30px] min-w-[40px] rounded-md px-2 text-xs font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-indigo ${
                period === p
                  ? "bg-white text-navy shadow-sm"
                  : "text-muted hover:text-navy"
              }`}
            >
              {p}
            </button>
          ))}
        </div>
      </div>

      <dl className="mt-4 grid grid-cols-3 gap-2">
        <div className="rounded-lg bg-faint px-3 py-2.5">
          <dt className="text-[11px] text-muted">Income</dt>
          <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
            {formatRmCompact(income)}
          </dd>
        </div>
        <div className="rounded-lg bg-faint px-3 py-2.5">
          <dt className="text-[11px] text-muted">Expenses</dt>
          <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
            {formatRmCompact(expenses)}
          </dd>
        </div>
        <div className="rounded-lg bg-[#1DB954]/10 px-3 py-2.5">
          <dt className="text-[11px] text-[#0E6E3C]">Net cash flow</dt>
          <dd className="mt-0.5 text-sm font-semibold tabular-nums text-[#0E6E3C]">
            +{formatRmCompact(net)}
          </dd>
        </div>
      </dl>

      <BarsChart series={series} />

      <p className="sr-only">
        Monthly income {formatRm(income)}, expenses {formatRm(expenses)}, net cash
        flow {formatRm(net)} over the last {series.length} month
        {series.length > 1 ? "s" : ""}.
      </p>
    </section>
  );
}

// Grouped bar chart drawn with plain divs: two bars per month, income in
// indigo and expenses in navy. Heights are percentages of the series max.
function BarsChart({ series }: { series: IncomeExpensePoint[] }) {
  const max = Math.max(...series.flatMap((d) => [d.income, d.expenses]));
  return (
    <div>
      <div className="mt-5 flex items-end justify-between gap-1.5 sm:gap-2.5" style={{ height: "120px" }}>
        {series.map((point) => (
          <div key={point.month} className="flex h-full flex-1 flex-col justify-end">
            <div className="flex h-full items-end justify-center gap-[3px] sm:gap-1.5">
              <div
                className="w-full max-w-[14px] rounded-t-[3px] bg-indigo"
                style={{ height: `${(point.income / max) * 100}%` }}
                title={`${point.month} income: ${formatRm(point.income)}`}
              />
              <div
                className="w-full max-w-[14px] rounded-t-[3px] bg-navy/80"
                style={{ height: `${(point.expenses / max) * 100}%` }}
                title={`${point.month} expenses: ${formatRm(point.expenses)}`}
              />
            </div>
          </div>
        ))}
      </div>
      <div className="mt-2 flex justify-between gap-1.5 sm:gap-2.5">
        {series.map((point) => (
          <span
            key={point.month}
            className="flex-1 text-center text-[10px] text-muted sm:text-[11px]"
          >
            {point.month}
          </span>
        ))}
      </div>
      <div className="mt-3 flex items-center gap-4 text-xs text-muted">
        <span className="flex items-center gap-1.5">
          <span aria-hidden="true" className="h-2.5 w-2.5 rounded-sm bg-indigo" />
          Income
        </span>
        <span className="flex items-center gap-1.5">
          <span aria-hidden="true" className="h-2.5 w-2.5 rounded-sm bg-navy/80" />
          Expenses
        </span>
      </div>
    </div>
  );
}
