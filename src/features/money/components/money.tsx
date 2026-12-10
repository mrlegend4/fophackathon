"use client";

import { useRef, useState, useEffect } from "react";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { formatRm } from "@/lib/format";
import { useMoneyOverview } from "../lib/use-money-overview";
import { IncomeExpensesChart } from "@/features/insights/components/income-expenses-chart";
import { SpendingBreakdown } from "@/features/insights/components/spending-breakdown";
import { Transactions } from "@/features/transactions/components/transactions";
import {
  TrendingUpIcon,
  TrendingDownIcon,
  BarChartIcon,
  InfoIcon,
} from "@/components/icons";

type Tab = "overview" | "transactions";

const TABS: { id: Tab; label: string }[] = [
  { id: "overview", label: "Overview" },
  { id: "transactions", label: "Transactions" },
];

// The tooltip body for the Net Cash Flow metric. Plain consumer
// language (TNG-style): what the number means and why it can differ
// from the money in your accounts.
const NET_CASH_FLOW_EXPLANATION =
  "Net Cash Flow shows how much more money came in than went out across your recorded transactions. Current Balance is the money currently available in your connected bank accounts. Previous spending, account activity, and the time period covered by your records can make these figures different.";

/** Info button + popover for the Net Cash Flow summary. Closes on
 *  Escape, on outside pointer press, and on toggle; keyboard operable
 *  (the button itself is a real focusable button). */
function NetCashFlowInfo() {
  const [open, setOpen] = useState(false);
  const wrapRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    const onPointer = (e: PointerEvent) => {
      if (wrapRef.current && !wrapRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener("keydown", onKey);
    document.addEventListener("pointerdown", onPointer);
    return () => {
      document.removeEventListener("keydown", onKey);
      document.removeEventListener("pointerdown", onPointer);
    };
  }, [open]);

  return (
    <div ref={wrapRef} className="relative">
      <button
        type="button"
        aria-label="What is net cash flow?"
        aria-expanded={open}
        aria-haspopup="dialog"
        aria-describedby={open ? "net-flow-info" : undefined}
        onClick={() => setOpen((v) => !v)}
        className="inline-flex h-6 w-6 items-center justify-center rounded-full text-muted transition-colors hover:bg-faint hover:text-navy focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
      >
        <InfoIcon size={14} />
      </button>
      {open && (
        <div
          role="dialog"
          id="net-flow-info"
          aria-label="About net cash flow"
          className="absolute right-0 top-8 z-10 w-72 max-w-[min(18rem,calc(100vw-2rem))] rounded-xl border border-line bg-white p-4 text-xs leading-5 text-[#425466] shadow-sm"
        >
          {NET_CASH_FLOW_EXPLANATION}
        </div>
      )}
    </div>
  );
}

// Money: two tabs. Overview shows the Java Money Overview aggregation
// (GET /api/money/overview — every figure comes from the backend: income,
// expenses, net cash flow, monthly series and category percentages over
// the FULL actual transaction history, archived accounts included,
// TRANSFER excluded). Transactions reuses the real backend history with
// search, filters and date grouping. Clicking a spending category in
// Overview jumps to Transactions filtered by that category.
export function Money() {
  const { data, loadState, error, reload } = useMoneyOverview();
  const [tab, setTab] = useState<Tab>("overview");
  const [categoryFilter, setCategoryFilter] = useState<string | null>(null);
  // When Money links a spending category into the Transactions view, the
  // full category history is what was promised — the Transactions
  // component's default 30-day window would silently hide older records
  // of the same category. The flag widens the initial date range to
  // "all" for category-link arrivals only.
  const [fromCategoryLink, setFromCategoryLink] = useState(false);

  const switchToTransactions = (category: string | null) => {
    setCategoryFilter(category);
    // Arriving from a category click means the user asked for that
    // category's spending: show its full history, not just 30 days.
    setFromCategoryLink(category !== null);
    setTab("transactions");
  };

  return (
    <div className="min-h-dvh bg-canvas pb-24 md:pb-8">
      <AppHeader />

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
                onClick={() => {
                  // A manual tab switch resets the category-link origin;
                  // the Transactions view keeps its normal default range.
                  setFromCategoryLink(false);
                  setTab(id);
                }}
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
            {loadState === "loading" ? (
              <section
                role="status"
                aria-labelledby="overview-loading-heading"
                className="rounded-xl border border-line bg-white p-5"
              >
                <h2
                  id="overview-loading-heading"
                  className="text-xs font-semibold uppercase tracking-widest text-muted"
                >
                  Net cash flow
                </h2>
                <p className="mt-3 text-sm text-muted">
                  Loading your money overview from the CommitWise backend…
                </p>
              </section>
            ) : loadState === "error" ? (
              <div
                role="alert"
                className="flex flex-col gap-3 rounded-xl border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-4 sm:flex-row sm:items-center sm:justify-between"
              >
                <div>
                  <p className="text-sm font-semibold text-[#CD3D64]">
                    Your money overview could not be loaded
                  </p>
                  <p className="mt-0.5 text-xs text-[#425466]">
                    {error ?? "The CommitWise backend is unreachable."}
                  </p>
                </div>
                <button
                  type="button"
                  onClick={reload}
                  className="inline-flex min-h-[34px] shrink-0 items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
                >
                  Try again
                </button>
              </div>
            ) : data && data.summary.transactionCount === 0 &&
              data.monthly.length === 0 ? (
              // Genuinely empty history (distinct from a failed request).
              <section
                aria-labelledby="overview-empty-heading"
                className="rounded-xl border border-line bg-white p-6 text-center"
              >
                <h2
                  id="overview-empty-heading"
                  className="text-base font-semibold text-navy"
                >
                  No financial activity yet
                </h2>
                <p className="mt-2 text-sm leading-6 text-[#425466]">
                  Your income, expenses and spending breakdown will appear
                  here once your connected accounts have transactions.
                </p>
              </section>
            ) : data ? (
              <>
                {/* Net cash flow: backend value over the full history. */}
                <section
                  aria-labelledby="net-flow-heading"
                  className="rounded-xl border border-line bg-white p-5"
                >
                  <div className="flex items-center justify-between gap-2">
                    <h2
                      id="net-flow-heading"
                      className="text-xs font-semibold uppercase tracking-widest text-muted"
                    >
                      Net cash flow
                    </h2>
                    <NetCashFlowInfo />
                  </div>
                  <p
                    className={`mt-3 text-3xl font-bold tabular-nums tracking-tight ${
                      data.summary.netCashFlow >= 0
                        ? "text-navy"
                        : "text-[#CD3D64]"
                    }`}
                  >
                    {formatRm(data.summary.netCashFlow)}
                  </p>
                  <p className="mt-1.5 text-xs leading-5 text-muted">
                    Total income minus total expenses across all recorded
                    transactions. This is not your current bank balance.
                  </p>
                  <div className="mt-4 grid grid-cols-2 divide-x divide-line border-t border-line pt-4">
                    <div className="flex items-center gap-2.5 pr-4">
                      <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[#0E9F6E]/10 text-[#0B7A57]">
                        <TrendingUpIcon size={16} />
                      </span>
                      <div>
                        <p className="text-sm font-semibold tabular-nums text-navy">
                          {formatRm(data.summary.totalIncome)}
                        </p>
                        <p className="text-xs text-muted">Total income (all time)</p>
                      </div>
                    </div>
                    <div className="flex items-center gap-2.5 pl-4">
                      <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[#CD3D64]/10 text-[#CD3D64]">
                        <TrendingDownIcon size={16} />
                      </span>
                      <div>
                        <p className="text-sm font-semibold tabular-nums text-navy">
                          {formatRm(data.summary.totalExpenses)}
                        </p>
                        <p className="text-xs text-muted">Total expenses (all time)</p>
                      </div>
                    </div>
                  </div>
                  <p className="mt-3 text-xs text-muted">
                    All-time figures from {data.summary.transactionCount}{" "}
                    actual income and expense transactions.
                  </p>
                </section>

                <div className="mt-4 flex flex-col gap-4 lg:grid lg:grid-cols-2 lg:gap-5">
                  <IncomeExpensesChart months={data.monthly} />
                  <SpendingBreakdown
                    categories={data.categories}
                    onCategoryClick={(category) =>
                      switchToTransactions(category)
                    }
                  />
                </div>

                <p className="mt-3 flex items-center gap-1.5 text-xs text-muted">
                  <BarChartIcon size={13} />
                  Tap a spending category to see its transactions.
                </p>
              </>
            ) : null}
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
              initialDateRange={fromCategoryLink ? "all" : undefined}
            />
          </div>
        )}
      </main>

      <BottomNav active="money" />
    </div>
  );
}
