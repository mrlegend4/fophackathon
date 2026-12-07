import {
  CalendarDays,
  CheckCircle2,
  TrendingUp,
  Sparkles,
  Info,
} from "lucide-react";
import { formatRmCompact } from "@/lib/format";

interface CommitmentSummaryProps {
  monthlyTotal: number;
  activeCount: number;
  upcomingThisMonth: number;
  detectedCount: number;
}

export function CommitmentSummary({
  monthlyTotal,
  activeCount,
  upcomingThisMonth,
  detectedCount,
}: CommitmentSummaryProps) {
  const cards = [
    {
      label: "Monthly Commitments",
      value: formatRmCompact(monthlyTotal),
      icon: CalendarDays,
      iconClass: "bg-indigo/10 text-indigo-pressed",
    },
    {
      label: "Active Commitments",
      value: `${activeCount}`,
      icon: CheckCircle2,
      iconClass: "bg-[#0E9F6E]/10 text-[#0E9F6E]",
    },    {
      label: "Upcoming This Month",
      value: formatRmCompact(upcomingThisMonth),
      icon: TrendingUp,
      iconClass: "bg-indigo/10 text-indigo-pressed",
    },
    {
      label: "Auto-Detected",
      value: `${detectedCount}`,
      icon: Sparkles,
      iconClass: "bg-indigo/10 text-indigo-pressed",
    },
  ];

  return (
    <section
      aria-label="Commitment summary"
      className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-4"
    >
      {cards.map(({ label, value, icon: Icon, iconClass }) => (
        <div key={label} className="rounded-xl border border-line bg-white p-4">
          <span className={`flex h-8 w-8 items-center justify-center rounded-lg ${iconClass}`}>
            <Icon size={16} strokeWidth={1.8} />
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

export function DetectionInfoTip() {
  return (
    <span className="group relative inline-flex">
      <span
        tabIndex={0}
        role="button"
        aria-label="Detected payments are suggestions identified from transaction history and require your confirmation. They may not be outstanding debts."
        className="flex h-5 w-5 items-center justify-center rounded-full text-muted transition-colors hover:text-navy focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
      >
        <Info size={13} strokeWidth={2} />
      </span>
      <span
        role="tooltip"
        className="pointer-events-none absolute bottom-full left-1/2 z-20 mb-2 hidden w-56 -translate-x-1/2 rounded-lg bg-navy px-3 py-2 text-[11px] font-normal leading-4 text-white group-hover:block group-focus-within:block"
      >
        Detected payments are suggestions from your transaction history and
        need your confirmation. They are not necessarily outstanding debts.
      </span>
    </span>
  );
}
