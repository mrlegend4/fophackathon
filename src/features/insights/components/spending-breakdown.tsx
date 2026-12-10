import { formatRm, formatRmCompact } from "@/lib/format";

// One expense category from the Money Overview API: amount and the
// backend-computed percentage of total expenses.
export interface CategoryPoint {
  category: string;
  amount: number;
  percentage: number;
}

const RADIUS = 15.9155; // circumference = 100, so dash units equal percents

// Donut chart built from SVG circles: each category is a
// stroke-dasharray arc. The total sits in the hole. Categories can be
// made clickable (the Money page links a category to the filtered
// Transactions view). Percentages come from the backend (HALF_UP 2dp) —
// this component performs no financial arithmetic.
export function SpendingBreakdown({
  categories,
  onCategoryClick,
}: {
  categories: CategoryPoint[];
  onCategoryClick?: (category: string) => void;
}) {
  const total = categories.reduce((sum, c) => sum + c.amount, 0);

  // Arc offsets are computed from the backend percentages (display
  // geometry only — not a financial calculation). Accumulated without
  // reassignment: reduce over running totals.
  const arcs: (CategoryPoint & { offset: number })[] = [];
  categories.reduce((running, category) => {
    arcs.push({ ...category, offset: running });
    return running + category.percentage;
  }, 0);

  return (
    <section
      aria-labelledby="spending-heading"
      className="rounded-xl border border-line bg-white p-5"
    >
      <h2 id="spending-heading" className="text-sm font-semibold text-navy">
        Spending Breakdown
      </h2>
      <p className="mt-0.5 text-xs text-muted">
        All-time spending by category — actual expenses
      </p>

      {categories.length === 0 ? (
        <p className="mt-6 text-sm text-muted">
          No spending recorded yet — expense categories will appear here
          once your accounts have expense transactions.
        </p>
      ) : (
        <div className="mt-5 flex flex-col items-center gap-6 sm:flex-row sm:items-center sm:gap-8">
          <div className="relative shrink-0">
            <svg viewBox="0 0 42 42" role="img" aria-hidden="true" className="h-40 w-40 sm:h-44 sm:w-44">
              <circle cx="21" cy="21" r={RADIUS} fill="none" stroke="#F6F9FC" strokeWidth="5" />
              {arcs.map((arc, index) => (
                <circle
                  key={arc.category}
                  cx="21"
                  cy="21"
                  r={RADIUS}
                  fill="none"
                  stroke={CATEGORY_COLORS[index % CATEGORY_COLORS.length]}
                  strokeWidth="5"
                  strokeDasharray={`${arc.percentage} ${Math.max(0, 100 - arc.percentage)}`}
                  strokeDashoffset={-arc.offset}
                  pathLength={100}
                />
              ))}
            </svg>
            <div className="absolute inset-0 flex flex-col items-center justify-center">
              <p className="text-[12px] text-muted">Total spending</p>
              <p className="text-lg font-bold tabular-nums text-navy">
                {formatRmCompact(total)}
              </p>
            </div>
          </div>

          <ul className="w-full space-y-2.5">
            {arcs.map((category, index) => {
              const inner = (
                <>
                  <span
                    aria-hidden="true"
                    className="h-2.5 w-2.5 shrink-0 rounded-full"
                    style={{ backgroundColor: CATEGORY_COLORS[index % CATEGORY_COLORS.length] }}
                  />
                  <span className="min-w-0 flex-1 text-sm text-navy">
                    {category.category}
                  </span>
                  <span className="text-sm font-medium tabular-nums text-navy">
                    {formatRm(category.amount)}
                  </span>
                  <span className="w-10 text-right text-xs tabular-nums text-muted">
                    {category.percentage.toFixed(1)}%
                  </span>
                </>
              );
              return onCategoryClick ? (
                <li key={category.category}>
                  <button
                    type="button"
                    onClick={() => onCategoryClick(category.category)}
                    className="flex w-full items-center gap-3 rounded-md px-1 py-0.5 text-left transition-colors hover:bg-faint focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
                  >
                    {inner}
                  </button>
                </li>
              ) : (
                <li key={category.category} className="flex items-center gap-3">
                  {inner}
                </li>
              );
            })}
          </ul>
        </div>
      )}
    </section>
  );
}

// Consistent category colours, assigned in the backend's descending
// amount order (visual identity only).
const CATEGORY_COLORS = [
  "#635BFF",
  "#5851DB",
  "#0A2540",
  "#0E9F6E",
  "#8E8AF5",
  "#CD3D64",
];
