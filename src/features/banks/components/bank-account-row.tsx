"use client";

import { useEffect, useRef, useState } from "react";
import type { Bank } from "../types";
import { formatRm } from "../lib/format";
import { BankLogo } from "@/components/bank-logo";
import { Button, SyncButton } from "@/components/button";
import { MoreDotsIcon } from "@/components/icons";
import { StatusBadge } from "./status-badge";
import { RelativeTime } from "./relative-time";

interface BankAccountRowProps {
  bank: Bank;
  onConnect: (bankId: string) => void;
  onViewDetails: (bankId: string) => void;
  onSync: (bankId: string) => void;
  onDisconnect: (bankId: string) => void;
}

export function BankAccountRow({
  bank,
  onConnect,
  onViewDetails,
  onSync,
  onDisconnect,
}: BankAccountRowProps) {
  const { definition, account, connection } = bank;
  const isConnected = connection?.status === "connected";
  const isSyncing = connection?.status === "syncing";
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

  return (
    <li className="relative px-4 py-4 sm:px-5">
      <div className="flex items-start gap-3.5">
        <BankLogo bank={definition} />
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5">
            <div className="min-w-0">
              <p className="text-sm font-semibold text-navy">
                {definition.name}
                {account ? (
                  <span className="ml-2 font-normal text-muted">
                    {account.maskedNumber}
                  </span>
                ) : null}
              </p>
              <p className="mt-0.5 truncate text-xs text-muted">
                {account
                  ? `${account.accountName} · ${account.accountType}`
                  : "Connect to view your balance and transactions."}
              </p>
            </div>
            {account && (
              <p className="text-base font-semibold tabular-nums text-navy sm:text-lg">
                {formatRm(account.balance)}
              </p>
            )}
          </div>

          <div className="mt-2.5 flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2.5">
              {isConnected && <StatusBadge status="connected" />}
              {isSyncing && <StatusBadge status="syncing" />}
              {!connection && <StatusBadge status="disconnected" />}
              {connection?.lastSyncedAt && (
                <span className="text-xs text-muted">
                  Synced <RelativeTime iso={connection.lastSyncedAt} />
                </span>
              )}
            </div>

            <div className="flex items-center gap-2">
              {!connection && (
                <Button
                  variant="primary"
                  onClick={() => onConnect(definition.id)}
                >
                  Connect
                </Button>
              )}
              {connection && (
                <>
                  <Button
                    variant="secondary"
                    onClick={() => onViewDetails(definition.id)}
                  >
                    Details
                  </Button>
                  <SyncButton
                    onClick={() => onSync(definition.id)}
                    syncing={isSyncing}
                  />
                  <div ref={menuRef} className="relative">
                    <button
                      type="button"
                      aria-label={`More options for ${definition.name}`}
                      aria-haspopup="menu"
                      aria-expanded={menuOpen}
                      onClick={() => setMenuOpen((open) => !open)}
                      className="flex h-9 min-w-9 items-center justify-center rounded-md border border-line-strong bg-white text-navy transition-colors hover:bg-faint focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
                    >
                      <MoreDotsIcon size={16} />
                    </button>
                    {menuOpen && (
                      <div
                        role="menu"
                        aria-label={`${definition.name} options`}
                        className="absolute right-0 top-11 z-10 w-44 overflow-hidden rounded-lg border border-line bg-white py-1 shadow-md"
                      >
                        <button
                          type="button"
                          role="menuitem"
                          onClick={() => {
                            setMenuOpen(false);
                            onViewDetails(definition.id);
                          }}
                          className="block w-full px-4 py-2.5 text-left text-sm text-navy transition-colors hover:bg-faint focus-visible:bg-faint focus-visible:outline-none"
                        >
                          View details
                        </button>
                        <button
                          type="button"
                          role="menuitem"
                          onClick={() => {
                            setMenuOpen(false);
                            onSync(definition.id);
                          }}
                          className="block w-full px-4 py-2.5 text-left text-sm text-navy transition-colors hover:bg-faint focus-visible:bg-faint focus-visible:outline-none"
                        >
                          Sync now
                        </button>
                        <button
                          type="button"
                          role="menuitem"
                          onClick={() => {
                            setMenuOpen(false);
                            onDisconnect(definition.id);
                          }}
                          className="block w-full border-t border-line px-4 py-2.5 text-left text-sm font-medium text-[#DF1B41] transition-colors hover:bg-[#DF1B41]/5 focus-visible:bg-[#DF1B41]/5 focus-visible:outline-none"
                        >
                          Disconnect bank
                        </button>
                      </div>
                    )}
                  </div>
                </>
              )}
            </div>
          </div>
        </div>
      </div>
    </li>
  );
}
