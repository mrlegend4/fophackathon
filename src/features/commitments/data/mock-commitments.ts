// Centralised, typed mock data for the Commitments page. Summary metrics on
// the page are derived from these records via deriveCommitmentMetrics(), so
// counts and totals stay consistent with the list contents. Replace with
// Spring Boot REST calls later; keep the shapes unchanged.

export type CommitmentCategory =
  | "Loans"
  | "BNPL"
  | "Subscriptions"
  | "Insurance"
  | "Credit Cards"
  | "Utilities";

export type Frequency = "Monthly" | "Weekly" | "Quarterly" | "Annual";

export interface Commitment {
  id: string;
  name: string;
  category: CommitmentCategory;
  amount: number;
  frequency: Frequency;
  bank: "Maybank" | "CIMB" | "GXBank";
  dueInDays: number;
  origin: "user" | "detected";
}

export interface DetectedPayment {
  id: string;
  merchant: string;
  amount: number;
  frequency: Frequency;
  confidence: number; // 0-100
  bank: "Maybank" | "CIMB" | "GXBank";
}

export interface PaymentHistoryEntry {
  date: string; // ISO date
  amount: number;
  status: "Paid";
}

export const CATEGORIES: ("All" | CommitmentCategory)[] = [
  "All",
  "Loans",
  "BNPL",
  "Subscriptions",
  "Insurance",
  "Credit Cards",
  "Utilities",
];

export const INITIAL_COMMITMENTS: Commitment[] = [
  { id: "car-loan", name: "Car Loan", category: "Loans", amount: 800, frequency: "Monthly", bank: "Maybank", dueInDays: 18, origin: "user" },
  { id: "cimb-cc", name: "CIMB Credit Card", category: "Credit Cards", amount: 620, frequency: "Monthly", bank: "CIMB", dueInDays: 3, origin: "user" },
  { id: "spaylater", name: "SPayLater", category: "BNPL", amount: 450, frequency: "Monthly", bank: "Maybank", dueInDays: 7, origin: "user" },
  { id: "netflix", name: "Netflix", category: "Subscriptions", amount: 55, frequency: "Monthly", bank: "GXBank", dueInDays: 22, origin: "user" },
  { id: "life-insurance", name: "Life Insurance", category: "Insurance", amount: 180, frequency: "Monthly", bank: "CIMB", dueInDays: 12, origin: "user" },
  { id: "electricity", name: "Electricity Bill", category: "Utilities", amount: 120, frequency: "Monthly", bank: "Maybank", dueInDays: 14, origin: "user" },
];

// Pending auto-detections. "Gym Membership" and "Mobile Plan" are illustrative
// additions; the reference screen showed one confirmed Netflix example, and
// your spec lists four detected records.
export const INITIAL_DETECTED: DetectedPayment[] = [
  { id: "det-netflix", merchant: "Netflix", amount: 55, frequency: "Monthly", confidence: 98, bank: "GXBank" },
  { id: "det-spotify", merchant: "Spotify", amount: 16.9, frequency: "Monthly", confidence: 95, bank: "Maybank" },
  { id: "det-gym", merchant: "Gym Membership", amount: 89, frequency: "Monthly", confidence: 91, bank: "CIMB" },
  { id: "det-mobile", merchant: "Mobile Plan", amount: 60, frequency: "Monthly", confidence: 88, bank: "GXBank" },
];

// Known commitments (loans, BNPL) get a short mock repayment history;
// subscriptions and bills show an empty note instead. Never invent
// outstanding balances from transaction history.
const HISTORIES: Record<string, PaymentHistoryEntry[]> = {
  "car-loan": [
    { date: "2026-11-01", amount: 800, status: "Paid" },
    { date: "2026-10-01", amount: 800, status: "Paid" },
    { date: "2026-09-01", amount: 800, status: "Paid" },
  ],
  "cimb-cc": [
    { date: "2026-11-03", amount: 620, status: "Paid" },
    { date: "2026-10-03", amount: 620, status: "Paid" },
  ],
  spaylater: [
    { date: "2026-11-07", amount: 450, status: "Paid" },
    { date: "2026-10-07", amount: 450, status: "Paid" },
  ],
};

export function getHistoryFor(commitmentId: string): PaymentHistoryEntry[] {
  return HISTORIES[commitmentId] ?? [];
}

// Monthly-equivalent conversion so mixed frequencies roll up correctly.
const FREQUENCY_MONTHS: Record<Frequency, number> = {
  Weekly: 52 / 12,
  Monthly: 1,
  Quarterly: 1 / 3,
  Annual: 1 / 12,
};

export function monthlyEquivalent(commitment: {
  amount: number;
  frequency: Frequency;
}): number {
  return commitment.amount * FREQUENCY_MONTHS[commitment.frequency];
}

export function deriveCommitmentMetrics(
  commitments: Commitment[],
  detected: DetectedPayment[],
  today: Date
) {
  const monthlyTotal = commitments.reduce(
    (sum, c) => sum + monthlyEquivalent(c),
    0
  );
  const activeCount = commitments.length;
  const daysInMonth = new Date(
    today.getFullYear(),
    today.getMonth() + 1,
    0
  ).getDate();
  const dayOfMonth = today.getDate();
  const daysLeftInMonth = daysInMonth - dayOfMonth;
  const upcomingThisMonth = commitments
    .filter((c) => c.dueInDays <= daysLeftInMonth)
    .reduce((sum, c) => sum + c.amount, 0);
  const detectedCount = detected.length;
  return {
    monthlyTotal,
    activeCount,
    upcomingThisMonth,
    detectedCount,
  };
}

// Timeline urgency: red <= 5 days, amber <= 10, neutral after.
export function urgencyOf(dueInDays: number): "urgent" | "soon" | "later" {
  if (dueInDays <= 5) return "urgent";
  if (dueInDays <= 10) return "soon";
  return "later";
}
