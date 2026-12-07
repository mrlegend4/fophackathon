"use client";

import { useState } from "react";
import type { DateRangeId } from "../data/mock-transactions";
import { DATE_RANGES } from "../data/mock-transactions";
import { ChevronDown } from "lucide-react";

export function DateRangeSelect({
  value,
  onChange,
}: {
  value: DateRangeId;
  onChange: (id: DateRangeId) => void;
}) {
  const [open, setOpen] = useState(false);
  const current = DATE_RANGES.find((range) => range.id === value)!;

  return (
    <div className="relative">
      <button
        type="button"
        aria-haspopup="listbox"
        aria-expanded={open}
        aria-label="Date range"
        onClick={() => setOpen((o) => !o)}
        className="inline-flex min-h-[32px] items-center gap-1.5 whitespace-nowrap rounded-full border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:bg-faint focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
      >
        {current.label}
        <ChevronDown size={13} strokeWidth={2} className="text-muted" />
      </button>
      {open && (
        <>
          <div className="fixed inset-0 z-10" onClick={() => setOpen(false)} />
          <ul
            role="listbox"
            aria-label="Date range options"
            className="absolute right-0 top-10 z-20 w-44 overflow-hidden rounded-lg border border-line bg-white py-1 shadow-md"
          >
            {DATE_RANGES.map((range) => (
              <li key={range.id} role="option" aria-selected={range.id === value}>
                <button
                  type="button"
                  onClick={() => {
                    onChange(range.id);
                    setOpen(false);
                  }}
                  className={`block w-full px-4 py-2.5 text-left text-sm transition-colors hover:bg-faint focus-visible:bg-faint focus-visible:outline-none ${
                    range.id === value
                      ? "font-semibold text-indigo-pressed"
                      : "text-navy"
                  }`}
                >
                  {range.label}
                </button>
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}
