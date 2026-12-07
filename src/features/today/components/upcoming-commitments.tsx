"use client";

import { useMemo } from "react";
import Link from "next/link";
import { formatRm } from "@/lib/format";
import {
  INITIAL_COMMITMENTS,
  urgencyOf,
} from "@/features/commitments/data/mock-commitments";
import { ChevronRight } from "lucide-react";

// Concise preview of the next seven days of confirmed commitments. Links to
// the full Commitments page; never shows the whole management interface.
export function UpcomingCommitments() {

  const upcoming = useMemo(
    () =>
      INITIAL_COMMITMENTS.filter((c) => c.dueInDays <= 7).sort(
        (a, b) => a.dueInDays - b.dueInDays
      ),
    []
  );

  return (
    <section
      aria-labelledby="upcoming-heading"
      className="rounded-xl border border-line bg-white"
    >
      <div className="flex items-center justify-between border-b border-line px-5 py-4">
        <h2 id="upcoming-heading" className="text-sm font-semibold text-navy">
          Upcoming in 7 days
        </h2>
        <Link
          href="/commitments"
          className="inline-flex min-h-[32px] items-center gap-0.5 text-xs font-semibold text-indigo transition-colors hover:text-indigo-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
        >
          View commitments
          <ChevronRight size={13} strokeWidth={2} />
        </Link>
      </div>
      <ul className="divide-y divide-line">
        {upcoming.map((commitment) => {
          const urgency = urgencyOf(commitment.dueInDays);
          return (
            <li
              key={commitment.id}
              className="flex items-center justify-between gap-3 px-5 py-3"
            >
              <div className="min-w-0">
                <p className="truncate text-sm font-medium text-navy">
                  {commitment.name}
                </p>
                <p
                  className={`mt-0.5 text-xs ${
                    urgency === "urgent"
                      ? "font-semibold text-[#CD3D64]"
                      : "text-muted"
                  }`}
                >
                  Due in {commitment.dueInDays} days · {commitment.bank}
                </p>
              </div>
              <p className="shrink-0 text-sm font-semibold tabular-nums text-navy">
                {formatRm(commitment.amount)}
              </p>
            </li>
          );
        })}
        {upcoming.length === 0 && (
          <li className="px-5 py-6 text-center text-sm text-muted">
            No payments due in the next seven days.
          </li>
        )}
      </ul>
    </section>
  );
}
