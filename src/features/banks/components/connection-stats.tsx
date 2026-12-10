import { BankIcon, CardIcon, InfoIcon } from "@/components/icons";

// Connection statistics from backend truth. The previous "Last sync"
// tile had no backend source (no synchronization exists) and is removed.
export function ConnectionStats({
  connected,
  accounts,
  accountsWithBalance,
}: {
  connected: number;
  accounts: number;
  accountsWithBalance: number;
}) {
  const items = [
    { icon: BankIcon, value: `${connected}`, label: "Connected accounts" },
    { icon: CardIcon, value: `${accounts}`, label: "All accounts" },
    { icon: InfoIcon, value: `${accountsWithBalance}`, label: "With balance" },
  ];

  return (
    <ul className="grid grid-cols-3 divide-x divide-line rounded-xl border border-line bg-white">
      {items.map(({ icon: Icon, value, label }) => (
        <li key={label} className="flex flex-col items-center gap-1.5 px-2 py-4 text-center">
          <Icon size={20} className="text-indigo-pressed" />
          <p className="text-sm font-semibold tabular-nums text-navy">{value}</p>
          <p className="text-[12px] text-muted">{label}</p>
        </li>
      ))}
    </ul>
  );
}
