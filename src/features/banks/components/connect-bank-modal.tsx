"use client";

import { useState, type FormEvent } from "react";
import { listCatalogueBanks } from "../data/bank-catalogue";
import type { CatalogueBank } from "../data/bank-catalogue";
import { Modal } from "@/components/modal";
import { Button } from "@/components/button";
import { BankLogo } from "@/components/bank-logo";
import { BankApiError, type ConnectBankAccountRequest, type BankAccount } from "../lib/api";
import type { UseBanksResult } from "../lib/use-banks";

type Step = "select" | "details";

const ACCOUNT_TYPES = ["Savings Account", "Current Account"] as const;

// The two-step connect flow: bank selection (catalogue-driven, no
// hiding — multiple accounts per bank are allowed; the backend's
// duplicate detection is authoritative), then the account details form.
// This is a MOCK connection: the opening balance is manually entered
// demo data, not bank-verified, and no real bank authentication or
// synchronization exists. The full account number lives only in the
// form state and the POST request — it is cleared after submission and
// never logged or persisted client-side.
export function ConnectBankModal({
  open,
  onClose,
  onConnect,
  onConnected,
}: {
  open: boolean;
  onClose: () => void;
  onConnect: UseBanksResult["connect"];
  /** Invoked once after a successful connection (parent closes). */
  onConnected?: (account: BankAccount) => void;
}) {
  const [step, setStep] = useState<Step>("select");
  const [selectedBank, setSelectedBank] = useState<CatalogueBank | null>(null);
  const [holder, setHolder] = useState("");
  const [accountNumber, setAccountNumber] = useState("");
  const [accountType, setAccountType] = useState<(typeof ACCOUNT_TYPES)[number]>(
    "Savings Account"
  );
  const [openingBalance, setOpeningBalance] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const close = () => {
    // Never close mid-submission: the POST may still be in flight.
    if (submitting) return;
    onClose();
  };

  const validate = (): string | null => {
    if (!holder.trim()) return "Enter the account holder's name.";
    const normalized = accountNumber.replace(/[\s-]/g, "");
    if (!normalized) return "Enter the account number.";
    if (normalized.length < 6 || normalized.length > 20) {
      return "The account number must be 6–20 letters or digits.";
    }
    if (!/^[A-Za-z0-9]+$/.test(normalized)) {
      return "The account number may contain only letters, digits, spaces and hyphens.";
    }
    const balance = Number(openingBalance);
    if (openingBalance.trim() === "" || !Number.isFinite(balance) || balance < 0) {
      return "Enter a valid non-negative opening balance.";
    }
    return null;
  };

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    if (submitting || !selectedBank) return;
    const validation = validate();
    if (validation) {
      setError(validation);
      return;
    }
    setError(null);
    setSubmitting(true);
    const request: ConnectBankAccountRequest = {
      bankName: selectedBank.name,
      accountHolderName: holder.trim(),
      accountNumber: accountNumber.trim(),
      accountType,
      openingBalance: Number(openingBalance),
    };
    onConnect(request)
      .then((outcome) => {
        // Success: the account number is cleared immediately; the store
        // refreshed the list (or recorded the refresh failure in its
        // error state), so the parent closes the modal.
        setAccountNumber("");
        onConnected?.(outcome.result);
      })
      .catch((err: unknown) => {
        if (err instanceof BankApiError) {
          setError(errorMessageFor(err));
        } else if (err instanceof Error) {
          setError(err.message);
        } else {
          setError("The account could not be connected. Try again.");
        }
        // Keep the other inputs so the user can correct them, but never
        // keep the full account number longer than needed.
        setAccountNumber("");
      })
      .finally(() => {
        setSubmitting(false);
      });
  };

  return (
    <Modal
      open={open}
      onClose={close}
      title={step === "select" ? "Connect a bank" : `Connect ${selectedBank?.name ?? "account"}`}
    >
      {step === "select" && (
        <div className="p-5 sm:p-6">
          <h2 className="text-lg font-semibold text-navy">Connect a bank</h2>
          <p className="mt-1 text-sm text-muted">
            Choose a bank to link to CommitWise. You can connect more than
            one account from the same bank.
          </p>
          <ul className="mt-4 max-h-72 divide-y divide-line overflow-y-auto rounded-md border border-line">
            {listCatalogueBanks().map((bank) => (
              <li key={bank.id}>
                <button
                  type="button"
                  onClick={() => {
                    setSelectedBank(bank);
                    setStep("details");
                  }}
                  className="flex w-full items-center gap-4 px-4 py-3 text-left transition-colors hover:bg-faint focus-visible:bg-faint focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-indigo"
                >
                  <BankLogo bank={bank} />
                  <span className="flex-1 text-sm font-medium text-navy">
                    {bank.name}
                  </span>
                  <span className="text-xs font-medium text-indigo">Select</span>
                </button>
              </li>
            ))}
          </ul>
          <div className="mt-5 flex justify-end gap-2">
            <Button variant="secondary" onClick={close}>
              Cancel
            </Button>
          </div>
        </div>
      )}

      {step === "details" && selectedBank && (
        <div className="p-5 sm:p-6">
          <div className="flex items-center gap-3">
            <BankLogo bank={selectedBank} />
            <div>
              <h2 className="text-lg font-semibold text-navy">
                {selectedBank.name}
              </h2>
              <p className="text-xs text-muted">
                Demo connection — no real bank login is involved.
              </p>
            </div>
          </div>

          <form onSubmit={handleSubmit} className="mt-4">
            <div className="grid grid-cols-1 gap-3">
              <div>
                <label
                  htmlFor="account-holder"
                  className="block text-xs font-medium text-[#425466]"
                >
                  Account holder name
                </label>
                <input
                  id="account-holder"
                  type="text"
                  autoComplete="off"
                  value={holder}
                  onChange={(event) => setHolder(event.target.value)}
                  placeholder="e.g. Aisyah Rahman"
                  className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
                />
              </div>
              <div>
                <label
                  htmlFor="account-number"
                  className="block text-xs font-medium text-[#425466]"
                >
                  Account number
                </label>
                <input
                  id="account-number"
                  type="text"
                  inputMode="text"
                  autoComplete="off"
                  value={accountNumber}
                  onChange={(event) => setAccountNumber(event.target.value)}
                  placeholder="6–20 letters or digits"
                  className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
                />
                <p className="mt-1 text-[11px] text-muted">
                  Stored masked ({selectedBank.shortName} will show only the
                  last four characters). We never display it in full after
                  you connect.
                </p>
              </div>
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div>
                  <label
                    htmlFor="account-type"
                    className="block text-xs font-medium text-[#425466]"
                  >
                    Account type
                  </label>
                  <select
                    id="account-type"
                    value={accountType}
                    onChange={(event) =>
                      setAccountType(event.target.value as (typeof ACCOUNT_TYPES)[number])
                    }
                    className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3 text-sm text-navy focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
                  >
                    {ACCOUNT_TYPES.map((type) => (
                      <option key={type} value={type}>
                        {type}
                      </option>
                    ))}
                  </select>
                </div>
                <div>
                  <label
                    htmlFor="opening-balance"
                    className="block text-xs font-medium text-[#425466]"
                  >
                    Opening balance (RM)
                  </label>
                  <input
                    id="opening-balance"
                    type="number"
                    inputMode="decimal"
                    min="0"
                    step="0.01"
                    value={openingBalance}
                    onChange={(event) => setOpeningBalance(event.target.value)}
                    placeholder="e.g. 500"
                    className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm tabular-nums text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
                  />
                  <p className="mt-1 text-[11px] text-muted">
                    Manually entered demo data — not verified by a real bank.
                  </p>
                </div>
              </div>
            </div>

            {error && (
              <p role="alert" className="mt-2 text-xs font-medium text-[#CD3D64]">
                {error}
              </p>
            )}

            <div className="mt-5 flex justify-end gap-2">
              <Button
                variant="secondary"
                onClick={() => {
                  if (submitting) return;
                  setStep("select");
                  setError(null);
                }}
              >
                Back
              </Button>
              <Button variant="primary" disabled={submitting} type="submit">
                {submitting ? "Connecting…" : "Connect account"}
              </Button>
            </div>
          </form>
        </div>
      )}
    </Modal>
  );
}

/** Maps backend error codes to actionable messages; never includes the
 *  account number (the backend messages never contain it either). */
function errorMessageFor(err: BankApiError): string {
  switch (err.code) {
    case "DUPLICATE_ACCOUNT":
    case "POSSIBLE_DUPLICATE_ACCOUNT":
      return `You already have an account like this at ${err.message.toLowerCase().includes("exact") ? "this bank" : "this bank"}. ${err.message}`;
    case "INVALID_DATA":
      return err.message;
    case "NETWORK_ERROR":
      return "Could not reach the CommitWise backend. Check that it is running, then try again.";
    default:
      return err.message;
  }
}
