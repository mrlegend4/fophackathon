"use client";

import type { TransactionDto } from "../lib/api";
import { formatRm } from "@/lib/format";
import { ChevronRightIcon } from "@/components/icons";

function Amount({ transaction }: { transaction: TransactionDto }) {
  // Transfers render neutral: an own-account move is neither income nor
  // expense, so it gets neither accent colour.
  const isIncome = transaction.type === "INCOME";
  const isTransfer = transaction.type === "TRANSFER";
  return (
    <span
      className={`text-sm font-semibold tabular-nums ${
        isIncome ? "text-indigo" : isTransfer ? "text-muted" : "text-navy"
      }`}
    >
      {isIncome ? "+" : isTransfer ? "" : "-"}
      {formatRm(transaction.amount)}
    </span>
  );
}

export function TransactionRow({
  transaction,
  onSelect,
}: {
  transaction: TransactionDto;
  onSelect: (transaction: TransactionDto) => void;
}) {
  return (
    <li>
      <button
        type="button"
        onClick={() => onSelect(transaction)}
        aria-label={`View ${transaction.merchant} transaction details`}
        className="flex w-full items-center gap-3 px-4 py-3 text-left transition-colors hover:bg-faint focus-visible:bg-faint focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-indigo sm:px-5"
      >
        <span className="min-w-0 flex-1">
          <span className="block truncate text-sm font-medium text-navy">
            {transaction.merchant}
          </span>
          <span className="mt-0.5 block truncate text-xs text-muted">
            {transaction.category} · {transaction.bankName}
          </span>
        </span>
        <span className="shrink-0 text-right">
          <span className="block">
            <Amount transaction={transaction} />
          </span>
        </span>
        <ChevronRightIcon
          size={15}
          className="shrink-0 text-muted/70"
        />
      </button>
    </li>
  );
}

/** "Today" / "Yesterday" relative labels for ISO dates. */
function dateLabel(isoDate: string, today: Date): string {
  const formatted = new Intl.DateTimeFormat("en-MY", {
    day: "numeric",
    month: "short",
  }).format(isoToLocalDate(isoDate));
  const daysAgo = calendarDaysBetween(isoDate, today);
  if (daysAgo === 0) return `Today · ${formatted}`;
  if (daysAgo === 1) return `Yesterday · ${formatted}`;
  return formatted;
}

/** Parses an ISO calendar date (YYYY-MM-DD) into a local Date at
 *  midnight — pure calendar semantics, no timezone shifting. */
function isoToLocalDate(isoDate: string): Date {
  const [year, month, day] = isoDate.split("-").map(Number);
  return new Date(year, month - 1, day);
}

/** Whole calendar days from `today` until the ISO date (negative = past). */
function calendarDaysBetween(isoDate: string, today: Date): number {
  const target = isoToLocalDate(isoDate);
  const now = new Date(today.getFullYear(), today.getMonth(), today.getDate());
  return Math.round((target.getTime() - now.getTime()) / 86_400_000);
}

export function TransactionGroups({
  transactions,
  today,
  onSelect,
}: {
  transactions: TransactionDto[];
  today: Date | null;
  onSelect: (transaction: TransactionDto) => void;
}) {
  // Group by ISO calendar date; the backend already orders the list
  // (date desc, id desc), so each group's rows keep that order.
  // Grouping by date string — plain object with sorted keys, no Maps
  // needed for this display-only derivation.
  const dates: string[] = [];
  const byDate: Record<string, TransactionDto[]> = {};
  for (const transaction of transactions) {
    const key = transaction.transactionDate;
    if (!byDate[key]) {
      byDate[key] = [];
      dates.push(key);
    }
    byDate[key].push(transaction);
  }
  // Dates arrive sorted descending from the backend; sort defensively
  // anyway (string sort on ISO dates equals chronological sort).
  dates.sort((a, b) => b.localeCompare(a));

  // TNG-style layout: date headings sit directly on the page background,
  // each date's rows form one flat white block with thin dividers between
  // rows. No wrapping card, no per-date cards.
  return (
    <div>
      {dates.map((isoDate) => (
        <section
          key={isoDate}
          aria-label={today ? dateLabel(isoDate, today) : isoDate}
        >
          <h3 className="px-1 pb-2 pt-5 text-xs font-medium text-muted first:pt-0 sm:px-1.5">
            {today ? dateLabel(isoDate, today) : isoDate}
          </h3>
          <ul className="divide-y divide-line bg-white">
            {byDate[isoDate].map((transaction) => (
              <TransactionRow
                key={transaction.id}
                transaction={transaction}
                onSelect={onSelect}
              />
            ))}
          </ul>
        </section>
      ))}
    </div>
  );
}
