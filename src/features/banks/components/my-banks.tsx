"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import type { BankAccount as ApiBankAccount } from "../lib/api";
import { BankApiError } from "../lib/api";
import { useBanks } from "../lib/use-banks";
import { Button } from "@/components/button";
import { PlusIcon, InfoIcon, ChevronDownIcon } from "@/components/icons";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { BalanceSummary } from "./balance-summary";
import { ConnectionStats } from "./connection-stats";
import { BankAccountRow } from "./bank-account-row";
import { ConnectBankModal } from "./connect-bank-modal";
import { AccountDetailsModal } from "./account-details-modal";
import { Modal } from "@/components/modal";

type SortOrder = "latest" | "balance";

// The Accounts page. Every figure and status comes from the Java Bank
// Account API — the backend is the only source of truth. All four data
// states are explicit: loading, empty, loaded, and error with Retry.
// No mock accounts, no fabricated trends or sync statistics.
export function MyBanks() {
  const {
    accounts,
    loadState,
    error,
    reload,
    connect,
    disconnect,
    reconnect,
    remove,
    isMutating,
  } = useBanks();
  const [connectOpen, setConnectOpen] = useState(false);
  const [detailsAccountId, setDetailsAccountId] = useState<number | null>(null);
  const [sortOrder, setSortOrder] = useState<SortOrder>("latest");
  // Confirmation dialog state for the destructive Remove action.
  const [removingAccount, setRemovingAccount] = useState<ApiBankAccount | null>(null);
  const [removeSubmitting, setRemoveSubmitting] = useState(false);
  // Success feedback for lifecycle actions (aria-live polite).
  const [actionNotice, setActionNotice] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const noticeTimer = useRef<ReturnType<typeof setTimeout> | null>(null);

  useEffect(() => {
    return () => {
      if (noticeTimer.current !== null) {
        clearTimeout(noticeTimer.current);
        noticeTimer.current = null;
      }
    };
  }, []);

  const showNotice = (message: string) => {
    if (noticeTimer.current !== null) {
      clearTimeout(noticeTimer.current);
    }
    setActionNotice(message);
    noticeTimer.current = setTimeout(() => {
      noticeTimer.current = null;
      setActionNotice(null);
    }, 4000);
  };

  // Backend truth only: connected accounts with a configured balance.
  const connectedAccounts = useMemo(
    () => accounts.filter((a) => a.connected && a.availableBalance !== null),
    [accounts]
  );
  const totalBalance = useMemo(
    () => connectedAccounts.reduce((sum, a) => sum + a.availableBalance!, 0),
    [connectedAccounts]
  );
  const connectedCount = useMemo(
    () => accounts.filter((a) => a.connected).length,
    [accounts]
  );

  const sortedAccounts = useMemo(() => {
    const copy = [...accounts];
    if (sortOrder === "balance") {
      copy.sort(
        (a, b) => (b.availableBalance ?? -1) - (a.availableBalance ?? -1)
      );
    }
    // "latest" keeps the backend's newest-first order.
    return copy;
  }, [accounts, sortOrder]);

  const detailsAccount = useMemo(
    () => accounts.find((a) => a.id === detailsAccountId) ?? null,
    [accounts, detailsAccountId]
  );

  const handleConnectSuccess = () => {
    setConnectOpen(false);
    showNotice("Account connected. It now appears in your accounts list.");
  };

  const handleDisconnect = (id: number) => {
    setActionError(null);
    disconnect(id)
      .then(({ result, listRefreshed }) => {
        showNotice(
          listRefreshed
            ? "Account disconnected. It is excluded from Safe to Spend but its record is retained."
            : `${result.bankName} ${result.maskedAccountNumber} disconnected on the backend, but the account list could not be refreshed — use Try again above.`
        );
      })
      .catch((err: unknown) => {
        setActionError(
          err instanceof Error ? err.message : "Disconnect failed. Try again."
        );
      });
  };

  const handleReconnect = (id: number) => {
    setActionError(null);
    reconnect(id)
      .then(({ result, listRefreshed }) => {
        showNotice(
          listRefreshed
            ? `${result.bankName} ${result.maskedAccountNumber} reconnected.`
            : `${result.bankName} ${result.maskedAccountNumber} reconnected on the backend, but the account list could not be refreshed — use Try again above.`
        );
      })
      .catch((err: unknown) => {
        setActionError(
          err instanceof Error ? err.message : "Reconnect failed. Try again."
        );
      });
  };

  const handleRemoveConfirmed = () => {
    if (!removingAccount || removeSubmitting) return;
    setRemoveSubmitting(true);
    setActionError(null);
    remove(removingAccount.id)
      .then(({ listRefreshed }) => {
        setRemovingAccount(null);
        showNotice(
          listRefreshed
            ? "Account removed."
            : "Account removed on the backend, but the account list could not be refreshed — use Try again above."
        );
      })
      .catch((err: unknown) => {
        // 409 ACCOUNT_IN_USE keeps the card: the account is referenced
        // by transaction or historical records and cannot be removed.
        const message =
          err instanceof BankApiError && err.code === "ACCOUNT_IN_USE"
            ? `${removingAccount.bankName} ${removingAccount.maskedAccountNumber} cannot be removed: it is referenced by transaction or historical records (commitments, salary or transactions).`
            : err instanceof Error
              ? err.message
              : "Remove failed. Try again.";
        setRemovingAccount(null);
        setActionError(message);
      })
      .finally(() => {
        setRemoveSubmitting(false);
      });
  };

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
          {loadState === "error" ? (
            <div
              role="alert"
              className="flex flex-col gap-3 rounded-xl border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3.5 sm:flex-row sm:items-center sm:justify-between"
            >
              <div>
                <p className="text-sm font-semibold text-[#CD3D64]">
                  Could not load your bank accounts
                </p>
                <p className="mt-0.5 text-xs text-[#425466]">
                  {error ?? "The CommitWise backend is unreachable."}
                </p>
              </div>
              <button
                type="button"
                onClick={() => void reload()}
                className="inline-flex min-h-[34px] shrink-0 items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
              >
                Try again
              </button>
            </div>
          ) : (
            <>
              <BalanceSummary
                total={totalBalance}
                connectedCount={connectedCount}
                accountsWithBalance={connectedAccounts.length}
                loading={loadState === "loading"}
              />

              <ConnectionStats
                connected={connectedCount}
                accounts={accounts.length}
                accountsWithBalance={connectedAccounts.length}
              />
            </>
          )}
        </div>

        <section
          aria-labelledby="accounts-heading"
          className="mt-6 rounded-xl border border-line bg-white"
        >
          <div className="flex items-center justify-between border-b border-line px-4 py-4 sm:px-5">
            <h2 id="accounts-heading" className="text-sm font-semibold text-navy">
              Connected accounts
            </h2>
            {loadState === "loaded" && accounts.length > 1 && (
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
            )}
          </div>

          {loadState === "loading" ? (
            <p
              role="status"
              className="px-4 py-8 text-center text-sm text-muted sm:px-5"
            >
              Loading your accounts from the CommitWise backend…
            </p>
          ) : accounts.length === 0 ? (
            <div className="flex flex-col items-center px-4 py-10 text-center sm:px-5">
              <p className="text-sm font-medium text-navy">
                No accounts connected
              </p>
              <p className="mt-1 max-w-sm text-xs leading-5 text-muted">
                Connect your first bank account to start tracking balances
                and commitments. You can connect multiple accounts from the
                same bank.
              </p>
              <Button
                variant="primary"
                className="mt-4"
                onClick={() => setConnectOpen(true)}
                icon={<PlusIcon size={14} />}
              >
                Connect your first account
              </Button>
            </div>
          ) : (
            <ul className="divide-y divide-line">
              {sortedAccounts.map((account) => (
                <BankAccountRow
                  key={account.id}
                  account={account}
                  mutating={isMutating(account.id)}
                  onDisconnect={handleDisconnect}
                  onReconnect={handleReconnect}
                  onRemove={(id) => {
                    const victim = accounts.find((a) => a.id === id) ?? null;
                    setRemovingAccount(victim);
                  }}
                />
              ))}
            </ul>
          )}
        </section>

        <div
          role="status"
          className="mt-6 flex items-start gap-3 rounded-xl border border-line bg-white px-4 py-3.5"
        >
          <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-indigo/10 text-indigo-pressed">
            <InfoIcon size={13} />
          </span>
          <p className="text-xs leading-5 text-muted">
            Demo integrations: these account connections are simulated for
            the hackathon prototype. No real bank APIs are connected, no
            bank login is involved, and balances are manually entered demo
            data — not verified by a bank.
          </p>
        </div>

        <div aria-live="polite" role="status">
          {actionNotice && (
            <p className="mt-4 rounded-lg border border-[#0E9F6E]/30 bg-[#0E9F6E]/5 px-4 py-3 text-sm text-[#0B7A57]">
              {actionNotice}
            </p>
          )}
        </div>
        {actionError && (
          <p
            role="alert"
            className="mt-4 rounded-lg border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3 text-sm text-[#CD3D64]"
          >
            {actionError}
          </p>
        )}
      </main>

      <BottomNav active="accounts" />

      <ConnectBankModal
        key={connectOpen ? "connect-open" : "connect-closed"}
        open={connectOpen}
        onClose={() => setConnectOpen(false)}
        onConnect={connect}
        onConnected={handleConnectSuccess}
      />

      <AccountDetailsModal
        account={detailsAccount}
        onClose={() => setDetailsAccountId(null)}
      />

      <RemoveAccountDialog
        account={removingAccount}
        submitting={removeSubmitting}
        onConfirm={handleRemoveConfirmed}
        onCancel={() => setRemovingAccount(null)}
      />
    </div>
  );
}

// Explicit confirmation for the destructive Remove action.
function RemoveAccountDialog({
  account,
  submitting,
  onConfirm,
  onCancel,
}: {
  account: ApiBankAccount | null;
  submitting: boolean;
  onConfirm: () => void;
  onCancel: () => void;
}) {
  return (
    <Modal
      open={!!account}
      onClose={submitting ? () => {} : onCancel}
      title="Remove account"
    >
      {account && (
        <div className="p-5 sm:p-6">
          <h2 className="text-lg font-semibold text-navy">Remove account?</h2>
          <p className="mt-2 text-sm leading-6 text-[#425466]">
            This permanently removes {account.bankName}{" "}
            {account.maskedAccountNumber} from CommitWise. Accounts with
            transaction history cannot be removed.
          </p>
          <div className="mt-5 flex justify-end gap-2">
            <Button variant="secondary" onClick={onCancel} disabled={submitting}>
              Cancel
            </Button>
            <Button variant="danger" onClick={onConfirm} disabled={submitting}>
              {submitting ? "Removing…" : "Remove"}
            </Button>
          </div>
        </div>
      )}
    </Modal>
  );
}
