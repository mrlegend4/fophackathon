import type { Bank } from "../types";
import { formatRm } from "../lib/format";
import { BankLogo } from "./bank-logo";
import { Button } from "./button";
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

  return (
    <li className="flex flex-col gap-4 px-5 py-5 sm:flex-row sm:items-center sm:gap-5 sm:px-6">
      <div className="flex min-w-0 flex-1 items-center gap-4">
        <BankLogo bank={definition} />
        <div className="min-w-0">
          <p className="truncate text-sm font-semibold text-navy">
            {definition.name}
            {account ? ` · ${account.maskedNumber}` : ""}
          </p>
          {account ? (
            <p className="mt-0.5 truncate text-sm text-muted">
              {account.accountName} · {account.accountType}
            </p>
          ) : (
            <p className="mt-0.5 text-sm text-muted">
              Connect to view your balance and transactions.
            </p>
          )}
        </div>
      </div>

      <div className="flex flex-col gap-3 border-t border-line pt-4 sm:contents sm:border-0 sm:pt-0">
        <div className="flex items-center justify-between gap-4 sm:block sm:w-36 sm:shrink-0 sm:text-right">
          {account ? (
            <>
              <p className="text-xs text-muted sm:hidden">Balance</p>
              <p className="text-sm font-semibold tabular-nums text-navy">
                {formatRm(account.balance)}
              </p>
              <p className="mt-1 text-xs text-muted">
                {connection?.lastSyncedAt ? (
                  <>
                    Synced <RelativeTime iso={connection.lastSyncedAt} />
                  </>
                ) : (
                  "Never synced"
                )}
              </p>
            </>
          ) : (
            <StatusBadge status="disconnected" />
          )}
        </div>

        <div className="sm:w-28 sm:shrink-0 sm:text-right">
          {isConnected && <StatusBadge status="connected" />}
          {isSyncing && <StatusBadge status="syncing" />}
        </div>

        <div className="flex flex-wrap items-center gap-2 sm:w-40 sm:shrink-0 sm:justify-end">
          {!connection && (
            <Button variant="primary" onClick={() => onConnect(definition.id)}>
              Connect
            </Button>
          )}
          {isConnected && (
            <>
              <Button variant="secondary" onClick={() => onViewDetails(definition.id)}>
                Details
              </Button>
              <Button variant="secondary" onClick={() => onSync(definition.id)}>
                {isSyncing ? "Syncing…" : "Sync now"}
              </Button>
              <Button variant="danger" onClick={() => onDisconnect(definition.id)}>
                Disconnect
              </Button>
            </>
          )}
        </div>
      </div>
    </li>
  );
}
