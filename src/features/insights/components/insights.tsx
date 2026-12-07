"use client";

import { AppHeader, BottomNav } from "@/components/app-shell";
import { FinancialSummary } from "./financial-summary";
import { IncomeExpensesChart } from "./income-expenses-chart";
import { SpendingBreakdown } from "./spending-breakdown";
import { FinancialInsights } from "./financial-insights";

// Insights (formerly Dashboard): historical financial behaviour only.
// Upcoming repayments moved to the Today page to avoid duplication.
export function Insights() {
  return (
    <div className="min-h-dvh bg-canvas pb-24 md:pb-8">
      <AppHeader onNotifications={() => {}} />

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
          <IncomeExpensesChart />
          <SpendingBreakdown />
          <div className="lg:col-span-2">
            <FinancialInsights />
          </div>
        </div>
      </main>

      <BottomNav active="insights" />
    </div>
  );
}
