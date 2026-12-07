import { SPENDING_CATEGORIES } from "../data/mock-financials";
import { formatRm, formatRmCompact } from "@/lib/format";

// Donut chart built from SVG circles: each category is a stroke-dasharray
// arc. The total sits in the hole. Categories can be made clickable (the
// Money page links a category to the filtered Transactions view).
export function SpendingBreakdown({
  onCategoryClick,
}: {
  onCategoryClick?: (category: string) => void;
} = {}) {
  const total = SPENDING_CATEGORIES.reduce((sum, c) => sum + c.amount, 0);
  const RADIUS = 15.9155; // circumference = 100, so dash units equal percents

  const arcs = SPENDING_CATEGORIES.map((category, index, all) => {
    const percent = (category.amount / total) * 100;
    const offset = all
      .slice(0, index)
      .reduce((sum, c) => sum + c.amount / total * 100, 0);
    return { ...category, percent, offset };
  });

  return (
    <section
      aria-labelledby="spending-heading"
      className="rounded-xl border border-line bg-white p-5"
    >
      <h2 id="spending-heading" className="text-sm font-semibold text-navy">
        Spending Breakdown
      </h2>
      <p className="mt-0.5 text-xs text-muted">Where your money went this month</p>

      <div className="mt-5 flex flex-col items-center gap-6 sm:flex-row sm:items-center sm:gap-8">
        <div className="relative shrink-0">
          <svg viewBox="0 0 42 42" role="img" aria-hidden="true" className="h-40 w-40 sm:h-44 sm:w-44">
            <circle cx="21" cy="21" r={RADIUS} fill="none" stroke="#F6F9FC" strokeWidth="5" />
            {arcs.map((arc) => (
              <circle
                key={arc.name}
                cx="21"
                cy="21"
                r={RADIUS}
                fill="none"
                stroke={arc.color}
                strokeWidth="5"
                strokeDasharray={`${arc.percent} ${100 - arc.percent}`}
                strokeDashoffset={-arc.offset}
                pathLength={100}
              />
            ))}
          </svg>
          <div className="absolute inset-0 flex flex-col items-center justify-center">
            <p className="text-[11px] text-muted">Total spending</p>
            <p className="text-lg font-bold tabular-nums text-navy">
              {formatRmCompact(total)}
            </p>
          </div>
        </div>

        <ul className="w-full space-y-2.5">
          {arcs.map((category) => {
            const inner = (
              <>
                <span
                  aria-hidden="true"
                  className="h-2.5 w-2.5 shrink-0 rounded-full"
                  style={{ backgroundColor: category.color }}
                />
                <span className="min-w-0 flex-1 text-sm text-navy">
                  {category.name}
                </span>
                <span className="text-sm font-medium tabular-nums text-navy">
                  {formatRm(category.amount)}
                </span>
                <span className="w-10 text-right text-xs tabular-nums text-muted">
                  {category.percent.toFixed(1)}%
                </span>
              </>
            );
            return onCategoryClick ? (
              <li key={category.name}>
                <button
                  type="button"
                  onClick={() => onCategoryClick(category.name)}
                  className="flex w-full items-center gap-3 rounded-md px-1 py-0.5 text-left transition-colors hover:bg-faint focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
                >
                  {inner}
                </button>
              </li>
            ) : (
              <li key={category.name} className="flex items-center gap-3">
                {inner}
              </li>
            );
          })}
        </ul>
      </div>
    </section>
  );
}
