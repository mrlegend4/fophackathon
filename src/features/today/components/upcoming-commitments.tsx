"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { formatRm } from "@/lib/format";
import { useCommitments } from "@/features/commitments/lib/use-commitments";
import {
  urgencyOf,
  calendarDaysUntil,
  type Commitment,
} from "@/features/commitments/data/mock-commitments";
import { ChevronRightIcon } from "@/components/icons";

// Concise preview of the next seven days of confirmed commitments, read
// from the shared commitment store so confirmations on the Commitments
// page appear here without a reload. Links to the full Commitments page;
// never shows the whole management interface.
//
// The seven-day window uses calendar-date semantics derived from the
// backend's ISO nextDueDate at render time — never a load-time snapshot —
// so the filter cannot drift or off-by-one against the engine's dates.

function daysUntilDue(commitment: Commitment, today: Date): number {
  if (commitment.nextDueDate !== null) {
    return calendarDaysUntil(commitment.nextDueDate, today);
  }
  // Mock fixtures without a schedule keep their relative day counts.
  return commitment.dueInDays;
}

export function UpcomingCommitments() {
  const { commitments, loadState } = useCommitments();

  // `new Date()` must not run during prerender; the calendar window is
  // resolved after mount.
  const [today, setToday] = useState<Date | null>(null);

  useEffect(() => {
    const timer = setTimeout(() => setToday(new Date()), 0);
    return () => clearTimeout(timer);
  }, []);

  const upcoming = useMemo(() => {
    if (today === null) return [];
    return [...commitments]
      .map((commitment) => ({
        commitment,
        dueInDays: daysUntilDue(commitment, today),
      }))
      .filter((entry) => entry.dueInDays >= 0 && entry.dueInDays <= 7)
      .sort((a, b) => a.dueInDays - b.dueInDays);
  }, [commitments, today]);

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
          <ChevronRightIcon size={13} />
        </Link>
      </div>
      <ul className="divide-y divide-line">
        {upcoming.map(({ commitment, dueInDays }) => {
          const urgency = urgencyOf(dueInDays);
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
                  {dueInDays === 0 ? "Due today" : `Due in ${dueInDays} days`} ·{" "}
                  {commitment.bank}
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
            {loadState === "loading"
              ? "Loading your commitments…"
              : "No payments due in the next seven days."}
          </li>
        )}
      </ul>
    </section>
  );
}
