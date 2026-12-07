"use client";

import { useEffect, useState } from "react";
import type { Bank, Transaction } from "../types";
import { getTransactionsForAccount } from "../data/mock-banks";
import { formatRm, formatDateTime, formatTransactionDate } from "../lib/format";
import { BankLogo } from "@/components/bank-logo";
import { Button } from "@/components/button";
import { StatusBadge } from "./status-badge";
import { Modal } from "@/components/modal";

interface AccountDetailsModalProps {
  bank: Bank | null;
  onClose: () => void;
}

export function AccountDetailsModal({ bank, onClose }: AccountDetailsModalProps) {
  const [loadedForAccountId, setLoadedForAccountId] = useState<string | null>(
    null
  );
  const [transactions, setTransactions] = useState<Transaction[]>([]);

  useEffect(() => {
    const accountId = bank?.account?.id;
    if (!accountId) return;
    const timer = setTimeout(() => {
      setTransactions(getTransactionsForAccount(accountId));
      setLoadedForAccountId(accountId);
    }, 600);
    return () => clearTimeout(timer);
  }, [bank]);

  const accountId = bank?.account?.id;
  const loading = !!accountId && loadedForAccountId !== accountId;

  if (!bank?.account) return null;

  const { definition, account, connection } = bank;

  return (
    <Modal open={!!bank} onClose={onClose} title={`${definition.name} account details`}>
      <div className="max-h-[85vh] overflow-y-auto">
        <div className="flex items-start justify-between gap-3 border-b border-line px-5 py-4 sm:px-6">
          <div className="flex items-center gap-4">
            <BankLogo bank={definition} />
            <div>
              <h2 className="text-base font-semibold text-navy">
                {definition.name}
              </h2>
              <p className="text-sm text-muted">{account.maskedNumber}</p>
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
              <dd className="mt-1 text-sm text-navy">{account.accountName}</dd>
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
                {formatRm(account.balance)}
              </dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wide text-muted">
                Status
              </dt>
              <dd className="mt-1">
                {connection && <StatusBadge status={connection.status} />}
              </dd>
            </div>
          </dl>

          <div className="mt-4 rounded-md bg-faint px-4 py-3">
            <p className="text-xs text-muted">
              {connection?.lastSyncedAt
                ? `Last synchronised ${formatDateTime(connection.lastSyncedAt)}`
                : "Never synchronised"}
            </p>
          </div>

          <div className="mt-6">
            <h3 className="text-sm font-semibold text-navy">
              Recent transactions
            </h3>
            {loading ? (
              <p role="status" className="mt-3 rounded-md border border-line px-4 py-3 text-sm text-muted">
                Loading transactions…
              </p>
            ) : transactions.length === 0 ? (
              <p className="mt-3 rounded-md border border-line px-4 py-3 text-sm text-muted">
                No transactions recorded for this account yet. Run a sync to
                fetch them.
              </p>
            ) : (
              <ul className="mt-2 divide-y divide-line rounded-md border border-line">
                {transactions.map((txn) => (
                  <li
                    key={txn.id}
                    className="flex items-center justify-between gap-3 px-4 py-3"
                  >
                    <div className="min-w-0">
                      <p className="truncate text-sm text-navy">
                        {txn.description}
                      </p>
                      <p className="mt-0.5 text-xs text-muted">
                        {formatTransactionDate(txn.date)}
                      </p>
                    </div>
                    <p
                      className={`shrink-0 text-sm font-semibold tabular-nums ${
                        txn.amount < 0 ? "text-navy" : "text-[#0E6E3C]"
                      }`}
                    >
                      {txn.amount < 0 ? "" : "+"}
                      {formatRm(Math.abs(txn.amount))}
                    </p>
                  </li>
                ))}
              </ul>
            )}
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
