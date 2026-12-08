"use client";

import { useState } from "react";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { formatRm } from "@/lib/format";
import { FINANCIALS } from "@/features/insights/data/mock-financials";
import { IncomeExpensesChart } from "@/features/insights/components/income-expenses-chart";
import { SpendingBreakdown } from "@/features/insights/components/spending-breakdown";
import { Transactions } from "@/features/transactions/components/transactions";
import {
  TrendingUpIcon,
  TrendingDownIcon,
  BarChartIcon,
} from "@/components/icons";

type Tab = "overview" | "transactions";

const TABS: { id: Tab; label: string }[] = [
  { id: "overview", label: "Overview" },
  { id: "transactions", label: "Transactions" },
];

// Money: historical behaviour in two tabs. Overview shows totals, net cash
// flow and the charts; Transactions reuses the full existing transaction
// history with search, filters and date grouping. Clicking a spending
// category in Overview jumps to Transactions filtered by that category.
export function Money() {
  const [tab, setTab] = useState<Tab>("overview");
  const [categoryFilter, setCategoryFilter] = useState<string | null>(null);

  const net = FINANCIALS.monthlyIncome - FINANCIALS.monthlyExpenses;

  const switchToTransactions = (category: string | null) => {
    setCategoryFilter(category);
    setTab("transactions");
  };

  return (
    <div className="min-h-dvh bg-canvas pb-24 md:pb-8">
      <AppHeader onNotifications={() => {}} />

      <main className="mx-auto max-w-5xl px-4 py-6 sm:px-8 sm:py-8">
        <h1 className="text-xl font-bold tracking-tight text-navy sm:text-2xl">
          Money
        </h1>
        <p className="mt-1 text-sm text-muted">
          Where your money went, and where it stands.
        </p>

        {/* Tabs: real buttons with ARIA tab semantics. */}
        <div
          role="tablist"
          aria-label="Money views"
          className="mt-5 grid grid-cols-2 rounded-lg border border-line bg-white p-1"
        >
          {TABS.map(({ id, label }) => {
            const isActive = tab === id;
            return (
              <button
                key={id}
                type="button"
                role="tab"
                id={`money-tab-${id}`}
                aria-selected={isActive}
                aria-controls={`money-panel-${id}`}
                onClick={() => setTab(id)}
                className={`inline-flex min-h-[36px] items-center justify-center rounded-md text-sm font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo ${
                  isActive
                    ? "border border-indigo bg-indigo/10 text-indigo-pressed"
                    : "border border-transparent text-muted hover:bg-faint hover:text-navy"
                }`}
              >
                {label}
              </button>
            );
          })}
        </div>

        {tab === "overview" ? (
          <div
            role="tabpanel"
            id="money-panel-overview"
            aria-labelledby="money-tab-overview"
            className="mt-6"
          >
            {/* Net cash flow: the one number this tab exists to answer. */}
            <section
              aria-labelledby="net-flow-heading"
              className="rounded-xl border border-line bg-white p-5"
            >
              <h2
                id="net-flow-heading"
                className="text-xs font-semibold uppercase tracking-widest text-muted"
              >
                Net cash flow this month
              </h2>
              <p
                className={`mt-3 text-3xl font-bold tabular-nums tracking-tight ${
                  net >= 0 ? "text-navy" : "text-[#CD3D64]"
                }`}
              >
                {formatRm(net)}
              </p>
              <div className="mt-4 grid grid-cols-2 divide-x divide-line border-t border-line pt-4">
                <div className="flex items-center gap-2.5 pr-4">
                  <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[#0E9F6E]/10 text-[#0B7A57]">
                    <TrendingUpIcon size={16} />
                  </span>
                  <div>
                    <p className="text-sm font-semibold tabular-nums text-navy">
                      {formatRm(FINANCIALS.monthlyIncome)}
                    </p>
                    <p className="text-xs text-muted">Total income</p>
                  </div>
                </div>
                <div className="flex items-center gap-2.5 pl-4">
                  <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[#CD3D64]/10 text-[#CD3D64]">
                    <TrendingDownIcon size={16} />
                  </span>
                  <div>
                    <p className="text-sm font-semibold tabular-nums text-navy">
                      {formatRm(FINANCIALS.monthlyExpenses)}
                    </p>
                    <p className="text-xs text-muted">Total expenses</p>
                  </div>
                </div>
              </div>
            </section>

            <div className="mt-4 flex flex-col gap-4 lg:grid lg:grid-cols-2 lg:gap-5">
              <IncomeExpensesChart />
              <SpendingBreakdown
                onCategoryClick={(category) =>
                  switchToTransactions(category)
                }
              />
            </div>

            <p className="mt-3 flex items-center gap-1.5 text-xs text-muted">
              <BarChartIcon size={13} />
              Tap a spending category to see its transactions.
            </p>
          </div>
        ) : (
          <div
            role="tabpanel"
            id="money-panel-transactions"
            aria-labelledby="money-tab-transactions"
            className="mt-2"
          >
            <Transactions
              embedded
              initialCategory={categoryFilter ?? undefined}
              onCategoryChange={setCategoryFilter}
            />
          </div>
        )}
      </main>

      <BottomNav active="money" />
    </div>
  );
}
