"use client";

import { useCallback, useMemo, useState } from "react";
import type { Bank } from "../types";
import {
  INITIAL_BANKS,
  createAccountForBank,
  createConnection,
  BANK_DEFINITIONS,
} from "../data/mock-banks";
import { formatRm } from "../lib/format";
import { Button } from "./button";
import { BankAccountRow } from "./bank-account-row";
import { ConnectBankModal } from "./connect-bank-modal";
import { AccountDetailsModal } from "./account-details-modal";

const SYNC_DURATION_MS = 1500;

export function MyBanks() {
  const [banks, setBanks] = useState<Bank[]>(INITIAL_BANKS);
  const [connectOpen, setConnectOpen] = useState(false);
  const [detailsBankId, setDetailsBankId] = useState<string | null>(null);

  const totalBalance = useMemo(
    () =>
      banks.reduce(
        (sum, bank) => sum + (bank.connection ? bank.account?.balance ?? 0 : 0),
        0
      ),
    [banks]
  );

  const connectedCount = banks.filter((bank) => bank.connection).length;

  const connectedBankIds = useMemo(
    () => banks.filter((bank) => bank.connection).map((bank) => bank.definition.id),
    [banks]
  );

  const handleConnected = useCallback((bankId: string) => {
    setBanks((prev) =>
      prev.map((bank) => {
        if (bank.definition.id !== bankId || bank.connection) return bank;
        const account = createAccountForBank(bankId);
        return { ...bank, account, connection: createConnection(account.id) };
      })
    );
  }, []);

  const handleDisconnect = useCallback((bankId: string) => {
    setBanks((prev) =>
      prev.map((bank) =>
        bank.definition.id === bankId
          ? { ...bank, account: null, connection: null }
          : bank
      )
    );
  }, []);

  const handleSync = useCallback((bankId: string) => {
    setBanks((prev) =>
      prev.map((bank) =>
        bank.definition.id === bankId && bank.connection
          ? { ...bank, connection: { ...bank.connection, status: "syncing" } }
          : bank
      )
    );
    setTimeout(() => {
      setBanks((prev) =>
        prev.map((bank) =>
          bank.definition.id === bankId && bank.connection
            ? {
                ...bank,
                connection: {
                  ...bank.connection,
                  status: "connected",
                  lastSyncedAt: new Date().toISOString(),
                },
              }
            : bank
        )
      );
    }, SYNC_DURATION_MS);
  }, []);

  const detailsBank = useMemo(
    () => banks.find((bank) => bank.definition.id === detailsBankId) ?? null,
    [banks, detailsBankId]
  );

  return (
    <div className="min-h-dvh bg-canvas">
      <header className="border-b border-line bg-white">
        <div className="mx-auto flex max-w-5xl items-center justify-between px-5 py-4 sm:px-8">
          <div className="flex items-center gap-2">
            <span
              aria-hidden="true"
              className="flex h-7 w-7 items-center justify-center rounded-md bg-indigo text-sm font-bold text-white"
            >
              C
            </span>
            <span className="text-base font-semibold text-navy">
              CommitWise
            </span>
          </div>
          <nav aria-label="Main" className="hidden gap-6 sm:flex">
            <span className="text-sm font-medium text-navy">My Banks</span>
            <span className="text-sm text-muted">Insights</span>
            <span className="text-sm text-muted">Settings</span>
          </nav>
        </div>
      </header>

      <main className="mx-auto max-w-5xl px-5 py-8 sm:px-8 sm:py-10">
        <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
          <div>
            <h1 className="text-2xl font-bold tracking-tight text-navy">
              My Banks
            </h1>
            <p className="mt-1 max-w-xl text-sm leading-6 text-muted">
              Link your Malaysian bank accounts once and track balances and
              transactions in CommitWise.
            </p>
          </div>
          <Button
            variant="primary"
            onClick={() => setConnectOpen(true)}
            className="sm:shrink-0"
          >
            Connect bank
          </Button>
        </div>

        <section
          aria-labelledby="total-balance-heading"
          className="mt-8 rounded-lg border border-line bg-white"
        >
          <div className="flex flex-col gap-2 px-5 py-5 sm:flex-row sm:items-baseline sm:justify-between sm:px-6 sm:py-6">
            <h2
              id="total-balance-heading"
              className="text-sm font-medium text-muted"
            >
              Total connected balance
            </h2>
            <p className="text-3xl font-bold tabular-nums tracking-tight text-navy">
              {formatRm(totalBalance)}
            </p>
          </div>
          <div className="border-t border-line px-5 py-3 sm:px-6">
            <p className="text-xs text-muted">
              {connectedCount} of {BANK_DEFINITIONS.length} banks connected
            </p>
          </div>
        </section>

        <section
          aria-labelledby="accounts-heading"
          className="mt-6 rounded-lg border border-line bg-white"
        >
          <h2
            id="accounts-heading"
            className="border-b border-line px-5 py-4 text-sm font-semibold text-navy sm:px-6"
          >
            Connected accounts
          </h2>
          <ul className="divide-y divide-line">
            {banks.map((bank) => (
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
      </main>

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
