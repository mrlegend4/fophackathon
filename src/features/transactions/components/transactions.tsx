"use client";

import { useEffect, useMemo, useState } from "react";
import type { Transaction, TypeFilter, DateRangeId } from "../data/mock-transactions";
import {
  INITIAL_TRANSACTIONS,
  TRANSACTION_PAGE_SIZE,
  DATE_RANGES,
  BANKS,
} from "../data/mock-transactions";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { SearchBar, FilterPills } from "./search-bar";
import { DateRangeSelect } from "./date-range-select";
import { TransactionGroups } from "./transaction-list";
import { TransactionDetailModal } from "./transaction-detail-modal";
import { ChevronDown } from "lucide-react";

const TYPE_OPTIONS: readonly TypeFilter[] = ["All", "Income", "Expenses"];

interface TransactionsProps {
  // Pre-applied category filter, used when Money's Overview links a
  // category into this view.
  initialCategory?: string;
  // Embedded mode: no page shell, no own AppHeader/BottomNav (Money owns
  // those) and no duplicate page heading.
  embedded?: boolean;
  // Notifies the parent when the user clears or changes the category
  // filter, so the Money tabs can reflect it.
  onCategoryChange?: (category: string | null) => void;
}

export function Transactions({
  initialCategory,
  embedded = false,
  onCategoryChange,
}: TransactionsProps) {
  const [transactions] = useState<Transaction[]>(INITIAL_TRANSACTIONS);
  const [query, setQuery] = useState("");
  const [typeFilter, setTypeFilter] = useState<TypeFilter>(
    initialCategory ? "Expenses" : "All"
  );
  const [dateRange, setDateRange] = useState<DateRangeId>("30d");
  const [bankFilter, setBankFilter] = useState<(typeof BANKS)[number]>(
    "All Banks"
  );
  const [categoryFilter, setCategoryFilter] = useState<string | null>(
    initialCategory ?? null
  );
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<Transaction | null>(null);
  // "Today" resolves after mount so prerender never touches Date.now().
  const [today, setToday] = useState<Date | null>(null);

  useEffect(() => {
    const timer = setTimeout(() => setToday(new Date()), 0);
    return () => clearTimeout(timer);
  }, []);

  // A new initialCategory from the parent (category clicked in Overview)
  // re-seeds the filter.
  const [lastInitial, setLastInitial] = useState<string | undefined>(
    initialCategory
  );
  if (lastInitial !== initialCategory) {
    setLastInitial(initialCategory);
    setCategoryFilter(initialCategory ?? null);
    setTypeFilter(initialCategory ? "Expenses" : "All");
  }

  const setCategory = (next: string | null) => {
    setCategoryFilter(next);
    onCategoryChange?.(next);
  };

  // Pagination resets when filters change, derived instead of an effect:
  // any filter change folds the page back to the first page.
  const filtersKey = `${query}|${typeFilter}|${dateRange}|${bankFilter}|${categoryFilter ?? ""}`;
  const [lastFiltersKey, setLastFiltersKey] = useState(filtersKey);
  if (lastFiltersKey !== filtersKey) {
    setLastFiltersKey(filtersKey);
    setPage(0);
  }

  const visibleCount = (page + 1) * TRANSACTION_PAGE_SIZE;

  // The category list is derived from the data itself.
  const categories = useMemo(() => {
    const set = new Set(
      transactions.map((t) => t.category).filter((c) => c !== "Income" && c !== "Transfer")
    );
    return ["All Categories", ...Array.from(set).sort()];
  }, [transactions]);

  const filtered = useMemo(() => {
    const range = DATE_RANGES.find((r) => r.id === dateRange)!;
    const maxDays = range.days ?? Number.POSITIVE_INFINITY;
    const q = query.trim().toLowerCase();

    return transactions
      .filter((t) => {
        if (typeFilter === "Income" && t.type !== "income") return false;
        if (typeFilter === "Expenses" && t.type !== "expense") return false;
        if (bankFilter !== "All Banks" && t.bank !== bankFilter) return false;
        if (categoryFilter && t.category !== categoryFilter) return false;
        if (t.daysAgo > maxDays) return false;
        if (q) {
          const haystack = `${t.merchant} ${t.category} ${t.bank} ${t.reference}`.toLowerCase();
          if (!haystack.includes(q)) return false;
        }
        return true;
      })
      .sort((a, b) => a.daysAgo - b.daysAgo);
  }, [transactions, query, typeFilter, dateRange, bankFilter, categoryFilter]);

  const visible = filtered.slice(0, visibleCount);
  const hasMore = visibleCount < filtered.length;

  const content = (
    <>
      <div className="mt-5">
        <SearchBar value={query} onChange={setQuery} />
      </div>

      <div className="mt-4 flex flex-wrap items-center gap-2">
        <FilterPills
          options={TYPE_OPTIONS}
          value={typeFilter}
          onChange={setTypeFilter}
          ariaLabel="Transaction type filter"
        />
        <DateRangeSelect value={dateRange} onChange={setDateRange} />
      </div>

      <div className="mt-2.5">
        <FilterPills
          options={BANKS}
          value={bankFilter}
          onChange={setBankFilter}
          ariaLabel="Bank filter"
        />
      </div>

      <div className="mt-2.5">
        <FilterPills
          options={categories as ("All Categories" | string)[]}
          value={categoryFilter ?? "All Categories"}
          onChange={(next) =>
            setCategory(next === "All Categories" ? null : next)
          }
          ariaLabel="Category filter"
        />
      </div>

      <section aria-labelledby="history-heading" className="mt-6">
        <h2 id="history-heading" className="sr-only">
          Transaction history
        </h2>
        {visible.length > 0 ? (
          <TransactionGroups
            transactions={visible}
            today={today}
            onSelect={setSelected}
          />
        ) : (
          <div className="flex flex-col items-center bg-white px-4 py-12 text-center">
            <p className="text-sm font-medium text-navy">
              No transactions found
            </p>
            <p className="mt-1 max-w-xs text-xs leading-5 text-muted">
              Nothing matches your search and filters. Try clearing the
              search or widening the date range.
            </p>
          </div>
        )}

        {hasMore && (
          <div className="mt-5 text-center">
            <button
              type="button"
              onClick={() => setPage((p) => p + 1)}
              className="inline-flex min-h-[36px] items-center gap-1.5 rounded-md px-4 text-sm font-semibold text-indigo transition-colors hover:bg-indigo/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
            >
              Load More
              <ChevronDown size={14} strokeWidth={2} />
            </button>
          </div>
        )}
      </section>

      {filtered.length > 0 && (
        <p className="mt-3 text-center text-xs text-muted" aria-live="polite">
          Showing {visible.length} of {filtered.length} transactions
        </p>
      )}

      <TransactionDetailModal
        transaction={selected}
        today={today}
        onClose={() => setSelected(null)}
      />
    </>
  );

  if (embedded) {
    return content;
  }

  return (
    <div className="min-h-dvh bg-canvas pb-24 md:pb-8">
      <AppHeader onNotifications={() => {}} />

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
