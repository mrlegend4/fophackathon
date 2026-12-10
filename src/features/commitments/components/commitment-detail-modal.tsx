"use client";

import { useEffect, useRef } from "react";
import type { Commitment } from "../data/mock-commitments";
import { getHistoryFor } from "../data/mock-commitments";
import { formatRm, formatTransactionDate } from "@/lib/format";
import { isoDateToLocalDate } from "../data/mock-commitments";
import { BankTile, bankIdOf } from "@/components/bank-logo";
import { Modal } from "@/components/modal";
import { Button } from "@/components/button";
import { XIcon, BadgeCheckIcon } from "@/components/icons";

export function CommitmentDetailModal({
  commitment,
  onClose,
}: {
  commitment: Commitment | null;
  onClose: () => void;
}) {
  const previouslyFocused = useRef<HTMLElement | null>(null);

  useEffect(() => {
    if (commitment) {
      previouslyFocused.current = document.activeElement as HTMLElement;
    }
  }, [commitment]);

  if (!commitment) return null;

  const history = getHistoryFor(commitment.id);
  // Due-date arithmetic runs in the click handler's render (client-only
  // interaction), never during prerender: the modal only opens on click.
  // The backend's ISO nextDueDate is authoritative when present; the
  // relative day count only serves mock fixtures without a schedule.
  let nextDue: Date;
  if (commitment.nextDueDate !== null) {
    nextDue = isoDateToLocalDate(commitment.nextDueDate);
  } else {
    nextDue = new Date();
    nextDue.setDate(nextDue.getDate() + commitment.dueInDays);
  }
  const nextDueLabel = new Intl.DateTimeFormat("en-MY", {
    day: "numeric",
    month: "short",
    year: "numeric",
  }).format(nextDue);

  return (
    <Modal
      open={!!commitment}
      onClose={onClose}
      title={`${commitment.name} details`}
    >
      <div className="flex items-start justify-between gap-3 border-b border-line px-5 py-4">
        <div className="flex items-center gap-4">
          <BankTile bankId={bankIdOf(commitment.bank)} />
          <div>
            <h2 className="text-base font-semibold text-navy">
              {commitment.name}
            </h2>
            <p className="text-xs text-muted">
              {commitment.category} · {commitment.frequency}
            </p>
          </div>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Close commitment details"
          className="flex h-9 w-9 items-center justify-center rounded-md text-muted transition-colors hover:bg-faint hover:text-navy focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
        >
          <XIcon size={18} />
        </button>
      </div>

      <div className="px-5 py-4">
        <dl className="grid grid-cols-1 gap-x-6 gap-y-3 sm:grid-cols-2">
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Amount
            </dt>
            <dd className="mt-1 text-sm font-semibold tabular-nums text-navy">
              {formatRm(commitment.amount)}
            </dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Frequency
            </dt>
            <dd className="mt-1 text-sm text-navy">{commitment.frequency}</dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Originating bank
            </dt>
            <dd className="mt-1 text-sm text-navy">{commitment.bank}</dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-muted">
              Next due date
            </dt>
            <dd className="mt-1 text-sm text-navy">
              {nextDueLabel} ({commitment.dueInDays} days)
            </dd>
          </div>
          {commitment.origin === "detected" && (
            <div className="sm:col-span-2">
              <dt className="text-xs font-medium uppercase tracking-wide text-muted">
                Source
              </dt>
              <dd className="mt-1 flex items-center gap-1.5 text-sm text-navy">
                <BadgeCheckIcon size={14} className="text-indigo" />
                Confirmed from auto-detection
              </dd>
            </div>
          )}
        </dl>

        <div className="mt-5">
          <h3 className="text-sm font-semibold text-navy">
            Repayment history
          </h3>
          {history.length === 0 ? (
            <p className="mt-2 rounded-md border border-line px-4 py-3 text-sm text-muted">
              No repayment history recorded yet for this commitment. Recurring
              payments appear here once paid.
            </p>
          ) : (
            <ul className="mt-2 divide-y divide-line rounded-md border border-line">
              {history.map((entry) => (
                <li
                  key={entry.date}
                  className="flex items-center justify-between px-4 py-2.5"
                >
                  <span className="text-sm text-navy">
                    {formatTransactionDate(entry.date)}
                  </span>
                  <span className="flex items-center gap-2">
                    <span className="text-sm font-semibold tabular-nums text-navy">
                      {formatRm(entry.amount)}
                    </span>
                    <span className="rounded-full bg-[#0E9F6E]/10 px-2 py-0.5 text-[12px] font-semibold text-[#0B7A57]">
                      {entry.status}
                    </span>
                  </span>
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>

      <div className="flex justify-end border-t border-line px-5 py-4">
        <Button variant="secondary" onClick={onClose}>
          Close
        </Button>
      </div>
    </Modal>
  );
}
