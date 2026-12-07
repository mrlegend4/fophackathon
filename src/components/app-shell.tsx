"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import {
  BellIcon,
  ChevronDownIcon,
  ClockIcon,
  SunIcon,
  BarChartIcon,
  BankIcon,
  WalletIcon,
} from "@/components/icons";

const NAV_ITEMS = [
  { id: "today", label: "Today", href: "/", icon: SunIcon },
  { id: "check", label: "Check", href: "/check", icon: WalletIcon },
  { id: "money", label: "Money", href: "/money", icon: BarChartIcon },
  { id: "commitments", label: "Commitments", href: "/commitments", icon: ClockIcon },
  { id: "accounts", label: "Accounts", href: "/accounts", icon: BankIcon },
];

export function AppHeader({ onNotifications }: { onNotifications: () => void }) {
  const pathname = usePathname();

  return (
    <header className="sticky top-0 z-30 border-b border-line bg-white/95 backdrop-blur-sm">
      <div className="mx-auto flex h-14 max-w-5xl items-center justify-between px-4 sm:px-8">
        <div className="flex items-center gap-2.5">
          <span
            aria-hidden="true"
            className="flex h-8 w-8 items-center justify-center bg-indigo"
            style={{ clipPath: "polygon(25% 0, 75% 0, 100% 50%, 75% 100%, 25% 100%, 0 50%)" }}
          >
            <span className="text-sm font-bold text-white">C</span>
          </span>
          <span className="hidden text-base font-semibold text-navy sm:inline">
            CommitWise
          </span>
        </div>

        {/* Desktop navigation: the four pages, active state via pathname. */}
        <nav aria-label="Primary" className="hidden items-center gap-1 md:flex">
          {NAV_ITEMS.map(({ id, label, href, icon: Icon }) => {
            const isActive = pathname === href;
            return (
              <Link
                key={id}
                href={href}
                aria-current={isActive ? "page" : undefined}
                className={`flex min-h-[36px] items-center gap-1.5 rounded-md px-3 text-sm font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo ${
                  isActive
                    ? "bg-indigo/10 text-indigo-pressed"
                    : "text-muted hover:bg-faint hover:text-navy"
                }`}
              >
                <Icon size={16} />
                {label}
              </Link>
            );
          })}
        </nav>

        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={onNotifications}
            aria-label="Notifications"
            className="relative flex h-10 w-10 items-center justify-center rounded-md text-navy transition-colors hover:bg-faint focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
          >
            <BellIcon size={20} />
            <span className="absolute right-2 top-2 h-2 w-2 rounded-full border border-white bg-[#E25950]" />
          </button>
          <button
            type="button"
            aria-label="Account menu"
            className="flex h-10 items-center gap-1.5 rounded-md pl-2 pr-1 transition-colors hover:bg-faint focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
          >
            <span
              aria-hidden="true"
              className="flex h-8 w-8 items-center justify-center rounded-full bg-line-strong text-xs font-semibold text-navy"
            >
              JY
            </span>
            <ChevronDownIcon size={14} className="hidden text-muted sm:block" />
          </button>
        </div>
      </div>
    </header>
  );
}

// Mobile bottom navigation: the same five pages.
export function BottomNav({ active }: { active: string }) {
  return (
    <nav
      aria-label="Primary"
      className="fixed inset-x-0 bottom-0 z-30 border-t border-line bg-white pb-[env(safe-area-inset-bottom)] md:hidden"
    >
      <ul className="mx-auto grid max-w-md grid-cols-5">
        {NAV_ITEMS.map(({ id, label, href, icon: Icon }) => {
          const isActive = id === active;
          const classes = `flex min-h-[56px] flex-col items-center justify-center gap-1 text-[11px] font-medium transition-colors ${
            isActive ? "text-indigo" : "cursor-pointer text-muted hover:text-navy"
          }`;
          return (
            <li key={id}>
              <Link href={href} aria-current={isActive ? "page" : undefined} className={classes}>
                <Icon size={20} />
                {label}
              </Link>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
