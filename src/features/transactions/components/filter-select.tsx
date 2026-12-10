"use client";

import { ChevronDownIcon } from "@/components/icons";

export type DateRangeId = "7d" | "30d" | "3m" | "6m" | "1y" | "all";

const DATE_RANGES: { id: DateRangeId; label: string }[] = [
  { id: "7d", label: "Last 7 days" },
  { id: "30d", label: "Last 30 days" },
  { id: "3m", label: "Last 3 months" },
  { id: "6m", label: "Last 6 months" },
  { id: "1y", label: "This year" },
  { id: "all", label: "All time" },
];

/**
 * Compact dropdown control for one transaction filter. Native <select>
 * semantics: keyboard operable, option list handled by the browser, no
 * custom focus trap needed.
 */
export function FilterSelect({
  label,
  options,
  value,
  onChange,
}: {
  /** Field name shown inside the control and as the accessible label. */
  label: string;
  /** Value/label pairs; the first entry is the "no filter" option. */
  options: { value: string; label: string }[];
  value: string;
  onChange: (value: string) => void;
}) {
  const isDefault = value === options[0].value;
  return (
    <label className="inline-flex min-h-[36px] max-w-full items-center gap-1.5 rounded-md border border-line-strong bg-white pl-3 pr-2 text-xs font-semibold text-navy transition-colors hover:border-indigo focus-within:border-indigo focus-within:outline-2 focus-within:outline-offset-1 focus-within:outline-indigo">
      <span
        aria-hidden="true"
        className={isDefault ? "text-muted" : "text-indigo-pressed"}
      >
        {label}
      </span>
      <select
        value={value}
        aria-label={`${label} filter`}
        onChange={(event) => onChange(event.target.value)}
        className="min-h-[34px] cursor-pointer appearance-none bg-transparent pr-0.5 text-xs font-semibold text-navy focus:outline-none"
      >
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
      {!isDefault && (
        <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-indigo" aria-hidden="true" />
      )}
      <ChevronDownIcon size={12} className="shrink-0 text-muted" aria-hidden="true" />
    </label>
  );
}

export function DateRangeSelect({
  value,
  onChange,
}: {
  value: DateRangeId;
  onChange: (id: DateRangeId) => void;
}) {
  return (
    <FilterSelect
      label="Date"
      options={DATE_RANGES.map((range) => ({
        value: range.id,
        label: range.label,
      }))}
      value={value}
      onChange={(next) => onChange(next as DateRangeId)}
    />
  );
}
