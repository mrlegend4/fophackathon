"use client";

import Link from "next/link";
import type { BankAccount } from "@/features/banks/lib/api";
import { bankFromCatalogue } from "@/features/banks/data/bank-catalogue";
import { formatRm } from "@/lib/format";
import { BankLogo } from "@/components/bank-logo";
import { StatusBadge } from "@/features/banks/components/status-badge";
import { ChevronRightIcon } from "@/components/icons";

// Compact balance + account preview for Today: total across connected
// accounts with a known balance plus one row per connected account.
// Management actions live on the Accounts page; this only links there.
//
// All data is backend truth. Disconnected accounts are excluded. A null
// balance is never treated as RM0 — the row shows "Balance not set" and
// contributes nothing to the total. This presentation total is separate
// from the Safe to Spend engine's startingBalance, which comes from
// GET /api/safetospend.
export function TotalBalancePreview({ accounts }: { accounts: BankAccount[] }) {
  const connected = accounts.filter((account) => account.connected);
  // Only known balances are summed; null balances contribute nothing.
  const withBalance = connected.filter(
    (account) => account.availableBalance !== null
  );
  const total = withBalance.reduce(
    (sum, account) => sum + (account.availableBalance ?? 0),
    0
  );

  if (connected.length === 0) {
    return null;
  }

  return (
    <section
      aria-labelledby="total-balance-heading"
      className="rounded-xl border border-line bg-white p-5"
    >
      <div className="flex items-baseline justify-between gap-3">
        <h2
          id="total-balance-heading"
          className="text-sm font-semibold text-navy"
        >
          Total balance
        </h2>
        <Link
          href="/accounts"
          className="inline-flex min-h-[32px] items-center gap-0.5 text-xs font-semibold text-indigo transition-colors hover:text-indigo-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
        >
          Accounts
          <ChevronRightIcon size={13} />
        </Link>
      </div>
      <p className="mt-1.5 text-2xl font-bold tabular-nums tracking-tight text-navy">
        {formatRm(total)}
      </p>

      <ul className="mt-3 divide-y divide-line border-t border-line">
        {connected.map((account) => {
          const bank = bankFromCatalogue(account.bankName);
          return (
            <li
              key={account.id}
              className="flex items-center justify-between gap-3 py-2.5"
            >
              <div className="flex min-w-0 items-center gap-2.5">
                <BankLogo bank={bank} />
                <div className="min-w-0">
                  <p className="truncate text-sm font-medium text-navy">
                    {bank.shortName}
                  </p>
                  <p className="text-xs text-muted">
                    {account.maskedAccountNumber}
                  </p>
                </div>
              </div>
              <div className="flex items-center gap-2.5">
                <StatusBadge
                  status={account.connected ? "connected" : "disconnected"}
                />
                {account.availableBalance === null ? (
                  <p className="text-sm font-medium text-muted">
                    Balance not set
                  </p>
                ) : (
                  <p className="text-sm font-semibold tabular-nums text-navy">
                    {formatRm(account.availableBalance)}
                  </p>
                )}
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
