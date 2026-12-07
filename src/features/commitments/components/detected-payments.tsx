"use client";

import type { DetectedPayment } from "../data/mock-commitments";
import { formatRm } from "@/lib/format";
import { BankTile, bankIdOf } from "@/components/bank-logo";
import { BadgePercent } from "lucide-react";

// Confidence is shown as a label plus a small meter. It measures pattern
// strength in the transaction history, not certainty of a debt.
function Confidence({ value }: { value: number }) {
  const tone =
    value >= 95
      ? { bar: "bg-[#0E9F6E]", text: "text-[#0E9F6E]" }
      : value >= 90
        ? { bar: "bg-indigo", text: "text-indigo-pressed" }
        : { bar: "bg-[#D97706]", text: "text-[#D97706]" };
  return (
    <span className="inline-flex items-center gap-1.5">
      <span
        aria-hidden="true"
        className="h-1.5 w-12 overflow-hidden rounded-full bg-line"
      >
        <span
          className={`block h-full rounded-full ${tone.bar}`}
          style={{ width: `${value}%` }}
        />
      </span>
      <span className={`text-xs font-semibold tabular-nums ${tone.text}`}>
        {value}%
      </span>
    </span>
  );
}

export function DetectedPaymentItem({
  payment,
  onConfirm,
  onDismiss,
}: {
  payment: DetectedPayment;
  onConfirm: (payment: DetectedPayment) => void;
  onDismiss: (payment: DetectedPayment) => void;
}) {
  return (
    <li className="px-4 py-4 sm:px-5">
      <div className="flex items-center gap-3.5">
        <BankTile bankId={bankIdOf(payment.bank)} />
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-semibold text-navy">
            {payment.merchant}
          </p>
          <p className="mt-0.5 truncate text-xs text-muted">
            {payment.bank} · {payment.frequency}
          </p>
        </div>
        <div className="shrink-0 text-right">
          <p className="text-sm font-semibold tabular-nums text-navy">
            {formatRm(payment.amount)}
          </p>
          <p className="mt-0.5 text-xs text-muted">
            per {payment.frequency.toLowerCase().replace("ly", "")}
          </p>
        </div>
      </div>
      <div className="mt-3 flex flex-wrap items-center justify-between gap-2.5">
        <span className="flex items-center gap-1.5">
          <BadgePercent size={13} strokeWidth={1.8} className="text-muted" />
          <Confidence value={payment.confidence} />
        </span>
        <span className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => onConfirm(payment)}
            className="inline-flex min-h-[34px] items-center rounded-md border border-transparent bg-indigo px-3.5 text-xs font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
          >
            Confirm
          </button>
          <button
            type="button"
            onClick={() => onDismiss(payment)}
            className="inline-flex min-h-[34px] items-center rounded-md border border-indigo/40 bg-white px-3.5 text-xs font-semibold text-indigo-pressed transition-colors hover:bg-indigo/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
          >
            Dismiss
          </button>
        </span>
      </div>
    </li>
  );
}

export function EmptyDetected() {
  return (
    <p className="px-4 py-8 text-center text-sm text-muted sm:px-5">
      No pending detections. Newly recurring payments appear here for review.
    </p>
  );
}
