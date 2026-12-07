"use client";

import { Search, SlidersHorizontal } from "lucide-react";

export function SearchBar({
  value,
  onChange,
  onFilterClick,
}: {
  value: string;
  onChange: (value: string) => void;
  onFilterClick?: () => void;
}) {
  return (
    <div className="flex items-center gap-2.5">
      <div className="relative flex-1">
        <Search
          size={16}
          strokeWidth={1.8}
          className="pointer-events-none absolute left-3.5 top-1/2 -translate-y-1/2 text-muted"
          aria-hidden="true"
        />
        <input
          type="search"
          value={value}
          onChange={(event) => onChange(event.target.value)}
          placeholder="Search transactions..."
          aria-label="Search transactions"
          className="min-h-[40px] w-full rounded-lg border border-line-strong bg-white pl-10 pr-4 text-sm text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
        />
      </div>
      {onFilterClick && (
        <button
          type="button"
          onClick={onFilterClick}
          aria-label="Transaction filters"
          className="flex h-[40px] w-[40px] shrink-0 items-center justify-center rounded-lg bg-indigo text-white transition-colors hover:bg-indigo-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
        >
          <SlidersHorizontal size={16} strokeWidth={1.8} />
        </button>
      )}
    </div>
  );
}

export function FilterPills<T extends string>({
  options,
  value,
  onChange,
  ariaLabel,
}: {
  options: readonly T[];
  value: T;
  onChange: (value: T) => void;
  ariaLabel: string;
}) {
  return (
    <div
      role="group"
      aria-label={ariaLabel}
      className="flex gap-1.5 overflow-x-auto pb-0.5"
    >
      {options.map((option) => {
        const isActive = option === value;
        return (
          <button
            key={option}
            type="button"
            aria-pressed={isActive}
            onClick={() => onChange(option)}
            className={`inline-flex min-h-[32px] whitespace-nowrap rounded-full border px-3.5 text-xs font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo ${
              isActive
                ? "border-transparent bg-indigo text-white"
                : "border-line-strong bg-white text-[#425466] hover:bg-faint hover:text-navy"
            }`}
          >
            {option}
          </button>
        );
      })}
    </div>
  );
}
