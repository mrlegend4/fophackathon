"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import {
  ClockIcon,
  SunIcon,
  BarChartIcon,
  BankIcon,
  WalletIcon,
} from "@/components/icons";
import { initUserContext } from "@/lib/user-context";

// Restore the persisted user context (demo default) exactly once per
// browser session, before any feature fetches. Safe on every page that
// mounts the shell; a no-op after the first call.
let contextInitialised = false;
if (typeof window !== "undefined" && !contextInitialised) {
  contextInitialised = true;
  initUserContext();
}

const NAV_ITEMS = [
  { id: "today", label: "Today", href: "/", icon: SunIcon },
  { id: "check", label: "Check", href: "/check", icon: WalletIcon },
  { id: "money", label: "Money", href: "/money", icon: BarChartIcon },
  { id: "commitments", label: "Commitments", href: "/commitments", icon: ClockIcon },
  { id: "accounts", label: "Accounts", href: "/accounts", icon: BankIcon },
];

// Desktop-only top navigation. Mobile navigates through BottomNav: the
// header is hidden below md, so no logo, bell or avatar occupies the
// phone viewport. The old notifications bell and account menu were
// non-functional placeholders and are removed entirely.
export function AppHeader() {
  const pathname = usePathname();

  return (
    <header className="sticky top-0 z-30 hidden border-b border-line bg-white/95 backdrop-blur-sm md:block">
      <div className="mx-auto flex h-14 max-w-5xl items-center justify-between px-4 sm:px-8">
        <div className="flex items-center gap-2.5">
          <span
            aria-hidden="true"
            className="flex h-8 w-8 items-center justify-center bg-indigo"
            style={{ clipPath: "polygon(25% 0, 75% 0, 100% 50%, 75% 100%, 25% 100%, 0 50%)" }}
          >
            <span className="text-sm font-bold text-white">C</span>
          </span>
          <span className="text-base font-semibold text-navy">CommitWise</span>
        </div>

        <nav aria-label="Primary" className="flex items-center gap-1">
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
      </div>
    </header>
  );
}

// Mobile bottom navigation: the same five pages — the primary mobile
// navigation at every viewport below md.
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
