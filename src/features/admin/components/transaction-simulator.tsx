"use client";

import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { formatRm } from "@/lib/format";
import {
  listSimulatorTransactions,
  listSimulatorAccounts,
  createSimulatorTransaction,
  AdminApiError,
  type SimulatedAccount,
  type SimulatorTransaction,
} from "../lib/admin-api";

// The Transaction Simulator: INCOME / EXPENSE / TRANSFER creation for
// the Simulator User, plus the recent-transaction history. The backend
// owns every write (balance updates, the two transfer legs under one
// transferRef); success shows only after backend confirmation and
// nothing is ever optimistically mutated. Transfers display as ONE
// grouped entry — the legs are paired by transferRef from the API,
// never by guessing merchant/amount/date.

const SIMULATOR_EVENT = "commitwise:simulator-transactions-updated";
const ACCOUNTS_EVENT = "commitwise:bank-accounts-updated";

type TxType = "INCOME" | "EXPENSE" | "TRANSFER";

const TX_TYPES: { id: TxType; label: string }[] = [
  { id: "INCOME", label: "Income" },
  { id: "EXPENSE", label: "Expense" },
  { id: "TRANSFER", label: "Transfer" },
];

const INCOME_CATEGORIES = ["Salary", "Freelance", "Rental", "Refund", "Income"];
const EXPENSE_CATEGORIES = [
  "Shopping",
  "Utilities",
  "Entertainment",
  "Transport",
  "Food",
  "Subscriptions",
  "Loans",
  "BNPL",
];

const todayIso = () => new Date().toISOString().slice(0, 10);

function formatDate(iso: string): string {
  const [y, m, d] = iso.split("-").map(Number);
  return new Intl.DateTimeFormat("en-MY", {
    day: "numeric",
    month: "short",
    year: "numeric",
  }).format(new Date(y, m - 1, d));
}

export function TransactionSimulator({
  adminKey,
  onAccountsChanged,
}: {
  adminKey: string;
  /** Fired after a successful mutation so the status counts and the
   *  Bank Simulator's list refresh too. */
  onAccountsChanged: () => void;
}) {
  const [txType, setTxType] = useState<TxType>("INCOME");

  // Bumped after each successful transaction so the account balances in
  // the selectors refresh.
  const [listVersion, setListVersion] = useState(0);

  // Account list (own fetch — the same admin accounts endpoint the Bank
  // Simulator uses; balances refresh after each transaction).
  const [accounts, setAccounts] = useState<SimulatedAccount[]>([]);
  useEffect(() => {
    let active = true;
    listSimulatorAccounts(adminKey)
      .then((result) => {
        if (active) setAccounts(result);
      })
      .catch(() => {
        // The form's account selectors simply stay empty; the Bank
        // Simulator section shows the full error/retry state.
      });
    return () => {
      active = false;
    };
  }, [adminKey, listVersion]);

  // Bank Simulator mutations (account created/disconnected/reconnected
  // through the sibling section) change the selectable accounts: listen
  // for the accounts-updated announcement and refetch the list.
  useEffect(() => {
    const handler = () => {
      setListVersion((v) => v + 1);
    };
    window.addEventListener(ACCOUNTS_EVENT, handler);
    return () => window.removeEventListener(ACCOUNTS_EVENT, handler);
  }, []);

  // Shared form state.
  const [accountId, setAccountId] = useState<number | null>(null);
  const [destinationAccountId, setDestinationAccountId] = useState<number | null>(null);
  const [merchant, setMerchant] = useState("");
  const [category, setCategory] = useState(INCOME_CATEGORIES[0]);
  const [amount, setAmount] = useState("");
  const [date, setDate] = useState(todayIso());
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  // History list.
  const [history, setHistory] = useState<SimulatorTransaction[]>([]);
  const [listState, setListState] = useState<"loading" | "loaded" | "error">("loading");
  const [listError, setListError] = useState<string | null>(null);
  const [expandedRef, setExpandedRef] = useState<string | null>(null);

  const connectedAccounts = accounts.filter((a) => a.connected);

  // Monotonic load sequence: only the NEWEST request may write state. A
  // slow older response landing after a newer one is dropped instead of
  // overwriting the fresher list — rapid consecutive creations each
  // trigger a refresh, so overlapping responses are normal here.
  const historySeq = useRef(0);

  const loadHistory = useCallback((key: string) => {
    const seq = ++historySeq.current;
    return listSimulatorTransactions(key)
      .then((result) => {
        if (seq !== historySeq.current) return; // stale response: superseded
        setHistory(result);
        setListState("loaded");
      })
      .catch((err: unknown) => {
        if (seq !== historySeq.current) return; // stale failure: superseded
        setListState("error");
        setListError(
          err instanceof Error ? err.message : "Could not load simulator transactions."
        );
      });
  }, []);

  useEffect(() => {
    const promise = loadHistory(adminKey);
    return () => {
      void promise;
    };
  }, [adminKey, loadHistory]);

  /** Announce a successful simulator write to the normal app. In
   *  Simulator Mode the stores refetch (balances, transactions, money,
   *  DSS); in Demo Mode they ignore it — demo data stays untouched. */
  const announceToNormalApp = () => {
    if (typeof window === "undefined") return;
    window.dispatchEvent(new Event(SIMULATOR_EVENT));
    window.dispatchEvent(new Event(ACCOUNTS_EVENT));
  };

  const refreshAll = () => {
    setListState("loading");
    void loadHistory(adminKey);
    setListVersion((v) => v + 1); // refresh account balances in selectors
    onAccountsChanged(); // status + bank simulator list refresh
    announceToNormalApp();
  };

  const validate = (): string | null => {
    if (txType !== "TRANSFER" && merchant.trim() === "") {
      return txType === "INCOME"
        ? "Enter the income source."
        : "Enter the merchant.";
    }
    const parsed = Number(amount);
    if (!Number.isFinite(parsed) || parsed <= 0) {
      return "Amount must be greater than zero.";
    }
    if (!date || !/^\d{4}-\d{2}-\d{2}$/.test(date)) {
      return "Enter a valid transaction date.";
    }
    if (accountId === null || accountId <= 0) {
      return txType === "TRANSFER" ? "Select the source account." : "Select the account.";
    }
    if (txType === "TRANSFER") {
      if (destinationAccountId === null || destinationAccountId <= 0) {
        return "Select the destination account.";
      }
      if (destinationAccountId === accountId) {
        return "Source and destination accounts must differ.";
      }
    }
    return null;
  };

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    if (submitting) return; // duplicate submission prevention
    const problem = validate();
    if (problem) {
      setFormError(problem);
      setNotice(null);
      return;
    }
    setSubmitting(true);
    setFormError(null);
    setNotice(null);
    createSimulatorTransaction(adminKey, {
      type: txType,
      accountId: accountId as number,
      destinationAccountId: txType === "TRANSFER" ? destinationAccountId ?? undefined : undefined,
      merchant: txType === "TRANSFER" ? undefined : merchant.trim(),
      category: txType === "TRANSFER" ? undefined : category,
      amount: Number(amount),
      transactionDate: date,
    })
      .then((result) => {
        // Success only after backend confirmation.
        setAmount("");
        if ("outgoing" in result && "incoming" in result) {
          setNotice(
            `Transfer of ${formatRm(result.outgoing.amount)} completed — both accounts updated.`
          );
        } else {
          setNotice(
            `${txType === "INCOME" ? "Income" : "Expense"} of ${formatRm(result.amount)} recorded — balance is now ${formatRm(result.resultingBalance)}.`
          );
        }
        refreshAll();
      })
      .catch((err: unknown) => {
        if (err instanceof AdminApiError) {
          if (err.status === 401) {
            setFormError("The admin key is no longer valid. Lock and unlock again.");
            return;
          }
          // Backend validation / insufficient funds / conflict: show the
          // backend's own message; no partial success anywhere.
          setFormError(err.message);
        } else {
          setFormError("Could not reach the CommitWise backend. Try again.");
        }
      })
      .finally(() => setSubmitting(false));
  };

  // Group transfer legs by transferRef for the history display.
  type Row =
    | { kind: "single"; tx: SimulatorTransaction }
    | { kind: "transfer"; outgoing: SimulatorTransaction; incoming: SimulatorTransaction; ref: string };

  const rows: Row[] = [];
  const seenRefs = new Set<string>();
  for (const tx of history) {
    if (tx.transferRef !== null) {
      if (seenRefs.has(tx.transferRef)) continue;
      seenRefs.add(tx.transferRef);
      const outgoing = history.find(
        (t) => t.transferRef === tx.transferRef && t.merchant === "Transfer out"
      );
      const incoming = history.find(
        (t) => t.transferRef === tx.transferRef && t.merchant === "Transfer in"
      );
      if (outgoing && incoming) {
        rows.push({ kind: "transfer", outgoing, incoming, ref: tx.transferRef });
        continue;
      }
    }
    rows.push({ kind: "single", tx });
  }

  const selectedAccount = accounts.find((a) => a.id === accountId);
  const insufficientBalance =
    txType !== "INCOME" &&
    selectedAccount !== undefined &&
    amount !== "" &&
    Number.isFinite(Number(amount)) &&
    selectedAccount.availableBalance < Number(amount);

  return (
    <section
      aria-labelledby="tx-sim-heading"
      className="mt-4 rounded-xl border border-line bg-white p-5"
    >
      <h2 id="tx-sim-heading" className="text-sm font-semibold text-navy">
        Transaction Simulator
      </h2>
      <p className="mt-0.5 text-xs text-muted">
        Create simulated income, expenses and transfers for the Simulator
        User. Balances update through the Java backend; transfers move
        money between two simulator accounts.
      </p>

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

      {/* Type selector */}
      <div
        role="tablist"
        aria-label="Transaction type"
        className="mt-4 grid grid-cols-3 rounded-lg border border-line bg-faint p-1"
      >
        {TX_TYPES.map(({ id, label }) => {
          const isActive = txType === id;
          return (
            <button
              key={id}
              type="button"
              role="tab"
              aria-selected={isActive}
              onClick={() => {
                setTxType(id);
                setFormError(null);
                setNotice(null);
                if (id === "INCOME") setCategory(INCOME_CATEGORIES[0]);
                if (id === "EXPENSE") setCategory(EXPENSE_CATEGORIES[0]);
              }}
              className={`inline-flex min-h-[32px] items-center justify-center rounded-md text-xs font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo ${
                isActive
                  ? "bg-white text-navy shadow-sm"
                  : "text-muted hover:text-navy"
              }`}
            >
              {label}
            </button>
          );
        })}
      </div>

      {/* Form */}
      <form onSubmit={handleSubmit} className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2">
        {txType === "TRANSFER" ? (
          <>
            <div>
              <label htmlFor="tx-from" className="block text-xs font-medium text-[#425466]">
                From account
              </label>
              <AccountSelect
                id="tx-from"
                accounts={connectedAccounts}
                value={accountId}
                onChange={setAccountId}
              />
            </div>
            <div>
              <label htmlFor="tx-to" className="block text-xs font-medium text-[#425466]">
                To account
              </label>
              <AccountSelect
                id="tx-to"
                accounts={connectedAccounts}
                value={destinationAccountId}
                onChange={setDestinationAccountId}
                excludeId={accountId}
              />
            </div>
          </>
        ) : (
          <>
            <div>
              <label htmlFor="tx-account" className="block text-xs font-medium text-[#425466]">
                Bank account
              </label>
              <AccountSelect
                id="tx-account"
                accounts={connectedAccounts}
                value={accountId}
                onChange={setAccountId}
              />
            </div>
            <div>
              <label htmlFor="tx-merchant" className="block text-xs font-medium text-[#425466]">
                {txType === "INCOME" ? "Source" : "Merchant"}
              </label>
              <input
                id="tx-merchant"
                type="text"
                autoComplete="off"
                value={merchant}
                onChange={(event) => setMerchant(event.target.value)}
                placeholder={txType === "INCOME" ? "e.g. Salary Credit" : "e.g. Shopee"}
                className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
              />
            </div>
            <div>
              <label htmlFor="tx-category" className="block text-xs font-medium text-[#425466]">
                Category
              </label>
              <select
                id="tx-category"
                value={category}
                onChange={(event) => setCategory(event.target.value)}
                className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3 text-sm text-navy focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
              >
                {(txType === "INCOME" ? INCOME_CATEGORIES : EXPENSE_CATEGORIES).map((c) => (
                  <option key={c} value={c}>
                    {c}
                  </option>
                ))}
              </select>
            </div>
          </>
        )}
        <div>
          <label htmlFor="tx-amount" className="block text-xs font-medium text-[#425466]">
            Amount (RM)
          </label>
          <input
            id="tx-amount"
            type="number"
            inputMode="decimal"
            min="0.01"
            step="0.01"
            value={amount}
            onChange={(event) => setAmount(event.target.value)}
            placeholder="e.g. 500"
            className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm tabular-nums text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
          />
          {insufficientBalance && selectedAccount && (
            <p className="mt-1 text-[12px] font-medium text-[#92400E]">
              Balance of {selectedAccount.maskedAccountNumber} is{" "}
              {formatRm(selectedAccount.availableBalance)} — the backend will
              reject amounts above it.
            </p>
          )}
        </div>
        <div>
          <label htmlFor="tx-date" className="block text-xs font-medium text-[#425466]">
            Transaction date
          </label>
          <input
            id="tx-date"
            type="date"
            value={date}
            onChange={(event) => setDate(event.target.value)}
            className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm text-navy focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
          />
        </div>
        <div className="sm:col-span-2">
          <button
            type="submit"
            disabled={submitting}
            className="inline-flex min-h-[40px] items-center rounded-lg border border-transparent bg-indigo px-4 text-sm font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:bg-indigo/50"
          >
            {submitting
              ? "Creating…"
              : txType === "TRANSFER"
                ? "Create transfer"
                : `Create ${txType === "INCOME" ? "income" : "expense"}`}
          </button>
        </div>
      </form>

      {/* History */}
      <div className="mt-6 border-t border-line pt-5">
        <h3 className="text-sm font-semibold text-navy">Recent simulator transactions</h3>
        {listState === "loading" ? (
          <p role="status" className="mt-3 text-sm text-muted">
            Loading simulator transactions…
          </p>
        ) : listState === "error" ? (
          <div className="mt-3 flex flex-col gap-3 rounded-lg border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
            <p className="text-sm text-[#CD3D64]">{listError}</p>
            <button
              type="button"
              onClick={() => {
                setListState("loading");
                setListError(null);
                void loadHistory(adminKey);
              }}
              className="inline-flex min-h-[34px] shrink-0 items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
            >
              Try again
            </button>
          </div>
        ) : history.length === 0 ? (
          <p className="mt-3 rounded-lg bg-faint px-4 py-5 text-center text-sm text-muted">
            No simulator transactions yet — create one above.
          </p>
        ) : (
          <ul className="mt-3 divide-y divide-line rounded-lg border border-line">
            {rows.map((row) =>
              row.kind === "transfer" ? (
                <li key={row.ref} className="px-4 py-3.5">
                  <div className="flex items-center gap-3.5">
                    <span
                      aria-hidden="true"
                      className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-faint text-[12px] font-bold text-muted"
                    >
                      ⇄
                    </span>
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-sm font-medium text-navy">
                        Transfer · {row.outgoing.bankName}{" "}
                        {row.outgoing.maskedAccountNumber} → {row.incoming.bankName}{" "}
                        {row.incoming.maskedAccountNumber}
                      </p>
                      <p className="mt-0.5 truncate text-xs text-muted">
                        {formatDate(row.outgoing.transactionDate)} · Ref{" "}
                        {row.ref.slice(0, 12)}…
                      </p>
                    </div>
                    <div className="shrink-0 text-right">
                      <p className="text-sm font-semibold tabular-nums text-navy">
                        {formatRm(row.outgoing.amount)}
                      </p>
                      <button
                        type="button"
                        onClick={() =>
                          setExpandedRef(expandedRef === row.ref ? null : row.ref)
                        }
                        aria-expanded={expandedRef === row.ref}
                        className="mt-0.5 text-[12px] font-semibold text-indigo-pressed hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
                      >
                        {expandedRef === row.ref ? "Hide legs" : "Show legs"}
                      </button>
                    </div>
                  </div>
                  {expandedRef === row.ref && (
                    <div className="mt-2 rounded-lg bg-faint px-3.5 py-2.5 text-xs text-muted">
                      <p>
                        Outgoing leg: Transfer out · {row.outgoing.bankName}{" "}
                        {row.outgoing.maskedAccountNumber} ·{" "}
                        {formatRm(row.outgoing.amount)} (id {row.outgoing.id})
                      </p>
                      <p className="mt-1">
                        Incoming leg: Transfer in · {row.incoming.bankName}{" "}
                        {row.incoming.maskedAccountNumber} ·{" "}
                        {formatRm(row.incoming.amount)} (id {row.incoming.id})
                      </p>
                      <p className="mt-1">
                        Both legs share transferRef {row.ref} — transfers never
                        count as income or expenses.
                      </p>
                    </div>
                  )}
                </li>
              ) : (
                <li key={row.tx.id} className="flex items-center gap-3.5 px-4 py-3.5">
                  <span
                    aria-hidden="true"
                    className={`flex h-8 w-8 shrink-0 items-center justify-center rounded-lg text-[12px] font-bold ${
                      row.tx.type === "INCOME"
                        ? "bg-[#0E9F6E]/10 text-[#0B7A57]"
                        : "bg-[#CD3D64]/10 text-[#CD3D64]"
                    }`}
                  >
                    {row.tx.type === "INCOME" ? "+" : "−"}
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-medium text-navy">
                      {row.tx.merchant}
                    </p>
                    <p className="mt-0.5 truncate text-xs text-muted">
                      {row.tx.category} · {row.tx.bankName}{" "}
                      {row.tx.maskedAccountNumber} · {formatDate(row.tx.transactionDate)}
                    </p>
                  </div>
                  <p
                    className={`shrink-0 text-sm font-semibold tabular-nums ${
                      row.tx.type === "INCOME" ? "text-[#0B7A57]" : "text-navy"
                    }`}
                  >
                    {row.tx.type === "INCOME" ? "+" : ""}
                    {formatRm(row.tx.amount)}
                  </p>
                </li>
              )
            )}
          </ul>
        )}
      </div>
    </section>
  );
}

function AccountSelect({
  id,
  accounts,
  value,
  onChange,
  excludeId,
}: {
  id: string;
  accounts: SimulatedAccount[];
  value: number | null;
  onChange: (id: number) => void;
  excludeId?: number | null;
}) {
  // The excluded account is disabled rather than removed: a stale value
  // (e.g. source == destination mid-edit) stays visible and labelled,
  // and the client-side validation rejects the submit before any request.
  const options = accounts.map((a) => ({ ...a, disabled: a.id === excludeId }));
  return (
    <select
      id={id}
      value={value === null ? "" : String(value)}
      onChange={(event) => {
        const raw = event.target.value;
        onChange(raw === "" ? -1 : Number(raw));
      }}
      className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3 text-sm text-navy focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
    >
      <option value="" disabled>
        Select an account
      </option>
      {options.map((a) => (
        <option key={a.id} value={a.id} disabled={a.disabled}>
          {a.bankName} {a.maskedAccountNumber} — {formatRm(a.availableBalance)}
        </option>
      ))}
    </select>
  );
}
