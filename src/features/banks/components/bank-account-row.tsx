"use client";

import { useEffect, useRef, useState } from "react";
import type { BankAccount as ApiBankAccount } from "../lib/api";
import { bankFromCatalogue } from "../data/bank-catalogue";
import { formatRm } from "../lib/format";
import { BankLogo } from "@/components/bank-logo";
import { Button } from "@/components/button";
import { MoreDotsIcon } from "@/components/icons";
import { StatusBadge } from "./status-badge";

// One connected (or disconnected-but-retained) account card. All data
// comes from the backend: masked number, real connection status, real
// balance (or an honest "not set" state — never RM0). The account id is
// the backend's numeric id. Actions call the API through the store and
// only then refresh; failures leave the card unchanged.

interface BankAccountRowProps {
  account: ApiBankAccount;
  mutating: boolean;
  onDisconnect: (id: number) => void;
  onReconnect: (id: number) => void;
  onRemove: (id: number) => void;
}

export function BankAccountRow({
  account,
  mutating,
  onDisconnect,
  onReconnect,
  onRemove,
}: BankAccountRowProps) {
  const bank = bankFromCatalogue(account.bankName);
  const [menuOpen, setMenuOpen] = useState(false);
  const menuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!menuOpen) return;
    const onDocClick = (event: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(event.target as Node)) {
        setMenuOpen(false);
      }
    };
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") setMenuOpen(false);
    };
    document.addEventListener("mousedown", onDocClick);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("mousedown", onDocClick);
      document.removeEventListener("keydown", onKey);
    };
  }, [menuOpen]);

  const status = account.connected ? "connected" : "disconnected";

  return (
    <li className="relative px-4 py-4 sm:px-5" data-account-id={account.id}>
      <div className="flex items-start gap-3.5">
        <BankLogo bank={bank} />
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5">
            <div className="min-w-0">
              <p className="text-sm font-semibold text-navy">
                {account.bankName}
                <span className="ml-2 font-normal text-muted">
                  {account.maskedAccountNumber}
                </span>
              </p>
              <p className="mt-0.5 truncate text-xs text-muted">
                {account.accountHolderName} · {account.accountType}
              </p>
            </div>
            {account.availableBalance === null ? (
              <p className="text-sm font-medium text-muted">Balance not set</p>
            ) : (
              <p className="text-base font-semibold tabular-nums text-navy sm:text-lg">
                {formatRm(account.availableBalance)}
              </p>
            )}
          </div>

          <div className="mt-2.5 flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2.5">
              <StatusBadge status={status} />
              {!account.connected && (
                <span className="text-xs text-muted">
                  Excluded from Safe to Spend
                </span>
              )}
            </div>

            <div className="flex items-center gap-2">
              {mutating && (
                <span className="text-xs text-muted" role="status">
                  Updating…
                </span>
              )}
              {!account.connected ? (
                <Button
                  variant="primary"
                  disabled={mutating}
                  onClick={() => onReconnect(account.id)}
                >
                  Reconnect
                </Button>
              ) : (
                <Button
                  variant="secondary"
                  disabled={mutating}
                  onClick={() => onDisconnect(account.id)}
                >
                  Disconnect
                </Button>
              )}
              <div ref={menuRef} className="relative">
                <button
                  type="button"
                  aria-label={`More options for ${account.bankName} ${account.maskedAccountNumber}`}
                  aria-haspopup="menu"
                  aria-expanded={menuOpen}
                  disabled={mutating}
                  onClick={() => setMenuOpen((open) => !open)}
                  className="flex h-11 min-w-11 items-center justify-center rounded-md border border-line-strong bg-white text-navy transition-colors hover:bg-faint focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:opacity-50"
                >
                  <MoreDotsIcon size={16} />
                </button>
                {menuOpen && (
                  <div
                    role="menu"
                    aria-label={`${account.bankName} options`}
                    className="absolute right-0 top-11 z-10 w-44 overflow-hidden rounded-lg border border-line bg-white py-1 shadow-md"
                  >
                    <button
                      type="button"
                      role="menuitem"
                      disabled={mutating}
                      onClick={() => {
                        setMenuOpen(false);
                        onRemove(account.id);
                      }}
                      className="block w-full border-t border-line px-4 py-2.5 text-left text-sm font-medium text-[#CD3D64] transition-colors hover:bg-[#CD3D64]/5 focus-visible:bg-[#CD3D64]/5 focus-visible:outline-none disabled:pointer-events-none disabled:opacity-50"
                    >
                      Remove account
                    </button>
                  </div>
                )}
              </div>
            </div>
          </div>
        </div>
      </div>
    </li>
  );
}
