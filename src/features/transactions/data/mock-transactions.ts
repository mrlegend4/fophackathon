// Centralised, typed mock data for the Transactions page. Every date below
// is an offset in days from today so grouping labels ("Today", "Yesterday")
// stay correct whenever the page opens. Replace with Spring Boot REST calls
// later; keep the shapes unchanged.

export type TransactionType = "income" | "expense" | "transfer";

export interface Transaction {
  id: string;
  merchant: string;
  category: string;
  bank: "Maybank" | "CIMB" | "GXBank";
  amount: number; // positive; sign is derived from `type`
  type: TransactionType;
  daysAgo: number;
  time: string; // "8:12 AM" style, kept as data so rows stay cheap
  reference: string;
  note?: string;
}

export type TypeFilter = "All" | "Income" | "Expenses";

export const TRANSACTION_PAGE_SIZE = 8;

// Own-account transfers between connected banks: not counted as income or
// expense. The paired entry shares a reference prefix so the REST layer can
// reconcile them later.
export const INITIAL_TRANSACTIONS: Transaction[] = [
  // Today
  { id: "txn-001", merchant: "Grab", category: "Transport", bank: "Maybank", amount: 18.5, type: "expense", daysAgo: 0, time: "9:24 AM", reference: "MBB240701A" },
  { id: "txn-002", merchant: "Foodpanda", category: "Food & Dining", bank: "CIMB", amount: 32, type: "expense", daysAgo: 0, time: "8:12 AM", reference: "CIM240701B", note: "Breakfast delivery" },
  { id: "txn-003", merchant: "Salary Credit", category: "Income", bank: "Maybank", amount: 4000, type: "income", daysAgo: 0, time: "7:30 AM", reference: "MBB240701C", note: "Monthly payroll" },
  // Yesterday
  { id: "txn-004", merchant: "Spotify", category: "Subscriptions", bank: "GXBank", amount: 16.9, type: "expense", daysAgo: 1, time: "10:20 PM", reference: "GXB240601D" },
  { id: "txn-005", merchant: "TNB Electricity", category: "Utilities", bank: "Maybank", amount: 120, type: "expense", daysAgo: 1, time: "6:45 PM", reference: "MBB240601E" },
  { id: "txn-006", merchant: "Shopee", category: "Shopping", bank: "CIMB", amount: 89.9, type: "expense", daysAgo: 1, time: "2:18 PM", reference: "CIM240601F" },
  // 2 days ago
  { id: "txn-007", merchant: "Grab", category: "Transport", bank: "Maybank", amount: 24, type: "expense", daysAgo: 2, time: "3:15 PM", reference: "MBB240501G" },
  { id: "txn-008", merchant: "Bank Transfer", category: "Transfer", bank: "GXBank", amount: 250, type: "transfer", daysAgo: 2, time: "11:32 AM", reference: "TRF240501H", note: "From Aisyah Rahman (own account)" },
  // 3-6 days ago
  { id: "txn-009", merchant: "Netflix", category: "Subscriptions", bank: "Maybank", amount: 55, type: "expense", daysAgo: 3, time: "8:00 AM", reference: "MBB240401I" },
  { id: "txn-010", merchant: "Petrol", category: "Transport", bank: "CIMB", amount: 70, type: "expense", daysAgo: 4, time: "5:40 PM", reference: "CIM240301J", note: "Shell Bukit Jalil" },
  { id: "txn-011", merchant: "Tesco Bukit Jalil", category: "Groceries", bank: "Maybank", amount: 184.22, type: "expense", daysAgo: 4, time: "7:26 PM", reference: "MBB240301K" },
  { id: "txn-012", merchant: "Unifi Broadband", category: "Utilities", bank: "Maybank", amount: 139, type: "expense", daysAgo: 5, time: "8:15 AM", reference: "MBB240201L" },
  { id: "txn-013", merchant: "Touch 'n Go eWallet", category: "Transfer", bank: "GXBank", amount: 50, type: "transfer", daysAgo: 5, time: "6:22 PM", reference: "TRF240201M", note: "eWallet top-up" },
  { id: "txn-014", merchant: "Avenue K Mall", category: "Shopping", bank: "CIMB", amount: 210.35, type: "expense", daysAgo: 6, time: "1:05 PM", reference: "CIM240101N" },
  // 7-14 days ago
  { id: "txn-015", merchant: "Kopitiam", category: "Food & Dining", bank: "GXBank", amount: 12.5, type: "expense", daysAgo: 8, time: "9:10 AM", reference: "GXB291101O" },
  { id: "txn-016", merchant: "Grab", category: "Transport", bank: "CIMB", amount: 22.4, type: "expense", daysAgo: 9, time: "8:45 PM", reference: "CIM291101P" },
  { id: "txn-017", merchant: "Freelance Payment", category: "Income", bank: "GXBank", amount: 850, type: "income", daysAgo: 10, time: "3:30 PM", reference: "GXB281101Q", note: "UI design project" },
  { id: "txn-018", merchant: "MR DIY", category: "Shopping", bank: "Maybank", amount: 35.7, type: "expense", daysAgo: 12, time: "12:20 PM", reference: "MBB261101R" },
  { id: "txn-019", merchant: "Bank Transfer", category: "Transfer", bank: "Maybank", amount: 300, type: "transfer", daysAgo: 13, time: "4:00 PM", reference: "TRF251101S", note: "To Aisyah Rahman (own account)" },
  // 15-40 days ago
  { id: "txn-020", merchant: "Salary Credit", category: "Income", bank: "Maybank", amount: 4000, type: "income", daysAgo: 30, time: "7:30 AM", reference: "MBB081101T", note: "Monthly payroll" },
  { id: "txn-021", merchant: "Maybank Loan Repayment", category: "Loans", bank: "Maybank", amount: 800, type: "expense", daysAgo: 36, time: "10:00 AM", reference: "MBB021101U" },
  { id: "txn-022", merchant: "CIMB Credit Card", category: "Credit Cards", bank: "CIMB", amount: 620, type: "expense", daysAgo: 34, time: "11:15 AM", reference: "CIM041101V" },
  { id: "txn-023", merchant: "FamilyMart", category: "Food & Dining", bank: "GXBank", amount: 15.9, type: "expense", daysAgo: 40, time: "5:50 PM", reference: "GXB281001W" },
  { id: "txn-024", merchant: "Salary Credit", category: "Income", bank: "Maybank", amount: 4000, type: "income", daysAgo: 60, time: "7:30 AM", reference: "MBB081001X", note: "Monthly payroll" },
  { id: "txn-025", merchant: "AEON Mall", category: "Shopping", bank: "CIMB", amount: 156.4, type: "expense", daysAgo: 75, time: "2:35 PM", reference: "CIM240901Y" },
  { id: "txn-026", merchant: "SPayLater Repayment", category: "BNPL", bank: "Maybank", amount: 450, type: "expense", daysAgo: 90, time: "9:45 AM", reference: "MBB090901Z" },
  { id: "txn-027", merchant: "Salary Credit", category: "Income", bank: "Maybank", amount: 4000, type: "income", daysAgo: 120, time: "7:30 AM", reference: "MBB100801AA", note: "Monthly payroll" },
  { id: "txn-028", merchant: "Watsons", category: "Shopping", bank: "CIMB", amount: 68.2, type: "expense", daysAgo: 150, time: "6:10 PM", reference: "CIM100701AB" },
  { id: "txn-029", merchant: "AirAsia", category: "Transport", bank: "Maybank", amount: 320, type: "expense", daysAgo: 200, time: "1:30 PM", reference: "MBB220501AC", note: "KL - Penang flight" },
  { id: "txn-030", merchant: "Dividend Payout", category: "Income", bank: "CIMB", amount: 210.5, type: "income", daysAgo: 240, time: "10:00 AM", reference: "CIM110401AD", note: "ASB dividend" },
];

export type DateRangeId =
  | "7d"
  | "30d"
  | "3m"
  | "6m"
  | "1y"
  | "custom";

export const DATE_RANGES: { id: DateRangeId; label: string; days: number | null }[] = [
  { id: "7d", label: "Last 7 days", days: 7 },
  { id: "30d", label: "Last 30 days", days: 30 },
  { id: "3m", label: "Last 3 months", days: 90 },
  { id: "6m", label: "Last 6 months", days: 180 },
  { id: "1y", label: "This year", days: 365 },
  { id: "custom", label: "Custom range", days: null },
];

export const BANKS: ("All Banks" | "Maybank" | "CIMB" | "GXBank")[] = [
  "All Banks",
  "Maybank",
  "CIMB",
  "GXBank",
];

// "Today" / "Yesterday" only resolve at runtime; on the server the fallback
// is the numeric date label.
export function dateLabelFor(daysAgo: number, today: Date): string {
  const date = new Date(today);
  date.setDate(date.getDate() - daysAgo);
  const formatted = new Intl.DateTimeFormat("en-MY", {
    day: "numeric",
    month: "short",
  }).format(date);
  if (daysAgo === 0) return `Today · ${formatted}`;
  if (daysAgo === 1) return `Yesterday · ${formatted}`;
  return formatted;
}

export function fullDateFor(daysAgo: number, today: Date): string {
  const date = new Date(today);
  date.setDate(date.getDate() - daysAgo);
  return new Intl.DateTimeFormat("en-MY", {
    day: "numeric",
    month: "long",
    year: "numeric",
  }).format(date);
}
