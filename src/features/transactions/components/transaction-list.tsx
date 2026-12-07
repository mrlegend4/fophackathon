"use client";

import type { Transaction } from "../data/mock-transactions";
import { dateLabelFor } from "../data/mock-transactions";
import { formatRm } from "@/lib/format";
import { ChevronRight } from "lucide-react";

function Amount({ transaction }: { transaction: Transaction }) {
  // Transfers render neutral: an own-account move is neither income nor
  // expense, so it gets neither accent colour.
  const isIncome = transaction.type === "income";
  const isTransfer = transaction.type === "transfer";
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
  transaction: Transaction;
  onSelect: (transaction: Transaction) => void;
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
            {transaction.category} · {transaction.bank}
          </span>
        </span>
        <span className="shrink-0 text-right">
          <span className="block">
            <Amount transaction={transaction} />
          </span>
          <span className="mt-0.5 block text-xs tabular-nums text-muted">
            {transaction.time}
          </span>
        </span>
        <ChevronRight
          size={15}
          strokeWidth={2}
          className="shrink-0 text-muted/70"
        />
      </button>
    </li>
  );
}

export function TransactionGroups({
  transactions,
  today,
  onSelect,
}: {
  transactions: Transaction[];
  today: Date | null;
  onSelect: (transaction: Transaction) => void;
}) {
  // Group by daysAgo so "Today"/"Yesterday" buckets are correct even while
  // `today` is still resolving on the server render.
  const groups = new Map<number, Transaction[]>();
  for (const transaction of transactions) {
    const bucket = groups.get(transaction.daysAgo) ?? [];
    bucket.push(transaction);
    groups.set(transaction.daysAgo, bucket);
  }

  // TNG-style layout: date headings sit directly on the page background,
  // each date's rows form one flat white block with thin dividers between
  // rows. No wrapping card, no per-date cards.
  return (
    <div>
      {[...groups.entries()].map(([daysAgo, items]) => (
        <section key={daysAgo} aria-label={dateLabelFor(daysAgo, today ?? new Date(0))}>
          <h3 className="px-1 pb-2 pt-5 text-xs font-medium text-muted first:pt-0 sm:px-1.5">
            {today ? dateLabelFor(daysAgo, today) : `${daysAgo} days ago`}
          </h3>
          <ul className="divide-y divide-line bg-white">
            {items.map((transaction) => (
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
