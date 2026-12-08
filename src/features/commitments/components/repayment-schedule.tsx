"use client";

import { useEffect, useState } from "react";
import type { Commitment } from "../data/mock-commitments";
import { urgencyOf } from "../data/mock-commitments";
import { formatRm } from "@/lib/format";

const DUE_STYLES = {
  urgent: "bg-[#CD3D64]/10 text-[#CD3D64]",
  soon: "bg-[#D97706]/10 text-[#92400E]",
  later: "bg-faint text-[#425466]",
} as const;

function addDays(today: Date, days: number): Date {
  const date = new Date(today);
  date.setDate(date.getDate() + days);
  return date;
}

function formatDueDate(date: Date): string {
  return new Intl.DateTimeFormat("en-MY", {
    day: "numeric",
    month: "short",
  }).format(date);
}

export function RepaymentSchedule({
  commitments,
  expanded,
  onToggleExpanded,
}: {
  commitments: Commitment[];
  expanded: boolean;
  onToggleExpanded: () => void;
}) {
  // Due dates are computed after mount so `new Date()` never runs during
  // prerender.
  const [today, setToday] = useState<Date | null>(null);

  useEffect(() => {
    const timer = setTimeout(() => setToday(new Date()), 0);
    return () => clearTimeout(timer);
  }, []);

  const sorted = [...commitments].sort((a, b) => a.dueInDays - b.dueInDays);
  const shown = expanded ? sorted : sorted.slice(0, 4);

  return (
    <section
      aria-labelledby="repayment-heading"
      className="rounded-xl border border-line bg-white"
    >
      <div className="flex items-center justify-between border-b border-line px-4 py-4 sm:px-5">
        <div>
          <h2 id="repayment-heading" className="text-sm font-semibold text-navy">
            Repayment Schedule
          </h2>
          <p className="mt-0.5 text-xs text-muted">
            Upcoming payments across your active commitments.
          </p>
        </div>
        {sorted.length > 4 && (
          <button
            type="button"
            onClick={onToggleExpanded}
            aria-expanded={expanded}
            className="inline-flex min-h-[32px] items-center text-xs font-semibold text-indigo transition-colors hover:text-indigo-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
          >
            {expanded ? "Show less" : "View All"}
          </button>
        )}
      </div>
      <ul className="divide-y divide-line">
        {shown.map((commitment) => {
          const urgency = urgencyOf(commitment.dueInDays);
          return (
            <li
              key={commitment.id}
              className="flex items-center gap-3.5 px-4 py-3.5 sm:px-5"
            >
              <span
                aria-hidden="true"
                className={`h-2 w-2 shrink-0 rounded-full ${
                  urgency === "urgent"
                    ? "bg-[#CD3D64]"
                    : urgency === "soon"
                      ? "bg-[#D97706]"
                      : "bg-indigo/40"
                }`}
              />
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm font-medium text-navy">
                  {commitment.name}
                </p>
                <p className="mt-0.5 text-xs text-muted">
                  {today
                    ? `${formatDueDate(addDays(today, commitment.dueInDays))} · ${commitment.bank}`
                    : `${commitment.dueInDays} days out · ${commitment.bank}`}
                </p>
              </div>
              <p className="shrink-0 text-sm font-semibold tabular-nums text-navy">
                {formatRm(commitment.amount)}
              </p>
              <span
                className={`shrink-0 rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${DUE_STYLES[urgency]}`}
              >
                In {commitment.dueInDays} days
              </span>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
