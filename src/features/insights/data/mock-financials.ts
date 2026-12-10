// Centralised, typed mock financial data for the Dashboard page. All figures
// displayed on the dashboard are derived from these values so totals and
// percentages stay mathematically consistent. Replace with Spring Boot REST
// calls later; keep the shapes unchanged.

// The commitments overlap: RM1,700 of the RM2,700 monthly expenses are
// repayment obligations (the donut categories include the instalment
// spending). Disposable income = income - expenses, which keeps every
// displayed figure consistent with every other.

export interface SpendingCategory {
  name: string;
  amount: number;
  color: string;
}

export interface Repayment {
  name: string;
  amount: number;
  dueInDays: number;
}

export interface IncomeExpensePoint {
  month: string;
  income: number;
  expenses: number;
}

export type Period = "1M" | "3M" | "6M" | "1Y";

export const FINANCIALS = {
  combinedBalance: 20956.58,
  monthlyIncome: 4000,
  monthlyExpenses: 2700,
  totalCommitments: 1700,
};

export const SPENDING_CATEGORIES: SpendingCategory[] = [
  { name: "Food & Dining", amount: 864, color: "#635BFF" },
  { name: "Transport", amount: 648, color: "#5851DB" },
  { name: "Shopping", amount: 486, color: "#0A2540" },
  { name: "Bills & Utilities", amount: 378, color: "#0E9F6E" },
  { name: "Others", amount: 324, color: "#8E8AF5" },
];

export const UPCOMING_REPAYMENTS: Repayment[] = [
  { name: "CIMB Credit Card", amount: 620, dueInDays: 3 },
  { name: "Maybank BNPL", amount: 450, dueInDays: 7 },
  { name: "GXBank Instalment", amount: 300, dueInDays: 10 },
];

// Monthly income/expense series for the bar chart, most recent last. The
// current month matches FINANCIALS so the summary and chart agree.
// (Exported for the Insights mock reference component; the live Money
// page uses the backend aggregation instead.)
export const FULL_SERIES: IncomeExpensePoint[] = [
  { month: "Jan", income: 4000, expenses: 2280 },
  { month: "Feb", income: 4000, expenses: 2350 },
  { month: "Mar", income: 4000, expenses: 2410 },
  { month: "Apr", income: 4000, expenses: 2260 },
  { month: "May", income: 4000, expenses: 2440 },
  { month: "Jun", income: 4000, expenses: 2510 },
  { month: "Jul", income: 4000, expenses: 2330 },
  { month: "Aug", income: 4000, expenses: 2400 },
  { month: "Sep", income: 4000, expenses: 2380 },
  { month: "Oct", income: 4000, expenses: 2410 },
  { month: "Nov", income: 4000, expenses: 2411 },
  { month: "Dec", income: 4000, expenses: 2700 },
];

const PERIOD_MONTHS: Record<Period, number> = {
  "1M": 1,
  "3M": 3,
  "6M": 6,
  "1Y": 12,
};

export function getIncomeExpenseSeries(period: Period): IncomeExpensePoint[] {
  const months = PERIOD_MONTHS[period];
  return FULL_SERIES.slice(-months);
}

// Derived insight figures, all computed (never hardcoded) from the data:
// - commitment ratio: totalCommitments / monthlyIncome
// - disposable income: monthlyIncome - monthlyExpenses (commitments are
//   already inside expenses, so they are not subtracted twice)
// - expense trend: current vs previous month
// - top category: largest SPENDING_CATEGORIES entry
export function deriveInsights() {
  const { monthlyIncome, monthlyExpenses, totalCommitments } = FINANCIALS;
  const commitmentRatio = (totalCommitments / monthlyIncome) * 100;
  const disposable = monthlyIncome - monthlyExpenses;
  const previous = FULL_SERIES[FULL_SERIES.length - 2].expenses;
  const expenseGrowth = ((monthlyExpenses - previous) / previous) * 100;
  const top = [...SPENDING_CATEGORIES].sort((a, b) => b.amount - a.amount)[0];
  return {
    commitmentRatio,
    disposable,
    expenseGrowth,
    topCategory: top.name,
    topCategoryAmount: top.amount,
    totalSpending: SPENDING_CATEGORIES.reduce((sum, c) => sum + c.amount, 0),
  };
}
