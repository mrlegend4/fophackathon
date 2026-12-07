"use client";

import Link from "next/link";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { useBanks } from "@/features/banks/lib/use-banks";
import { useOnboarding } from "@/features/banks/lib/use-onboarding";
import { OnboardingModal } from "@/features/banks/components/onboarding-modal";
import { SafeToSpend } from "./safe-to-spend";
import { TotalBalancePreview } from "./total-balance-preview";
import { NextPayday } from "./next-payday";
import { UpcomingCommitments } from "./upcoming-commitments";
import { ChevronRightIcon } from "@/components/icons";

// The main financial decision-making page: Safe to Spend is the hero,
// supported by the balance preview, payday and the next 7 days of
// commitments. Full bank management lives on Accounts; the purchase
// check form lives on the Check page.
export function Today() {
  const { banks } = useBanks();
  const connectedCount = banks.filter((bank) => bank.connection).length;
  const { showModal, skip } = useOnboarding(connectedCount > 0);

  return (
    <div className="min-h-dvh bg-canvas pb-24 md:pb-8">
      <AppHeader onNotifications={() => {}} />

      <main className="mx-auto max-w-5xl px-4 py-6 sm:px-8 sm:py-8">
        <h1 className="text-xl font-bold tracking-tight text-navy sm:text-2xl">
          Today
        </h1>
        <p className="mt-1 text-sm text-muted">
          Your money, at a glance for the day.
        </p>

        <div className="mt-6 flex flex-col gap-4 lg:grid lg:grid-cols-3 lg:gap-5">
          <div className="flex flex-col gap-4 lg:col-span-2 lg:gap-5">
            <SafeToSpend connectedBanks={connectedCount} />
            {connectedCount > 0 && <TotalBalancePreview banks={banks} />}
            <PurchaseCheckShortcut />
          </div>
          <div className="flex flex-col gap-4 lg:col-span-1">
            <NextPayday />
            <UpcomingCommitments />
          </div>
        </div>
      </main>

      <BottomNav active="today" />

      <OnboardingModal open={showModal} onSkip={skip} />
    </div>
  );
}

// Compact shortcut to the full Check page; the heavy form lives there,
// not here.
function PurchaseCheckShortcut() {
  return (
    <Link
      href="/check"
      className="flex items-center justify-between gap-3 rounded-xl border border-line bg-white p-5 transition-colors hover:border-line-strong focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
    >
      <div>
        <p className="text-sm font-semibold text-navy">
          Planning to buy something?
        </p>
        <p className="mt-0.5 text-xs text-muted">
          Check how a purchase affects your safe-to-spend amount.
        </p>
      </div>
      <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-indigo/10 text-indigo-pressed">
        <ChevronRightIcon size={16} />
      </span>
    </Link>
  );
}
