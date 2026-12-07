import { FINANCIALS } from "../data/mock-financials";
import { formatRm } from "@/lib/format";
import { BankIcon, TrendingUpIcon, TrendingDownIcon, LockIcon } from "@/components/icons";

export function FinancialSummary() {
  const cards = [
    {
      label: "Combined bank balance",
      value: formatRm(FINANCIALS.combinedBalance),
      icon: BankIcon,
      iconClass: "bg-indigo/10 text-indigo-pressed",
    },
    {
      label: "Monthly income",
      value: formatRm(FINANCIALS.monthlyIncome),
      icon: TrendingUpIcon,
      iconClass: "bg-[#1DB954]/10 text-[#0E6E3C]",
    },
    {
      label: "Monthly expenses",
      value: formatRm(FINANCIALS.monthlyExpenses),
      icon: TrendingDownIcon,
      iconClass: "bg-[#E25950]/10 text-[#B3261E]",
    },
    {
      label: "Total commitments",
      value: formatRm(FINANCIALS.totalCommitments),
      icon: LockIcon,
      iconClass: "bg-indigo/10 text-indigo-pressed",
    },
  ];

  return (
    <section aria-label="Financial summary" className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-4">
      {cards.map(({ label, value, icon: Icon, iconClass }) => (
        <div key={label} className="rounded-xl border border-line bg-white p-4">
          <span className={`flex h-8 w-8 items-center justify-center rounded-lg ${iconClass}`}>
            <Icon size={16} />
          </span>
          <p className="mt-3 text-lg font-semibold tabular-nums tracking-tight text-navy sm:text-xl">
            {value}
          </p>
          <p className="mt-1 text-xs text-muted">{label}</p>
        </div>
      ))}
    </section>
  );
}
