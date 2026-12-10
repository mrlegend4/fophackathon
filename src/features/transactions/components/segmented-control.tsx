"use client";

import type { ReactNode } from "react";

/**
 * Compact segmented control for a single-choice filter (Transaction
 * Type). Radiogroup semantics: one pressed segment, keyboard arrows
 * between segments handled natively by the browser's radio behaviour is
 * not available on buttons, so each segment is a regular button with
 * aria-pressed; Tab reaches the group, each segment is its own stop.
 */
export function SegmentedControl<T extends string>({
  options,
  value,
  onChange,
  ariaLabel,
}: {
  options: { id: T; label: ReactNode }[];
  value: T;
  onChange: (value: T) => void;
  ariaLabel: string;
}) {
  return (
    <div
      role="group"
      aria-label={ariaLabel}
      className="inline-flex items-center rounded-md border border-line bg-white p-0.5"
    >
      {options.map((option) => {
        const isActive = option.id === value;
        return (
          <button
            key={option.id}
            type="button"
            aria-pressed={isActive}
            onClick={() => onChange(option.id)}
            className={`inline-flex min-h-[30px] items-center rounded-[6px] px-3 text-xs font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-indigo ${
              isActive
                ? "bg-faint text-navy shadow-[inset_0_0_0_1px_#D5DAE2]"
                : "text-muted hover:text-navy"
            }`}
          >
            {option.label}
          </button>
        );
      })}
    </div>
  );
}
