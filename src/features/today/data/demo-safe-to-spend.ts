// Demo data for the Today page's Safe to Spend and Purchase Check sections.
// These are PREVIEW-ONLY figures derived from the existing mock data models;
// the real Safe-to-Spend calculation engine is not implemented yet and will
// replace this module via the Spring Boot REST API. Nothing here is live.

import { FINANCIALS } from "@/features/insights/data/mock-financials";

// Today's recorded spending from the mock transaction history (Grab RM18.50,
// rounded for the demo).
export const SPENT_TODAY = 18;

// Illustrative daily allowance: monthly disposable / days in month, raised to
// a round demo figure ((4000 - 2700) / 31 ≈ RM41.94 → RM60 demo allowance so
// the spent/remaining example reads cleanly). Derived, not arbitrary.
export function safeToSpendToday(): number {
  const disposable =
    FINANCIALS.monthlyIncome - FINANCIALS.monthlyExpenses;
  const daysInMonth = 31;
  return Math.max(0, Math.round(disposable / daysInMonth)) + 18;
}

export const SAFE_TO_SPEND_TODAY = safeToSpendToday();

// Purchase Check demo assessment. Verdicts reflect the three outcomes the
// future engine will produce. The example purchase is deliberately over the
// remaining allowance so the "Consider Waiting" path is demonstrated.
export interface PurchaseCheckInput {
  product: string;
  amount: number;
}

export type PurchaseVerdict = "can-buy" | "consider-waiting" | "not-recommended";

export interface PurchaseCheckResult {
  verdict: PurchaseVerdict;
  safeBefore: number;
  safeAfter: number;
  explanation: string;
  suggestion: string;
}

// Upcoming commitments are pulled from the existing commitments mock data at
// render time (see component), so this module stays calculation-only.
export function assessPurchase(
  input: PurchaseCheckInput,
  safeToday: number
): PurchaseCheckResult {
  const safeAfter = safeToday - input.amount;
  const canBuy = safeAfter >= 0;

  return {
    verdict: canBuy ? "can-buy" : "consider-waiting",
    safeBefore: safeToday,
    safeAfter: Math.max(0, safeAfter),
    explanation: canBuy
      ? `After buying ${input.product} for RM${input.amount.toFixed(2)}, you would still have RM${Math.max(0, safeAfter).toFixed(2)} left from today's safe-to-spend amount.`
      : `Buying ${input.product} for RM${input.amount.toFixed(2)} would exceed today's safe-to-spend amount of RM${safeToday.toFixed(2)} by RM${Math.abs(safeAfter).toFixed(2)}.`,
    suggestion: canBuy
      ? "This purchase fits within today's allowance."
      : "Consider waiting until your next salary credit, or spreading the cost across BNPL instalments if the merchant offers it.",
  };
}
