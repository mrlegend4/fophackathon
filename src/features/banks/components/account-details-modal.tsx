"use client";

import { useEffect, useRef } from "react";
import type { BankAccount as ApiBankAccount } from "../lib/api";
import { bankFromCatalogue } from "../data/bank-catalogue";
import { formatRm } from "../lib/format";
import { BankLogo } from "@/components/bank-logo";
import { Button } from "@/components/button";
import { StatusBadge } from "./status-badge";
import { Modal } from "@/components/modal";

// Account details from the backend record. The masked number is the only
// account number that exists here. The bank-account API has no
// transaction-history endpoint, so the previous mock-transaction section
// is removed entirely — no fabricated history is shown.
export function AccountDetailsModal({
  account,
  onClose,
}: {
  account: ApiBankAccount | null;
  onClose: () => void;
}) {
  const previouslyFocused = useRef<HTMLElement | null>(null);

  useEffect(() => {
    if (account) {
      previouslyFocused.current = document.activeElement as HTMLElement;
    }
  }, [account]);

  if (!account) return null;

  const bank = bankFromCatalogue(account.bankName);

  return (
    <Modal
      open={!!account}
      onClose={onClose}
      title={`${account.bankName} account details`}
    >
      <div className="max-h-[85vh] overflow-y-auto">
        <div className="flex items-start justify-between gap-3 border-b border-line px-5 py-4 sm:px-6">
          <div className="flex items-center gap-4">
            <BankLogo bank={bank} />
            <div>
              <h2 className="text-base font-semibold text-navy">
                {account.bankName}
              </h2>
              <p className="text-sm text-muted">
                {account.maskedAccountNumber}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close account details"
            className="flex h-9 w-9 items-center justify-center rounded-md text-muted transition-colors hover:bg-faint hover:text-navy focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
          >
            <span aria-hidden="true" className="text-lg leading-none">
              ×
            </span>
          </button>
        </div>

        <div className="px-5 py-4 sm:px-6">
          <dl className="grid grid-cols-1 gap-x-6 gap-y-3 sm:grid-cols-2">
            <div>
              <dt className="text-xs font-medium uppercase tracking-wide text-muted">
                Account holder
              </dt>
              <dd className="mt-1 text-sm text-navy">
                {account.accountHolderName}
              </dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wide text-muted">
                Account type
              </dt>
              <dd className="mt-1 text-sm text-navy">{account.accountType}</dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wide text-muted">
                Balance
              </dt>
              <dd className="mt-1 text-sm font-semibold tabular-nums text-navy">
                {account.availableBalance === null ? (
                  <span className="font-normal text-muted">Not set</span>
                ) : (
                  formatRm(account.availableBalance)
                )}
              </dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wide text-muted">
                Status
              </dt>
              <dd className="mt-1">
                <StatusBadge
                  status={account.connected ? "connected" : "disconnected"}
                />
              </dd>
            </div>
          </dl>

          <div className="mt-4 rounded-md bg-faint px-4 py-3">
            <p className="text-xs text-muted">
              {account.availableBalance === null
                ? "This account has no balance configured yet. It will not contribute to Safe to Spend until a balance is set."
                : account.connected
                  ? "The balance shown is manually entered demo data, not bank-verified. Connected accounts contribute to Safe to Spend."
                  : "Disconnected: the record is retained but excluded from Safe to Spend calculations."}
            </p>
          </div>
        </div>

        <div className="flex justify-end border-t border-line px-5 py-4 sm:px-6">
          <Button variant="secondary" onClick={onClose}>
            Close
          </Button>
        </div>
      </div>
    </Modal>
  );
}
