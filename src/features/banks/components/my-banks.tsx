"use client";

import { useMemo, useState } from "react";
import {
  BANK_DEFINITIONS,
  BALANCE_TREND,
  LAST_MONTH_DELTA,
} from "../data/mock-banks";
import { useBanks } from "../lib/use-banks";
import { Button } from "@/components/button";
import { PlusIcon, InfoIcon, ChevronDownIcon } from "@/components/icons";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { BalanceSummary } from "./balance-summary";
import { ConnectionStats } from "./connection-stats";
import { BankAccountRow } from "./bank-account-row";
import { ConnectBankModal } from "./connect-bank-modal";
import { AccountDetailsModal } from "./account-details-modal";

type SortOrder = "latest" | "balance";

export function MyBanks() {
  const {
    banks,
    handleConnected,
    handleDisconnect,
    handleSync,
  } = useBanks();
  const [connectOpen, setConnectOpen] = useState(false);
  const [detailsBankId, setDetailsBankId] = useState<string | null>(null);
  const [sortOrder, setSortOrder] = useState<SortOrder>("latest");

  const totalBalance = useMemo(
    () =>
      banks.reduce(
        (sum, bank) => sum + (bank.connection ? bank.account?.balance ?? 0 : 0),
        0
      ),
    [banks]
  );

  const connectedCount = banks.filter((bank) => bank.connection).length;
  const accountCount = connectedCount;

  const lastSyncedAt = useMemo(() => {
    const times = banks
      .map((bank) => bank.connection?.lastSyncedAt)
      .filter((time): time is string => !!time)
      .sort();
    return times.length > 0 ? times[times.length - 1] : null;
  }, [banks]);

  const connectedBankIds = useMemo(
    () =>
      banks.filter((bank) => bank.connection).map((bank) => bank.definition.id),
    [banks]
  );

  const sortedBanks = useMemo(() => {
    const copy = [...banks];
    if (sortOrder === "balance") {
      copy.sort((a, b) => (b.account?.balance ?? 0) - (a.account?.balance ?? 0));
    } else {
      copy.sort(
        (a, b) =>
          new Date(b.connection?.lastSyncedAt ?? 0).getTime() -
          new Date(a.connection?.lastSyncedAt ?? 0).getTime()
      );
    }
    return copy;
  }, [banks, sortOrder]);

  const detailsBank = useMemo(
    () => banks.find((bank) => bank.definition.id === detailsBankId) ?? null,
    [banks, detailsBankId]
  );

  const allConnected = connectedCount === BANK_DEFINITIONS.length;

  return (
    <div className="min-h-dvh bg-canvas pb-20 md:pb-0">
      <AppHeader onNotifications={() => {}} />

      <main className="mx-auto max-w-5xl px-4 py-6 sm:px-8 sm:py-8">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h1 className="text-xl font-bold tracking-tight text-navy sm:text-2xl">
              Accounts
            </h1>
            <p className="mt-1 text-sm text-muted">
              Manage the bank accounts you have connected to CommitWise.
            </p>
          </div>
          <Button
            variant="primary"
            onClick={() => setConnectOpen(true)}
            icon={<PlusIcon size={14} />}
            className="sm:shrink-0"
          >
            Connect bank
          </Button>
        </div>

        <div className="mt-6 space-y-4">
          <BalanceSummary
            total={totalBalance}
            deltaPercent={LAST_MONTH_DELTA.percent}
            trend={BALANCE_TREND}
          />

          <ConnectionStats
            connected={connectedCount}
            total={BANK_DEFINITIONS.length}
            accountCount={accountCount}
            lastSyncedAt={lastSyncedAt}
          />
        </div>

        <section
          aria-labelledby="accounts-heading"
          className="mt-6 rounded-xl border border-line bg-white"
        >
          <div className="flex items-center justify-between border-b border-line px-4 py-4 sm:px-5">
            <h2
              id="accounts-heading"
              className="text-sm font-semibold text-navy"
            >
              Connected accounts
            </h2>
            <label className="flex items-center gap-1.5 text-xs text-muted">
              <span className="sr-only sm:not-sr-only">Sort by</span>
              <select
                value={sortOrder}
                onChange={(event) =>
                  setSortOrder(event.target.value as SortOrder)
                }
                className="cursor-pointer rounded-md border border-line-strong bg-white py-1.5 pl-2.5 pr-7 text-xs font-medium text-navy transition-colors hover:bg-faint focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-indigo"
                aria-label="Sort accounts"
              >
                <option value="latest">Latest</option>
                <option value="balance">Balance</option>
              </select>
              <ChevronDownIcon
                size={12}
                className="pointer-events-none -ml-6 text-muted"
              />
            </label>
          </div>
          <ul className="divide-y divide-line">
            {sortedBanks.map((bank) => (
              <BankAccountRow
                key={bank.definition.id}
                bank={bank}
                onConnect={() => setConnectOpen(true)}
                onViewDetails={(bankId) => setDetailsBankId(bankId)}
                onSync={handleSync}
                onDisconnect={handleDisconnect}
              />
            ))}
          </ul>
        </section>

        <div
          role="status"
          className="mt-6 flex items-start gap-3 rounded-xl border border-line bg-white px-4 py-3.5"
        >
          <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-indigo/10 text-indigo-pressed">
            <InfoIcon size={13} />
          </span>
          <p className="text-xs leading-5 text-muted">
            Demo integrations: these bank connections are simulated for the
            hackathon prototype. No real bank APIs are connected; balances and
            sync activity are mock data.
          </p>
        </div>

        {allConnected && (
          <p className="sr-only" role="status">
            All {BANK_DEFINITIONS.length} banks connected.
          </p>
        )}
      </main>

      <BottomNav active="accounts" />

      <ConnectBankModal
        open={connectOpen}
        onClose={() => setConnectOpen(false)}
        onConnected={handleConnected}
        connectedBankIds={connectedBankIds}
      />

      <AccountDetailsModal
        bank={detailsBank}
        onClose={() => setDetailsBankId(null)}
      />
    </div>
  );
}
