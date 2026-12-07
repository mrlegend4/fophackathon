import { deriveInsights } from "../data/mock-financials";
import { formatRm, formatRmCompact } from "@/lib/format";
import { InfoIcon } from "@/components/icons";

export function FinancialInsights() {
  const insights = deriveInsights();

  const items = [
    {
      text: `${insights.commitmentRatio.toFixed(1)}% of monthly income goes towards financial commitments.`,
    },
    {
      text: `${formatRm(insights.disposable)} remaining after listed expenses and commitments.`,
    },
    {
      text: `Monthly expenses increased by ${insights.expenseGrowth.toFixed(0)}%.`,
    },
    {
      text: `Largest spending category: ${insights.topCategory} (${formatRmCompact(insights.topCategoryAmount)}).`,
    },
  ];

  return (
    <section
      aria-labelledby="insights-heading"
      className="rounded-xl border border-line bg-white"
    >
      <h2 id="insights-heading" className="border-b border-line px-5 py-4 text-sm font-semibold text-navy">
        Financial Insights
      </h2>
      <ul className="divide-y divide-line">
        {items.map((item) => (
          <li key={item.text} className="flex items-start gap-3 px-5 py-3.5">
            <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-indigo/10 text-indigo-pressed">
              <InfoIcon size={12} />
            </span>
            <p className="text-sm leading-5 text-navy">{item.text}</p>
          </li>
        ))}
      </ul>
    </section>
  );
}
