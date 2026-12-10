"use client";

import { useEffect, useMemo, useState } from "react";
import type { TransactionDto } from "../lib/api";
import { useTransactions } from "../lib/use-transactions";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { SearchBar } from "./search-bar";
import { DateRangeSelect, type DateRangeId } from "./date-range-select";
import { FilterSelect } from "./filter-select";
import { SegmentedControl } from "./segmented-control";
import { TransactionGroups } from "./transaction-list";
import { TransactionDetailModal } from "./transaction-detail-modal";
import { ChevronDownIcon } from "@/components/icons";

type TypeFilter = "All" | "Income" | "Expenses" | "Transfers";

const TYPE_OPTIONS: { id: TypeFilter; label: string }[] = [
  { id: "All", label: "All" },
  { id: "Income", label: "Income" },
  { id: "Expenses", label: "Expenses" },
  { id: "Transfers", label: "Transfers" },
];

const PAGE_SIZE = 8;

/** Whole calendar days from `today` back to the ISO date (negative =
 *  future). Pure calendar semantics, no timezone drift; ISO dates sort
 *  chronologically as strings. */
function daysAgoOf(isoDate: string, today: Date | null): number {
  if (today === null) return 0;
  const [y, m, d] = isoDate.split("-").map(Number);
  const target = new Date(y, m - 1, d).getTime();
  const now = new Date(
    today.getFullYear(), today.getMonth(), today.getDate()
  ).getTime();
  return Math.round((now - target) / 86_400_000);
}

/**
 * Date-range predicate, deterministic and unit-testable. Semantics:
 * - "7d"/"30d"/"3m"/"6m": BOUNDED past windows — the transaction must
 *   be today or in the past (daysAgo >= 0) AND within the range
 *   (daysAgo <= range days). Future-dated records never match a past
 *   range, even though daysAgo is negative.
 * - "1y": CALENDAR "This year" — January 1 of the current calendar year
 *   through today (inclusive). NOT a rolling 365 days.
 * - "all": every record, past and future.
 */
export function isInDateRange(
  isoDate: string,
  rangeId: DateRangeId,
  today: Date | null
): boolean {
  if (rangeId === "all") {
    return true;
  }
  if (today === null) {
    return true; // pre-mount: nothing filtered out yet
  }
  const daysAgo = daysAgoOf(isoDate, today);
  if (rangeId === "1y") {
    // Calendar year of `today`, Jan 1 through today.
    const [y] = isoDate.split("-").map(Number);
    return y === today.getFullYear() && daysAgo >= 0;
  }
  const range = DATE_RANGES.find((r) => r.id === rangeId);
  if (range === undefined || range.days === null) {
    return true;
  }
  return daysAgo >= 0 && daysAgo <= range.days;
}

// Date ranges filter against the transaction's ISO date; "today" resolves
// after mount so prerender never touches Date.now().
const DATE_RANGES: { id: DateRangeId; label: string; days: number | null }[] = [
  { id: "7d", label: "Last 7 days", days: 7 },
  { id: "30d", label: "Last 30 days", days: 30 },
  { id: "3m", label: "Last 3 months", days: 90 },
  { id: "6m", label: "Last 6 months", days: 180 },
  { id: "1y", label: "This year", days: null },
  { id: "all", label: "All time", days: null },
];

interface TransactionsProps {
  // Pre-applied category filter, used when Money's Overview links a
  // category into this view.
  initialCategory?: string;
  // Pre-applied date range (e.g. "all" when arriving from a category
  // link, so the full category history is visible; defaults to "30d").
  initialDateRange?: DateRangeId;
  // Embedded mode: no page shell, no own AppHeader/BottomNav (Money owns
  // those) and no duplicate page heading.
  embedded?: boolean;
  // Notifies the parent when the user clears or changes the category
  // filter, so the Money tabs can reflect it.
  onCategoryChange?: (category: string | null) => void;
}

// Transaction history straight from the Java backend (GET
// /api/transactions). The dataset spans connected, disconnected AND
// archived accounts — historical records stay visible no matter the
// account's lifecycle state. Search, type/bank/category filters and date
// ranges run client-side over that single source. Bank filter options are
// derived from the transaction records themselves (not the active
// Accounts list), so archived-account banks remain selectable.
export function Transactions({
  initialCategory,
  initialDateRange,
  embedded = false,
  onCategoryChange,
}: TransactionsProps) {
  const { transactions, loadState, error, reload } = useTransactions();
  const [query, setQuery] = useState("");
  // Type and category are independent filters: choosing one never
  // mutates the other (Salary is an income category, so a category
  // selection must not imply a transaction type).
  const [typeFilter, setTypeFilter] = useState<TypeFilter>("All");
  const [dateRange, setDateRange] = useState<DateRangeId>(
    initialDateRange ?? "30d"
  );
  const [bankFilter, setBankFilter] = useState<string>("All Banks");
  const [categoryFilter, setCategoryFilter] = useState<string | null>(
    initialCategory ?? null
  );
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<TransactionDto | null>(null);
  // "Today" resolves after mount so prerender never touches Date.now().
  const [today, setToday] = useState<Date | null>(null);

  useEffect(() => {
    const timer = setTimeout(() => setToday(new Date()), 0);
    return () => clearTimeout(timer);
  }, []);

  // A new initialCategory from the parent (category clicked in Overview)
  // re-seeds ONLY the category filter. The transaction type stays exactly
  // as it is: the clicked category may be an income category (Salary) or
  // an expense category, and the type filter is the user's own choice.
  const [lastInitial, setLastInitial] = useState<string | undefined>(
    initialCategory
  );
  if (lastInitial !== initialCategory) {
    setLastInitial(initialCategory);
    setCategoryFilter(initialCategory ?? null);
  }

  // Pagination resets when filters change, derived instead of an effect:
  // any filter change folds the page back to the first page.
  const filtersKey = `${query}|${typeFilter}|${dateRange}|${bankFilter}|${categoryFilter ?? ""}`;
  const [lastFiltersKey, setLastFiltersKey] = useState(filtersKey);
  if (lastFiltersKey !== filtersKey) {
    setLastFiltersKey(filtersKey);
    setPage(0);
  }

  // Filter options derive from the transaction dataset itself: banks and
  // categories that actually appear in history (including archived
  // accounts' records) — never a hardcoded list.
  const bankOptions = useMemo(() => {
    const seen: string[] = [];
    for (const t of transactions) {
      if (!seen.includes(t.bankName)) {
        seen.push(t.bankName);
      }
    }
    seen.sort();
    return ["All Banks", ...seen];
  }, [transactions]);

  const categoryOptions = useMemo(() => {
    // Every category that appears in history, including income categories
    // (Salary, Freelance, Rental); only Transfer is excluded because the
    // Transfers type segment already selects it.
    const seen: string[] = [];
    for (const t of transactions) {
      if (t.category === "Transfer") continue;
      if (!seen.includes(t.category)) {
        seen.push(t.category);
      }
    }
    seen.sort();
    return ["All Categories", ...seen];
  }, [transactions]);

  // Whole calendar days from today back to the transaction's ISO date
  // (negative = future). Calendar semantics, no timezone drift. Module
  // level so the filter memo can depend on `today` alone.
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();

    return transactions
      .filter((t) => {
        if (typeFilter === "Income" && t.type !== "INCOME") return false;
        if (typeFilter === "Expenses" && t.type !== "EXPENSE") return false;
        if (typeFilter === "Transfers" && t.type !== "TRANSFER") return false;
        if (bankFilter !== "All Banks" && t.bankName !== bankFilter) return false;
        if (categoryFilter && t.category !== categoryFilter) return false;
        if (!isInDateRange(t.transactionDate, dateRange, today)) return false;
        if (q) {
          const haystack =
            `${t.merchant} ${t.category} ${t.bankName} ${t.maskedAccountNumber}`.toLowerCase();
          if (!haystack.includes(q)) return false;
        }
        return true;
      });
    // Backend order (date desc, id desc) is already the display order;
    // filtering preserves it.
  }, [transactions, query, typeFilter, dateRange, bankFilter, categoryFilter, today]);

  const visibleCount = (page + 1) * PAGE_SIZE;
  const visible = filtered.slice(0, visibleCount);
  const hasMore = visibleCount < filtered.length;

  const clearFilters = () => {
    setQuery("");
    setTypeFilter("All");
    setBankFilter("All Banks");
    setCategoryFilter(null);
    setDateRange("30d");
    onCategoryChange?.(null);
  };

  // Count of non-default filters, shown next to Clear All so the state
  // of the filter bar is readable at a glance.
  const activeFilterCount =
    (query.trim() !== "" ? 1 : 0) +
    (typeFilter !== "All" ? 1 : 0) +
    (dateRange !== "30d" ? 1 : 0) +
    (bankFilter !== "All Banks" ? 1 : 0) +
    (categoryFilter !== null ? 1 : 0);
  const anyFilterActive = activeFilterCount > 0;

  const content = (
    <>
      <div className="mt-5">
        <SearchBar value={query} onChange={setQuery} />
      </div>

      {/* Filter bar, two sections: the transaction type segmented control
          first (the primary axis of the history), then the secondary
          filters (date, bank, category) as compact dropdowns. The active
          count and Clear All appear only when a filter is non-default. */}
      <div className="mt-4 flex flex-wrap items-center gap-x-3 gap-y-2">
        <SegmentedControl
          options={TYPE_OPTIONS}
          value={typeFilter}
          onChange={setTypeFilter}
          ariaLabel="Transaction type filter"
        />
        <div
          role="group"
          aria-label="Additional filters"
          className="flex flex-wrap items-center gap-2"
        >
          <DateRangeSelect value={dateRange} onChange={setDateRange} />
          <FilterSelect
            label="Bank"
            options={bankOptions.map((bank) => ({
              value: bank,
              label: bank === "All Banks" ? "All banks" : bank,
            }))}
            value={bankFilter}
            onChange={setBankFilter}
          />
          <FilterSelect
            label="Category"
            options={categoryOptions.map((category) => ({
              value: category,
              label: category === "All Categories" ? "All categories" : category,
            }))}
            value={categoryFilter ?? "All Categories"}
            onChange={(next) => {
              setCategoryFilter(next === "All Categories" ? null : next);
              onCategoryChange?.(next === "All Categories" ? null : next);
            }}
          />
        </div>
        {anyFilterActive && (
          <button
            type="button"
            onClick={clearFilters}
            className="inline-flex min-h-[36px] items-center gap-1.5 rounded-md px-2.5 text-xs font-semibold text-muted transition-colors hover:bg-faint hover:text-navy focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
          >
            <span
              aria-hidden="true"
              className="inline-flex min-w-[18px] items-center justify-center rounded-full bg-indigo/10 px-1 text-[10px] font-bold tabular-nums text-indigo-pressed"
            >
              {activeFilterCount}
            </span>
            Clear all
          </button>
        )}
      </div>

      <section aria-labelledby="history-heading" className="mt-6">
        <h2 id="history-heading" className="sr-only">
          Transaction history
        </h2>

        {loadState === "loading" ? (
          <div
            role="status"
            className="flex flex-col items-center bg-white px-4 py-12 text-center"
          >
            <p className="text-sm font-medium text-navy">
              Loading your transactions…
            </p>
            <p className="mt-1 text-xs text-muted">
              Fetching your history from the CommitWise backend.
            </p>
          </div>
        ) : loadState === "error" ? (
          <div
            role="alert"
            className="flex flex-col gap-3 rounded-xl border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-4 sm:flex-row sm:items-center sm:justify-between"
          >
            <div>
              <p className="text-sm font-semibold text-[#CD3D64]">
                Your transactions could not be loaded
              </p>
              <p className="mt-0.5 text-xs text-[#425466]">
                {error ?? "The CommitWise backend is unreachable."}
              </p>
            </div>
            <button
              type="button"
              onClick={reload}
              className="inline-flex min-h-[34px] shrink-0 items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
            >
              Try again
            </button>
          </div>
        ) : transactions.length === 0 ? (
          // Genuinely empty dataset (distinct from a failed request).
          <div className="flex flex-col items-center bg-white px-4 py-12 text-center">
            <p className="text-sm font-medium text-navy">
              No transactions yet
            </p>
            <p className="mt-1 max-w-xs text-xs leading-5 text-muted">
              Your transaction history will appear here once your connected
              accounts have activity.
            </p>
          </div>
        ) : visible.length > 0 ? (
          <>
            <TransactionGroups
              transactions={visible}
              today={today}
              onSelect={setSelected}
            />
            {hasMore && (
              <div className="mt-5 text-center">
                <button
                  type="button"
                  onClick={() => setPage((p) => p + 1)}
                  className="inline-flex min-h-[36px] items-center gap-1.5 rounded-md px-4 text-sm font-semibold text-indigo transition-colors hover:bg-indigo/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
                >
                  Load More
                  <ChevronDownIcon size={14} />
                </button>
              </div>
            )}
          </>
        ) : (
          // Dataset exists but nothing matches the filters.
          <div className="flex flex-col items-center bg-white px-4 py-12 text-center">
            <p className="text-sm font-medium text-navy">
              No transactions found
            </p>
            <p className="mt-1 max-w-xs text-xs leading-5 text-muted">
              Nothing matches your search and filters. Try clearing the
              search or widening the date range.
            </p>
            {anyFilterActive && (
              <button
                type="button"
                onClick={clearFilters}
                className="mt-4 inline-flex min-h-[32px] items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
              >
                Clear all filters
              </button>
            )}
          </div>
        )}

        {loadState === "loaded" && filtered.length > 0 && (
          <p className="mt-3 text-center text-xs text-muted" aria-live="polite">
            Showing {visible.length} of {filtered.length} transactions
          </p>
        )}
      </section>

      <TransactionDetailModal
        transaction={selected}
        onClose={() => setSelected(null)}
      />
    </>
  );

  if (embedded) {
    return content;
  }

  return (
    <div className="min-h-dvh bg-canvas pb-24 md:pb-8">
      <AppHeader />

      <main className="mx-auto max-w-5xl px-4 py-6 sm:px-8 sm:py-8">
        <h1 className="text-xl font-bold tracking-tight text-navy sm:text-2xl">
          Transactions
        </h1>
        <p className="mt-1 text-sm text-muted">
          View and analyse your transaction history.
        </p>
        {content}
      </main>

      <BottomNav active="transactions" />
    </div>
  );
}
