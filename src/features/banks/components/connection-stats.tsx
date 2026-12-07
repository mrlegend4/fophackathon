import { BankIcon, CardIcon, ClockIcon } from "@/components/icons";
import { RelativeTime } from "./relative-time";

export function ConnectionStats({
  connected,
  total,
  accountCount,
  lastSyncedAt,
}: {
  connected: number;
  total: number;
  accountCount: number;
  lastSyncedAt: string | null;
}) {
  const items = [
    { icon: BankIcon, value: `${connected} / ${total}`, label: "Connected banks" },
    { icon: CardIcon, value: `${accountCount}`, label: "Accounts" },
    {
      icon: ClockIcon,
      value: lastSyncedAt ? <RelativeTime iso={lastSyncedAt} /> : "Never",
      label: "Last sync",
      live: true,
    },
  ];

  return (
    <ul className="grid grid-cols-3 divide-x divide-line rounded-xl border border-line bg-white">
      {items.map(({ icon: Icon, value, label }) => (
        <li key={label} className="flex flex-col items-center gap-1.5 px-2 py-4 text-center">
          <Icon size={20} className="text-indigo-pressed" />
          <p className="text-sm font-semibold text-navy">{value}</p>
          <p className="text-[11px] text-muted">{label}</p>
        </li>
      ))}
    </ul>
  );
}
