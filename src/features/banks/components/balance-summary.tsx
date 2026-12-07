import { formatRm } from "../lib/format";
import { TrendingUpIcon, WalletIcon } from "@/components/icons";

export function BalanceSummary({
  total,
  deltaPercent,
  trend,
}: {
  total: number;
  deltaPercent: number;
  trend: number[];
}) {
  // The polyline is drawn in a fixed 100x32 viewBox with points packed to
  // the series' own min/max, so no external chart library is needed.
  const min = Math.min(...trend);
  const max = Math.max(...trend);
  const points = trend
    .map((value, index) => {
      const x = (index / (trend.length - 1)) * 100;
      const y = 30 - ((value - min) / (max - min)) * 26;
      return `${x.toFixed(1)},${y.toFixed(1)}`;
    })
    .join(" ");

  return (
    <section
      aria-labelledby="total-balance-heading"
      className="rounded-xl border border-line bg-white p-5"
    >
      <div className="flex items-start justify-between gap-4">
        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-2.5">
            <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-indigo/10 text-indigo-pressed">
              <WalletIcon size={18} />
            </span>
            <h2
              id="total-balance-heading"
              className="text-sm font-medium text-muted"
            >
              Total connected balance
            </h2>
          </div>
          <p className="mt-3 text-[32px] font-bold leading-none tracking-tight text-navy">
            {formatRm(total)}
          </p>
          <p className="mt-2.5 inline-flex items-center gap-1.5 text-xs font-medium text-[#0E6E3C]">
            <TrendingUpIcon size={13} />
            +{deltaPercent}% vs last month
          </p>
        </div>
        <svg
          viewBox="0 0 100 32"
          preserveAspectRatio="none"
          aria-hidden="true"
          className="h-16 w-24 shrink sm:w-36"
        >
          <polyline
            points={points}
            fill="none"
            stroke="#635BFF"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
            vectorEffect="non-scaling-stroke"
          />
        </svg>
      </div>
    </section>
  );
}
