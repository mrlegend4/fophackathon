"use client";

import { AppHeader, BottomNav } from "@/components/app-shell";
import { FinancialSummary } from "./financial-summary";
import { IncomeExpensesChart } from "./income-expenses-chart";
import { SpendingBreakdown } from "./spending-breakdown";
import { FinancialInsights } from "./financial-insights";
import { FULL_SERIES, SPENDING_CATEGORIES } from "../data/mock-financials";

// Insights (formerly Dashboard): historical financial behaviour only.
// The /insights and /dashboard routes redirect to Money (which uses the
// live backend aggregation); this component survives as the mock-data
// reference implementation and feeds the mock series/categories to the
// now prop-driven chart components.
export function Insights() {
  // Map the mock series/categories to the prop shapes the chart
  // components now take (values unchanged — mock reference data).
  const months = FULL_SERIES.map((point) => ({
    month: point.month,
    income: point.income,
    expenses: point.expenses,
    netCashFlow: point.income - point.expenses,
  }));
  const total = SPENDING_CATEGORIES.reduce((sum, c) => sum + c.amount, 0);
  const categories = SPENDING_CATEGORIES.map((c) => ({
    category: c.name,
    amount: c.amount,
    percentage: total > 0 ? Math.round((c.amount / total) * 1000) / 10 : 0,
  }));

  return (
    <div className="min-h-dvh bg-canvas pb-24 md:pb-8">
      <AppHeader />

      <main className="mx-auto max-w-5xl px-4 py-6 sm:px-8 sm:py-8">
        <h1 className="text-xl font-bold tracking-tight text-navy sm:text-2xl">
          Insights
        </h1>
        <p className="mt-1 text-sm text-muted">
          Understand your historical financial behaviour.
        </p>

        <div className="mt-6 flex flex-col gap-4 lg:grid lg:grid-cols-2 lg:gap-5">
          <div className="lg:col-span-2">
            <FinancialSummary />
          </div>
          <IncomeExpensesChart months={months} />
          <SpendingBreakdown categories={categories} />
          <div className="lg:col-span-2">
            <FinancialInsights />
          </div>
        </div>
      </main>

      <BottomNav active="insights" />
    </div>
  );
}
