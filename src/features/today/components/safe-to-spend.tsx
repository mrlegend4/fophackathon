"use client";

import { useState } from "react";
import Link from "next/link";
import { formatRm } from "@/lib/format";
import { ChevronDownIcon, ChevronRightIcon } from "@/components/icons";
import { SAFE_TO_SPEND_TODAY, SPENT_TODAY } from "../data/demo-safe-to-spend";

interface SafeToSpendProps {
  connectedBanks: number;
}

// The hero of the Today page: the single most visually dominant element.
// With no connected accounts it shows an honest empty state instead of a
// fabricated amount.
export function SafeToSpend({ connectedBanks }: SafeToSpendProps) {
  const [showMath, setShowMath] = useState(false);

  if (connectedBanks === 0) {
    return (
      <section
        aria-labelledby="safe-to-spend-heading"
        className="rounded-xl border border-line bg-white p-5 sm:p-6"
      >
        <h2
          id="safe-to-spend-heading"
          className="text-xs font-semibold uppercase tracking-widest text-muted"
        >
          Safe to spend today
        </h2>
        <p className="mt-3 text-2xl font-bold tracking-tight text-navy">
          Connect an account to see your number
        </p>
        <p className="mt-4 text-sm leading-6 text-[#425466]">
          Safe to Spend is calculated from your connected accounts, upcoming
          commitments and recent spending. Connect a bank account to get your
          daily amount.
        </p>
        <Link
          href="/accounts"
          className="mt-5 inline-flex min-h-[36px] items-center rounded-md bg-indigo px-4 text-sm font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
        >
          Connect a bank account
        </Link>
      </section>
    );
  }

  const remaining = Math.max(0, SAFE_TO_SPEND_TODAY - SPENT_TODAY);
  const spentPercent = Math.min(
    100,
    Math.round((SPENT_TODAY / SAFE_TO_SPEND_TODAY) * 100)
  );

  return (
    <section
      aria-labelledby="safe-to-spend-heading"
      className="rounded-xl border border-line bg-white p-5 sm:p-6"
    >
      <h2
        id="safe-to-spend-heading"
        className="text-xs font-semibold uppercase tracking-widest text-muted"
      >
        Safe to spend today
      </h2>
      <p className="mt-3 text-4xl font-bold leading-none tabular-nums tracking-tight text-navy sm:text-5xl">
        {formatRm(remaining)}
      </p>

      {/* Spending progress: spent vs the daily allowance. */}
      <div className="mt-4">
        <div
          role="progressbar"
          aria-valuenow={spentPercent}
          aria-valuemin={0}
          aria-valuemax={100}
          aria-label="Spent of today's allowance"
          className="h-2 overflow-hidden rounded-full bg-faint"
        >
          <div
            className={`h-full rounded-full ${
              spentPercent > 80 ? "bg-[#D97706]" : "bg-indigo"
            }`}
            style={{ width: `${spentPercent}%` }}
          />
        </div>
        <p className="mt-2 text-sm text-[#425466]">
          You&apos;ve spent {formatRm(SPENT_TODAY)} of your{" "}
          {formatRm(SAFE_TO_SPEND_TODAY)} daily allowance.
        </p>
      </div>

      {/* Expandable calculation explanation. */}
      <button
        type="button"
        onClick={() => setShowMath((open) => !open)}
        aria-expanded={showMath}
        aria-controls="safe-to-spend-math"
        className="mt-4 inline-flex min-h-[36px] items-center gap-1 text-sm font-semibold text-indigo transition-colors hover:text-indigo-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
      >
        {showMath ? "Hide" : "How this is calculated"}
        {showMath ? (
          <ChevronDownIcon size={14} />
        ) : (
          <ChevronRightIcon size={14} />
        )}
      </button>
      {showMath && (
        <div id="safe-to-spend-math" className="mt-2 rounded-lg bg-faint p-4">
          <p className="text-xs leading-5 text-[#425466]">
            Daily allowance {formatRm(SAFE_TO_SPEND_TODAY)} (monthly
            disposable income spread across the days in the month) minus
            today&apos;s spending of {formatRm(SPENT_TODAY)}, keeping upcoming
            commitments reserved.
          </p>
          <p className="mt-2 text-xs leading-5 text-muted">
            Preview amount derived from demo data. The live calculation
            arrives with the analysis engine.
          </p>
        </div>
      )}
    </section>
  );
}
