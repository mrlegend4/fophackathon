"use client";

import type { TransactionDto } from "../lib/api";
import { formatRm } from "@/lib/format";
import { Modal } from "@/components/modal";
import { Button } from "@/components/button";
import { XIcon } from "@/components/icons";

const TYPE_LABEL: Record<TransactionDto["type"], string> = {
  INCOME: "Income",
  EXPENSE: "Expense",
  TRANSFER: "Transfer (own account)",
};

/** Formats an ISO transaction date for display — calendar semantics,
 *  no timezone shifting, no fabricated time of day. */
function formatIsoDate(isoDate: string): string {
  const [year, month, day] = isoDate.split("-").map(Number);
  return new Intl.DateTimeFormat("en-MY", {
    day: "numeric",
    month: "long",
    year: "numeric",
  }).format(new Date(year, month - 1, day));
}

export function TransactionDetailModal({
  transaction,
  onClose,
}: {
  transaction: TransactionDto | null;
  onClose: () => void;
}) {
  if (!transaction) return null;

  const isIncome = transaction.type === "INCOME";
  const isTransfer = transaction.type === "TRANSFER";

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
          <XIcon size={18} />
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
              Date
            </dt>
            <dd className="mt-1 text-sm text-navy">
              {formatIsoDate(transaction.transactionDate)}
            </dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Originating bank
            </dt>
            <dd className="mt-1 text-sm text-navy">{transaction.bankName}</dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Account
            </dt>
            <dd className="mt-1 text-sm text-navy">
              {transaction.maskedAccountNumber}
            </dd>
          </div>
        </dl>

        <p className="mt-4 text-[12px] leading-4 text-muted">
          Historical records stay linked to their original account, even
          after that account is disconnected or removed.
        </p>
      </div>

      <div className="flex justify-end border-t border-line px-5 py-4">
        <Button variant="secondary" onClick={onClose}>
          Close
        </Button>
      </div>
    </Modal>
  );
}
