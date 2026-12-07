"use client";

import Link from "next/link";
import type { Bank } from "@/features/banks/types";
import { formatRm } from "@/lib/format";
import { BankLogo } from "@/components/bank-logo";
import { StatusBadge } from "@/features/banks/components/status-badge";
import { ChevronRightIcon } from "@/components/icons";

// Compact balance + bank preview for Today: total across connected
// accounts plus one row per connected bank. Management actions live on
// the Accounts page; this only links there.
export function TotalBalancePreview({ banks }: { banks: Bank[] }) {
  const connected = banks.filter((bank) => bank.connection);
  const total = connected.reduce(
    (sum, bank) => sum + (bank.account?.balance ?? 0),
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
        {connected.map((bank) => (
          <li
            key={bank.definition.id}
            className="flex items-center justify-between gap-3 py-2.5"
          >
            <div className="flex min-w-0 items-center gap-2.5">
              <BankLogo bank={bank.definition} />
              <div className="min-w-0">
                <p className="truncate text-sm font-medium text-navy">
                  {bank.definition.shortName}
                </p>
                <p className="text-xs text-muted">
                  {bank.account?.maskedNumber}
                </p>
              </div>
            </div>
            <div className="flex items-center gap-2.5">
              <StatusBadge status={bank.connection?.status ?? "disconnected"} />
              <p className="text-sm font-semibold tabular-nums text-navy">
                {formatRm(bank.account?.balance ?? 0)}
              </p>
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}
