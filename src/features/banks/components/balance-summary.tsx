"use client";

import { formatRm } from "../lib/format";
import { WalletIcon } from "@/components/icons";

// Total across connected accounts with a configured balance — backend
// truth only. The previous mock trend line and +2.4% delta are removed:
// they had no backend source and would fabricate financial data.
// Accounts whose balance is null are excluded from the total (and shown
// as a count) rather than counted as RM0.
export function BalanceSummary({
  total,
  connectedCount,
  accountsWithBalance,
  loading,
}: {
  total: number;
  connectedCount: number;
  accountsWithBalance: number;
  loading: boolean;
}) {
  return (
    <section
      aria-labelledby="total-balance-heading"
      className="rounded-xl border border-[#C9DCF0] bg-[#E8F0FA] p-5"
    >
      <div className="flex items-start justify-between gap-4">
        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-2.5">
            <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-white text-[#1D4E89]">
              <WalletIcon size={18} />
            </span>
            <h2
              id="total-balance-heading"
              className="text-sm font-semibold text-[#1D4E89]"
            >
              Total connected balance
            </h2>
          </div>
          {loading ? (
            <p className="mt-3 text-[32px] font-bold leading-none tracking-tight text-muted">
              …
            </p>
          ) : (
            <p className="mt-3 text-[32px] font-bold leading-none tabular-nums tracking-tight text-navy">
              {formatRm(total)}
            </p>
          )}
          <p className="mt-2.5 text-xs text-[#4F5B76]">
            {loading
              ? "Loading balances from the backend…"
              : `${connectedCount} connected account${connectedCount === 1 ? "" : "s"}${
                  accountsWithBalance < connectedCount
                    ? ` · ${connectedCount - accountsWithBalance} without a balance set`
                    : ""
                }`}
          </p>
        </div>
      </div>
    </section>
  );
}
