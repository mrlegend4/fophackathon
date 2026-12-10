"use client";

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { formatRm } from "@/lib/format";
import {
  listSimulatorAccounts,
  createSimulatorAccount,
  disconnectSimulatorAccount,
  reconnectSimulatorAccount,
  AdminApiError,
  type SimulatedAccount,
} from "../lib/admin-api";
import { listCatalogueBanks, PROVIDER_TYPE_LABEL, type CatalogueBank } from "@/features/banks/data/bank-catalogue";
import { BankLogo } from "@/components/bank-logo";

// The Bank Simulator: the Admin panel's view of the Simulator User's
// accounts. Every record, balance and connection state comes from the
// real admin endpoints (masked numbers only — a full account number
// never appears after creation). Operations confirm through the backend
// before any success is shown; the account list refreshes from the
// backend's response after each mutation. The list represents the
// Simulator User regardless of the normal app's active mode.

const ACCOUNT_TYPES = ["Savings Account", "Current Account"] as const;
const EWALLET_TYPES = ["eWallet Account"] as const;
const DUITNOW_TYPES = ["DuitNow Account"] as const;
type SimulatorAccountType =
  | (typeof ACCOUNT_TYPES)[number]
  | (typeof EWALLET_TYPES)[number]
  | (typeof DUITNOW_TYPES)[number];

const BANKS: CatalogueBank[] = listCatalogueBanks();

/** Account-type options for the selected provider — mirrors the Connect
 *  modal's per-provider list. */
function accountTypesFor(provider: CatalogueBank): readonly SimulatorAccountType[] {
  if (provider.providerType === "ewallet") {
    return EWALLET_TYPES;
  }
  if (provider.providerType === "payment-network") {
    return DUITNOW_TYPES;
  }
  return ACCOUNT_TYPES;
}

function bankOf(name: string): CatalogueBank {
  return BANKS.find((b) => b.name === name) ?? BANKS[0];
}

type ListState = "loading" | "loaded" | "error";

export function BankSimulator({
  adminKey,
  onAccountsChanged,
}: {
  adminKey: string;
  /** Fired after a successful mutation so the status counts refresh. */
  onAccountsChanged: () => void;
}) {
  const [accounts, setAccounts] = useState<SimulatedAccount[]>([]);
  const [listState, setListState] = useState<ListState>("loading");
  const [listError, setListError] = useState<string | null>(null);
  const [authInvalid, setAuthInvalid] = useState(false);

  // Create form state.
  const [bankName, setBankName] = useState(BANKS[0].name);
  const [holder, setHolder] = useState("");
  const [accountNumber, setAccountNumber] = useState("");
  const [accountType, setAccountType] = useState<SimulatorAccountType>(
    ACCOUNT_TYPES[0]
  );
  const [openingBalance, setOpeningBalance] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  // Mutation state: the account id with an in-flight action.
  const [actingId, setActingId] = useState<number | null>(null);
  const [pendingDisconnect, setPendingDisconnect] = useState<SimulatedAccount | null>(null);
  const [disconnecting, setDisconnecting] = useState(false);

  const loadAccounts = useCallback(
    (key: string) => {
      // The loading state is set by the caller (or the effect) before the
      // request; this function only resolves the fetch and applies the
      // result asynchronously.
      return listSimulatorAccounts(key)
        .then((result) => {
          setAccounts(result);
          setListState("loaded");
          setAuthInvalid(false);
        })
        .catch((err: unknown) => {
          if (err instanceof AdminApiError && err.status === 401) {
            // The key stopped working: never keep showing stale data as
            // though the session were still authenticated.
            setAuthInvalid(true);
            setAccounts([]);
            setListState("error");
            setListError("The admin key is no longer valid. Lock and unlock again.");
            return;
          }
          setListState("error");
          setListError(
            err instanceof Error ? err.message : "Could not load simulator accounts."
          );
        });
    },
    []
  );

  useEffect(() => {
    const promise = loadAccounts(adminKey);
    return () => {
      // The effect cannot cancel the fetch; state updates after unmount
      // are harmless here (the panel is either still mounted or the whole
      // admin session re-unlocks fresh).
      void promise;
    };
  }, [adminKey, loadAccounts]);

  const refreshAll = () => {
    setListState("loading");
    setListError(null);
    void loadAccounts(adminKey);
    onAccountsChanged();
    // Announce the account change unconditionally: the normal app's
    // stores reload ONLY in Simulator Mode (their own listeners guard
    // the mode), and the Transaction Simulator refetches its selectable
    // accounts regardless — so a newly created account immediately
    // appears in its selectors.
    if (typeof window !== "undefined") {
      window.dispatchEvent(new Event("commitwise:bank-accounts-updated"));
    }
  };

  const handleCreate = (event: FormEvent) => {
    event.preventDefault();
    if (submitting) return;
    const trimmedHolder = holder.trim();
    const trimmedNumber = accountNumber.trim();
    const parsedBalance = Number(openingBalance);
    // Client-side pre-validation mirrors the backend's rules; the
    // backend remains authoritative (its 400/409 messages are shown).
    if (trimmedHolder === "") {
      setFormError("Enter the account holder name.");
      return;
    }
    if (trimmedNumber === "") {
      setFormError("Enter the account number.");
      return;
    }
    if (!Number.isFinite(parsedBalance) || parsedBalance < 0) {
      setFormError("Enter a valid non-negative opening balance.");
      return;
    }
    setSubmitting(true);
    setFormError(null);
    setNotice(null);
    createSimulatorAccount(adminKey, {
      bankName,
      accountHolderName: trimmedHolder,
      accountNumber: trimmedNumber,
      accountType,
      openingBalance: parsedBalance,
    })
      .then(() => {
        // Success only after backend confirmation. The account-number
        // field is cleared; only the masked number ever comes back.
        setAccountNumber("");
        setNotice(
          `${bankName} account created — ${bankOf(bankName).shortName} shows only the masked number.`
        );
        refreshAll();
      })
      .catch((err: unknown) => {
        if (err instanceof AdminApiError) {
          if (err.status === 401) {
            setAuthInvalid(true);
            setFormError("The admin key is no longer valid. Lock and unlock again.");
            return;
          }
          if (err.code === "DUPLICATE_ACCOUNT" || err.code === "POSSIBLE_DUPLICATE_ACCOUNT") {
            setFormError(`Duplicate account rejected: ${err.message}`);
          } else {
            setFormError(err.message);
          }
        } else {
          setFormError("Could not reach the CommitWise backend. Try again.");
        }
        setAccountNumber("");
      })
      .finally(() => setSubmitting(false));
  };

  const handleDisconnectConfirmed = () => {
    if (!pendingDisconnect || disconnecting) return;
    setDisconnecting(true);
    disconnectSimulatorAccount(adminKey, pendingDisconnect.id)
      .then(() => {
        setNotice(`${pendingDisconnect.bankName} ${pendingDisconnect.maskedAccountNumber} disconnected. Its history is preserved.`);
        setPendingDisconnect(null);
        refreshAll();
      })
      .catch((err: unknown) => {
        setPendingDisconnect(null);
        setFormError(
          err instanceof AdminApiError && err.status === 401
            ? "The admin key is no longer valid. Lock and unlock again."
            : err instanceof Error
              ? err.message
              : "Disconnect failed. Try again."
        );
      })
      .finally(() => setDisconnecting(false));
  };

  const handleReconnect = (account: SimulatedAccount) => {
    if (actingId !== null) return;
    setActingId(account.id);
    setNotice(null);
    setFormError(null);
    reconnectSimulatorAccount(adminKey, account.id)
      .then(() => {
        setNotice(`${account.bankName} ${account.maskedAccountNumber} reconnected (same Account ID ${account.id}).`);
        refreshAll();
      })
      .catch((err: unknown) => {
        setFormError(
          err instanceof AdminApiError && err.status === 401
            ? "The admin key is no longer valid. Lock and unlock again."
            : err instanceof Error
              ? err.message
              : "Reconnect failed. Try again."
        );
      })
      .finally(() => setActingId(null));
  };

  if (authInvalid) {
    return (
      <section
        aria-labelledby="bank-sim-heading"
        className="mt-4 rounded-xl border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3.5"
      >
        <h2 id="bank-sim-heading" className="text-sm font-semibold text-[#CD3D64]">
          Bank Simulator
        </h2>
        <p className="mt-1 text-xs text-[#425466]">
          The admin key is no longer valid. Lock the admin session and
          unlock again with a valid key.
        </p>
      </section>
    );
  }

  return (
    <section
      aria-labelledby="bank-sim-heading"
      className="mt-4 rounded-xl border border-line bg-white p-5"
    >
      <h2 id="bank-sim-heading" className="text-sm font-semibold text-navy">
        Bank Simulator
      </h2>
      <p className="mt-0.5 text-xs text-muted">
        Simulated bank accounts for the Simulator User. Multiple accounts
        from the same bank are supported; the opening balance is simulated
        demo data and has not been verified by a real bank.
      </p>

      {/* Notices + errors */}
      {notice && (
        <p
          role="status"
          className="mt-3 rounded-lg border border-[#0E9F6E]/30 bg-[#0E9F6E]/5 px-4 py-3 text-sm text-[#0B7A57]"
        >
          {notice}
        </p>
      )}
      {formError && (
        <p
          role="alert"
          className="mt-3 rounded-lg border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3 text-sm text-[#CD3D64]"
        >
          {formError}
        </p>
      )}

      {/* Account list */}
      {listState === "loading" ? (
        <p role="status" className="mt-4 text-sm text-muted">
          Loading simulator accounts…
        </p>
      ) : listState === "error" ? (
        <div className="mt-4 flex flex-col gap-3 rounded-lg border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
          <p className="text-sm text-[#CD3D64]">{listError}</p>
          <button
            type="button"
            onClick={() => {
              setListState("loading");
              setListError(null);
              void loadAccounts(adminKey);
            }}
            className="inline-flex min-h-[34px] shrink-0 items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
          >
            Try again
          </button>
        </div>
      ) : accounts.length === 0 ? (
        <p className="mt-4 rounded-lg bg-faint px-4 py-5 text-center text-sm text-muted">
          No simulator accounts yet — create the first one below.
        </p>
      ) : (
        <ul className="mt-4 divide-y divide-line rounded-lg border border-line">
          {accounts.map((account) => (
            <li
              key={account.id}
              className="flex items-center gap-3.5 px-4 py-3.5"
            >
              <BankLogo bank={bankOf(account.bankName)} />
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm font-medium text-navy">
                  {account.bankName} {account.maskedAccountNumber}
                </p>
                <p className="mt-0.5 truncate text-xs text-muted">
                  {account.accountHolderName} · {account.accountType} · ID{" "}
                  {account.id}
                </p>
              </div>
              <div className="shrink-0 text-right">
                <p className="text-sm font-semibold tabular-nums text-navy">
                  {formatRm(account.availableBalance)}
                </p>
                {account.connected ? (
                  <button
                    type="button"
                    disabled={actingId !== null}
                    onClick={() => setPendingDisconnect(account)}
                    className="mt-1 inline-flex min-h-[30px] items-center rounded-md border border-line-strong bg-white px-2.5 text-[12px] font-semibold text-muted transition-colors hover:border-[#CD3D64] hover:text-[#CD3D64] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:opacity-50"
                  >
                    Disconnect
                  </button>
                ) : (
                  <button
                    type="button"
                    disabled={actingId !== null}
                    onClick={() => handleReconnect(account)}
                    className="mt-1 inline-flex min-h-[30px] items-center rounded-md border border-indigo/40 bg-white px-2.5 text-[12px] font-semibold text-indigo-pressed transition-colors hover:bg-indigo/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:opacity-50"
                  >
                    {actingId === account.id ? "Reconnecting…" : "Reconnect"}
                  </button>
                )}
              </div>
            </li>
          ))}
        </ul>
      )}

      {/* Disconnect confirmation */}
      {pendingDisconnect && (
        <div
          role="dialog"
          aria-label="Confirm disconnect"
          className="mt-4 rounded-lg border border-[#D97706]/30 bg-[#D97706]/5 px-4 py-3.5"
        >
          <p className="text-sm font-semibold text-[#92400E]">
            Disconnect {pendingDisconnect.bankName}{" "}
            {pendingDisconnect.maskedAccountNumber}?
          </p>
          <p className="mt-1 text-xs leading-5 text-[#425466]">
            The account remains in the list with its history; its balance
            stops counting toward Safe to Spend. You can reconnect it later
            with the same Account ID.
          </p>
          <div className="mt-3 flex justify-end gap-2">
            <button
              type="button"
              disabled={disconnecting}
              onClick={() => setPendingDisconnect(null)}
              className="inline-flex min-h-[32px] items-center rounded-md border border-line-strong bg-white px-3 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={disconnecting}
              onClick={handleDisconnectConfirmed}
              className="inline-flex min-h-[32px] items-center rounded-md border border-transparent bg-[#CD3D64] px-3 text-xs font-semibold text-white transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#CD3D64] disabled:pointer-events-none disabled:opacity-50"
            >
              {disconnecting ? "Disconnecting…" : "Disconnect account"}
            </button>
          </div>
        </div>
      )}

      {/* Create form */}
      <form onSubmit={handleCreate} className="mt-5 border-t border-line pt-5">
        <h3 className="text-sm font-semibold text-navy">Create a simulated account</h3>
        <p className="mt-0.5 text-xs text-muted">
          Opening balance is simulated demo data and has not been verified
          by a real bank.
        </p>
        <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
          <div>
            <label
              htmlFor="sim-bank"
              className="block text-xs font-medium text-[#425466]"
            >
              Provider
            </label>
            <select
              id="sim-bank"
              value={bankName}
              onChange={(event) => {
                const next = event.target.value;
                setBankName(next);
                // Reset the account type to the new provider's default so
                // an e-wallet selection never keeps "Savings Account".
                setAccountType(accountTypesFor(bankOf(next))[0]);
              }}
              className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3 text-sm text-navy focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
            >
              {BANKS.map((bank) => (
                <option key={bank.id} value={bank.name}>
                  {bank.name} ({PROVIDER_TYPE_LABEL[bank.providerType ?? "bank"]})
                </option>
              ))}
            </select>
          </div>
          <div>
            <label
              htmlFor="sim-holder"
              className="block text-xs font-medium text-[#425466]"
            >
              Account holder name
            </label>
            <input
              id="sim-holder"
              type="text"
              autoComplete="off"
              value={holder}
              onChange={(event) => setHolder(event.target.value)}
              placeholder="e.g. Sim Holder"
              className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
            />
          </div>
          <div>
            <label
              htmlFor="sim-number"
              className="block text-xs font-medium text-[#425466]"
            >
              Account number
            </label>
            <input
              id="sim-number"
              type="text"
              inputMode="text"
              autoComplete="off"
              value={accountNumber}
              onChange={(event) => setAccountNumber(event.target.value)}
              placeholder="6–20 letters or digits"
              className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
            />
            <p className="mt-1 text-[12px] text-muted">
              Stored masked — only the last four characters are ever shown
              after creation.
            </p>
          </div>
          <div>
            <label
              htmlFor="sim-type"
              className="block text-xs font-medium text-[#425466]"
            >
              Account type
            </label>
            <select
              id="sim-type"
              value={accountType}
              onChange={(event) =>
                setAccountType(event.target.value as SimulatorAccountType)
              }
              className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3 text-sm text-navy focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
            >
              {accountTypesFor(bankOf(bankName)).map((type) => (
                <option key={type} value={type}>
                  {type}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label
              htmlFor="sim-balance"
              className="block text-xs font-medium text-[#425466]"
            >
              Opening balance (RM)
            </label>
            <input
              id="sim-balance"
              type="number"
              inputMode="decimal"
              min="0"
              step="0.01"
              value={openingBalance}
              onChange={(event) => setOpeningBalance(event.target.value)}
              placeholder="e.g. 500"
              className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm tabular-nums text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
            />
          </div>
        </div>
        <button
          type="submit"
          disabled={submitting}
          className="mt-4 inline-flex min-h-[40px] items-center rounded-lg border border-transparent bg-indigo px-4 text-sm font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:bg-indigo/50"
        >
          {submitting ? "Creating…" : "Create account"}
        </button>
      </form>
    </section>
  );
}
