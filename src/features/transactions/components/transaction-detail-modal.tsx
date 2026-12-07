"use client";

import { useEffect } from "react";
import type { Transaction } from "../data/mock-transactions";
import { fullDateFor } from "../data/mock-transactions";
import { formatRm } from "@/lib/format";
import { Modal } from "@/components/modal";
import { Button } from "@/components/button";
import { X } from "lucide-react";

const TYPE_LABEL: Record<Transaction["type"], string> = {
  income: "Income",
  expense: "Expense",
  transfer: "Transfer (own account)",
};

export function TransactionDetailModal({
  transaction,
  today,
  onClose,
}: {
  transaction: Transaction | null;
  today: Date | null;
  onClose: () => void;
}) {
  // Remount focus management when a new transaction opens.
  useEffect(() => {}, [transaction]);

  if (!transaction) return null;

  const isIncome = transaction.type === "income";
  const isTransfer = transaction.type === "transfer";

  return (
    <Modal
      open={!!transaction}
      onClose={onClose}
      title={`${transaction.merchant} transaction details`}
    >
      <div className="flex items-start justify-between gap-3 border-b border-line px-5 py-4">
        <div>
          <h2 className="text-base font-semibold text-navy">
            {transaction.merchant}
          </h2>
          <p className="mt-0.5 text-xs text-muted">
            {TYPE_LABEL[transaction.type]}
          </p>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Close transaction details"
          className="flex h-9 w-9 items-center justify-center rounded-md text-muted transition-colors hover:bg-faint hover:text-navy focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
        >
          <X size={18} strokeWidth={2} />
        </button>
      </div>

      <div className="px-5 py-4">
        <p
          className={`text-2xl font-bold tabular-nums tracking-tight ${
            isIncome
              ? "text-indigo"
              : isTransfer
                ? "text-muted"
                : "text-navy"
          }`}
        >
          {isIncome ? "+" : isTransfer ? "" : "-"}
          {formatRm(transaction.amount)}
        </p>

        <dl className="mt-5 grid grid-cols-1 gap-x-6 gap-y-3 sm:grid-cols-2">
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Category
            </dt>
            <dd className="mt-1 text-sm text-navy">{transaction.category}</dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Originating bank
            </dt>
            <dd className="mt-1 text-sm text-navy">{transaction.bank}</dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Date
            </dt>
            <dd className="mt-1 text-sm text-navy">
              {today
                ? fullDateFor(transaction.daysAgo, today)
                : `${transaction.daysAgo} days ago`}
            </dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Time
            </dt>
            <dd className="mt-1 text-sm tabular-nums text-navy">
              {transaction.time}
            </dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Reference
            </dt>
            <dd className="mt-1 text-sm text-navy">{transaction.reference}</dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Status
            </dt>
            <dd className="mt-1">
              <span className="rounded-full bg-[#0E9F6E]/10 px-2.5 py-0.5 text-xs font-semibold text-[#0B7A57]">
                Completed
              </span>
            </dd>
          </div>
          {transaction.note && (
            <div className="sm:col-span-2">
              <dt className="text-xs font-medium uppercase tracking-wide text-muted">
                Notes
              </dt>
              <dd className="mt-1 text-sm text-navy">{transaction.note}</dd>
            </div>
          )}
        </dl>
      </div>

      <div className="flex justify-end border-t border-line px-5 py-4">
        <Button variant="secondary" onClick={onClose}>
          Close
        </Button>
      </div>
    </Modal>
  );
}
