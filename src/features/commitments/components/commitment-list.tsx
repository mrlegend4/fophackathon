"use client";

import type { Commitment, CommitmentCategory } from "../data/mock-commitments";
import { urgencyOf } from "../data/mock-commitments";
import { formatRm } from "@/lib/format";
import { BankTile, bankIdOf } from "@/components/bank-logo";
import { AlertCircle, ChevronRight } from "lucide-react";

const URGENCY_STYLES = {
  urgent: { text: "text-[#CD3D64]", icon: "text-[#CD3D64]" },
  soon: { text: "text-[#92400E]", icon: "text-[#D97706]" },
  later: { text: "text-muted", icon: "hidden" },
} as const;

export function CommitmentList({
  commitments,
  onSelect,
}: {
  commitments: Commitment[];
  onSelect: (commitment: Commitment) => void;
}) {
  return (
    <ul className="divide-y divide-line">
      {commitments.map((commitment) => {
        const urgency = urgencyOf(commitment.dueInDays);
        const style = URGENCY_STYLES[urgency];
        return (
          <li key={commitment.id}>
            <button
              type="button"
              onClick={() => onSelect(commitment)}
              className="flex w-full items-center gap-3.5 px-4 py-3.5 text-left transition-colors hover:bg-faint focus-visible:bg-faint focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-indigo sm:px-5"
              aria-label={`View ${commitment.name} details`}
            >
              <BankTile bankId={bankIdOf(commitment.bank)} />
              <span className="min-w-0 flex-1">
                <span className="block truncate text-sm font-semibold text-navy">
                  {commitment.name}
                </span>
                <span className="mt-0.5 block truncate text-xs text-muted">
                  {commitment.category} · {commitment.frequency} ·{" "}
                  {commitment.bank}
                </span>
              </span>
              <span className="shrink-0 text-right">
                <span className="block text-sm font-semibold tabular-nums text-navy">
                  {formatRm(commitment.amount)}
                </span>
                <span
                  className={`mt-0.5 flex items-center justify-end gap-1 text-xs ${style.text}`}
                >
                  {urgency !== "later" && (
                    <AlertCircle size={12} strokeWidth={2} className={style.icon} />
                  )}
                  Due in {commitment.dueInDays} days
                </span>
              </span>
              <ChevronRight
                size={16}
                strokeWidth={2}
                className="shrink-0 text-muted"
              />
            </button>
          </li>
        );
      })}
    </ul>
  );
}

export function CategoryFilter({
  categories,
  active,
  onChange,
}: {
  categories: readonly ("All" | CommitmentCategory)[];
  active: "All" | CommitmentCategory;
  onChange: (category: "All" | CommitmentCategory) => void;
}) {
  return (
    <div
      role="tablist"
      aria-label="Filter commitments by category"
      className="flex gap-1.5 overflow-x-auto px-4 pb-1 pt-3.5 sm:px-5"
    >
      {categories.map((category) => {
        const isActive = category === active;
        return (
          <button
            key={category}
            type="button"
            role="tab"
            aria-selected={isActive}
            onClick={() => onChange(category)}
            className={`min-h-[32px] whitespace-nowrap rounded-full border px-3.5 text-xs font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo ${
              isActive
                ? "border-transparent bg-indigo text-white"
                : "border-line-strong bg-white text-muted hover:bg-faint hover:text-navy"
            }`}
          >
            {category}
          </button>
        );
      })}
    </div>
  );
}

export function EmptyCommitments({
  activeCategory,
  onClear,
}: {
  activeCategory: string;
  onClear: () => void;
}) {
  return (
    <div className="flex flex-col items-center px-4 py-10 text-center sm:px-5">
      <p className="text-sm font-medium text-navy">
        No commitments in {activeCategory}
      </p>
      <p className="mt-1 max-w-xs text-xs leading-5 text-muted">
        Nothing matches this filter right now. Confirm a detected payment or
        pick another category.
      </p>
      <button
        type="button"
        onClick={onClear}
        className="mt-4 inline-flex min-h-[32px] items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:bg-faint focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
      >
        Show all commitments
      </button>
    </div>
  );
}
