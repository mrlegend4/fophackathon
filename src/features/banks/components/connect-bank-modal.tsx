"use client";

import { useEffect, useState } from "react";
import { BANK_DEFINITIONS } from "../data/mock-banks";
import { Modal } from "@/components/modal";
import { Button } from "@/components/button";
import { BankLogo } from "@/components/bank-logo";

type Step = "select" | "authorising" | "success";

interface ConnectBankModalProps {
  open: boolean;
  onClose: () => void;
  onConnected: (bankId: string) => void;
  connectedBankIds: string[];
}

export function ConnectBankModal({
  open,
  onClose,
  onConnected,
  connectedBankIds,
}: ConnectBankModalProps) {
  const [step, setStep] = useState<Step>("select");
  const [selectedBankId, setSelectedBankId] = useState<string | null>(null);

  useEffect(() => {
    if (step !== "authorising" || !selectedBankId) return;
    const timer = setTimeout(() => {
      setStep("success");
      onConnected(selectedBankId);
    }, 1600);
    return () => clearTimeout(timer);
  }, [step, selectedBankId, onConnected]);

  const selectedBank = BANK_DEFINITIONS.find(
    (bank) => bank.id === selectedBankId
  );

  const close = () => {
    setStep("select");
    setSelectedBankId(null);
    onClose();
  };

  return (
    <Modal open={open} onClose={step === "select" ? close : () => {}} title="Connect a bank">
      {step === "select" && (
        <div className="p-5 sm:p-6">
          <h2 className="text-lg font-semibold text-navy">Connect a bank</h2>
          <p className="mt-1 text-sm text-muted">
            Choose a bank to link to CommitWise. You will authorise the
            connection on the next screen.
          </p>
          <ul className="mt-4 divide-y divide-line rounded-md border border-line">
            {BANK_DEFINITIONS.map((bank) => {
              const isAlreadyConnected = connectedBankIds.includes(bank.id);
              return (
                <li key={bank.id}>
                  <button
                    type="button"
                    disabled={isAlreadyConnected}
                    onClick={() => setSelectedBankId(bank.id)}
                    className={`flex w-full items-center gap-4 px-4 py-3 text-left transition-colors ${
                      isAlreadyConnected
                        ? "cursor-not-allowed opacity-60"
                        : "hover:bg-faint focus-visible:bg-faint focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-indigo"
                    }`}
                    aria-disabled={isAlreadyConnected}
                  >
                    <BankLogo bank={bank} />
                    <span className="flex-1 text-sm font-medium text-navy">
                      {bank.name}
                    </span>
                    {isAlreadyConnected ? (
                      <span className="text-xs text-muted">Connected</span>
                    ) : (
                      <span className="text-xs font-medium text-indigo">
                        Select
                      </span>
                    )}
                  </button>
                </li>
              );
            })}
          </ul>
          <div className="mt-5 flex justify-end gap-2">
            <Button variant="secondary" onClick={close}>
              Cancel
            </Button>
            <Button
              variant="primary"
              disabled={!selectedBankId}
              onClick={() => setStep("authorising")}
            >
              Continue
            </Button>
          </div>
        </div>
      )}

      {step === "authorising" && selectedBank && (
        <div className="p-5 sm:p-6">
          <h2 className="text-lg font-semibold text-navy">
            Authorising {selectedBank.name}
          </h2>
          <p className="mt-1 text-sm text-muted">
            Complete the authorisation in the simulated {selectedBank.name}
            session. This is a demo flow; no real login happens.
          </p>
          <div
            role="status"
            aria-live="polite"
            className="mt-6 flex items-center gap-3 rounded-md border border-line bg-faint px-4 py-3"
          >
            <span
              aria-hidden="true"
              className="h-4 w-4 animate-spin rounded-full border-2 border-line-strong border-t-indigo"
            />
            <span className="text-sm text-muted">
              Waiting for {selectedBank.name} authorisation…
            </span>
          </div>
        </div>
      )}

      {step === "success" && selectedBank && (
        <div className="p-5 sm:p-6">
          <div className="flex items-start gap-3">
            <span
              aria-hidden="true"
              className="mt-0.5 flex h-6 w-6 items-center justify-center rounded-full bg-[#1DB954]/15 text-sm font-bold text-[#0E6E3C]"
            >
              ✓
            </span>
            <div>
              <h2 className="text-lg font-semibold text-navy">
                {selectedBank.name} connected
              </h2>
              <p className="mt-1 text-sm text-muted">
                Your account is now linked to CommitWise. Transactions will
                sync automatically.
              </p>
            </div>
          </div>
          <div className="mt-5 flex justify-end">
            <Button variant="primary" onClick={close}>
              Done
            </Button>
          </div>
        </div>
      )}
    </Modal>
  );
}
