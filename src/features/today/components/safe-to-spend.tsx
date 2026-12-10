"use client";

import { useState } from "react";
import { formatRm } from "@/lib/format";
import { ChevronDownIcon, ChevronRightIcon } from "@/components/icons";
import {
  useReserveSettings,
  type ReserveSettings,
} from "../lib/reserve-settings";
import { useSafeToSpend } from "../lib/use-safe-to-spend";
import { ReserveSettingsModal } from "./reserve-settings-modal";

interface SafeToSpendProps {
  connectedBanks: number;
}

// The hero of the Today page: the single most visually dominant element.
// The number comes from the Java Safe to Spend engine (GET /api/safetospend)
// â€” every displayed figure is a backend value, never recalculated here.
// Loading, configuration-required and network-error states are explicit;
// no mock fallback. A compact reserve section carries the user's persisted
// buffer setting, and a successful settings save refreshes the calculation.
export function SafeToSpend({}: SafeToSpendProps) {
  const [showMath, setShowMath] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const {
    settings,
    setMinimumSafetyBuffer,
    saveSettings,
    saving: settingsSaving,
    loading: settingsLoading,
  } = useReserveSettings();
  const { data, loading, configError, error, refresh } = useSafeToSpend();

  // Persisted save: returns the saveSettings promise so the modal awaits
  // the full PUT â€” it closes only after the backend confirms success and
  // stays open (with the error shown) when the PUT fails. After a
  // successful save the Safe to Spend calculation refreshes so the new
  // buffer is reflected.
  const handleSaveSettings = (next: ReserveSettings) => {
    setMinimumSafetyBuffer(next.minimumSafetyBuffer);
    return saveSettings(next).then(() => {
      refresh();
    });
  };

  const openSettings = () => setSettingsOpen(true);

  return (
    <section
      aria-labelledby="safe-to-spend-heading"
      className="hero-gradient rounded-xl border border-[#123B66] p-5 text-white sm:p-6"
    >
      <h2
        id="safe-to-spend-heading"
        className="text-xs font-semibold uppercase tracking-widest text-white/80"
      >
        Safe to spend today
      </h2>

      {loading ? (
        <p className="mt-4 text-3xl font-bold tabular-nums text-white/80">
          Calculating…
        </p>
      ) : data ? (
        <>
          <p className="mt-3 text-4xl font-bold leading-none tabular-nums tracking-tight text-white sm:text-5xl">
            {formatRm(data.dailySafeToSpend)}
          </p>
          {data.overCommitted && (
            <p className="mt-2 text-sm font-medium text-[#F4A2AA]">
              You are over-committed: upcoming commitments and your safety
              buffer exceed your available balance.
            </p>
          )}
        </>
      ) : configError ? (
        <ConfigErrorNotice code={configError.code} message={configError.message} onOpenSettings={openSettings} />
      ) : (
        <div className="mt-3">
          <p className="text-sm text-[#F4A2AA]">Safe to Spend is unavailable right now.</p>
          <p className="mt-1 text-xs leading-5 text-white/80">{error}</p>
          <button
            type="button"
            onClick={refresh}
            className="mt-3 inline-flex min-h-[44px] items-center rounded-full border border-white/40 bg-white/10 px-4 text-xs font-semibold text-white transition-colors hover:bg-white/20 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white"
          >
            Try again
          </button>
        </div>
      )}

      {/* Compact reserve preferences: the user's persisted buffer.
          Translucent white strip on the navy hero, so the settings stay
          part of the hero's one look. */}
      <div className="mt-5 rounded-lg border border-white/20 bg-white/10 px-4 py-3.5">
        {settingsLoading ? (
          <p className="text-xs text-white/80">Loading your reserve settings…</p>
        ) : settings.minimumSafetyBuffer === null ? (
          <div className="flex flex-col gap-2.5 sm:flex-row sm:items-center sm:justify-between">
            <p className="text-xs leading-5 text-white/90">
              <span className="font-semibold text-white">
                No minimum safety buffer set.
              </span>{" "}
              The minimum you want to keep untouched for financial
              security — required before Safe to Spend can be calculated.
            </p>
            <button
              type="button"
              onClick={openSettings}
              className="inline-flex min-h-[44px] shrink-0 items-center rounded-full border border-white/40 bg-white/10 px-4 text-xs font-semibold text-white transition-colors hover:bg-white/20 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white"
            >
              Set buffer
            </button>
          </div>
        ) : (
          <div className="flex flex-col gap-2.5 sm:flex-row sm:items-center sm:justify-between">
            <dl className="flex flex-wrap items-center gap-x-5 gap-y-1 text-xs">
              <div className="flex items-center gap-1.5">
                <dt className="text-white/80">Minimum safety buffer</dt>
                <dd className="font-semibold tabular-nums text-white">
                  {formatRm(settings.minimumSafetyBuffer)}
                </dd>
              </div>
            </dl>
            <button
              type="button"
              onClick={openSettings}
              className="inline-flex min-h-[44px] shrink-0 items-center rounded-full border border-white/40 bg-white/10 px-4 text-xs font-semibold text-white transition-colors hover:bg-white/20 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white"
            >
              Edit
            </button>
          </div>
        )}
      </div>

      {/* Expandable calculation explanation: the actual inputs the Java
          engine used (B, C, S, D). Nothing is recalculated here. */}
      {data && (
        <>
          <button
            type="button"
            onClick={() => setShowMath((open) => !open)}
            aria-expanded={showMath}
            aria-controls="safe-to-spend-math"
            className="mt-4 inline-flex min-h-[36px] items-center gap-1 text-sm font-semibold text-white transition-colors hover:text-white/80 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white"
          >
            {showMath ? "Hide" : "How this is calculated"}
            {showMath ? (
              <ChevronDownIcon size={14} />
            ) : (
              <ChevronRightIcon size={14} />
            )}
          </button>
          {showMath && (
            <div id="safe-to-spend-math" className="mt-2 rounded-lg bg-white/10 p-4">
              <p className="text-xs leading-5 text-white/90">
                Daily safe to spend = (balance − upcoming commitments −
                minimum safety buffer) ÷ days until payday, calculated by the
                CommitWise engine on {data.asOf}:
              </p>
              <dl className="mt-2 grid grid-cols-2 gap-x-4 gap-y-1.5 text-xs">
                <div className="flex items-center justify-between gap-2">
                  <dt className="text-white/80">Balance (B)</dt>
                  <dd className="font-semibold tabular-nums text-white">
                    {formatRm(data.startingBalance)}
                  </dd>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <dt className="text-white/80">Commitments (C)</dt>
                  <dd className="font-semibold tabular-nums text-white">
                    {formatRm(data.upcomingCommitments)}
                  </dd>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <dt className="text-white/80">Safety buffer (S)</dt>
                  <dd className="font-semibold tabular-nums text-white">
                    {formatRm(data.minimumSafetyBuffer)}
                  </dd>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <dt className="text-white/80">Days to payday (D)</dt>
                  <dd className="font-semibold tabular-nums text-white">
                    {data.daysUntilNextPayday}
                  </dd>
                </div>
              </dl>
              <p className="mt-2 text-xs leading-5 text-white/80">
                {data.connectedAccountCount} connected account
                {data.connectedAccountCount === 1 ? "" : "s"}
                {" · "}
                {data.eligibleSalaryCount} eligible salar
                {data.eligibleSalaryCount === 1 ? "y" : "ies"}
                {" · "}Next payday {data.nextPayday}
              </p>
            </div>
          )}
        </>
      )}

      <ReserveSettingsModal
        open={settingsOpen}
        onClose={() => setSettingsOpen(false)}
        settings={settings}
        loading={settingsLoading}
        saving={settingsSaving}
        onSave={handleSaveSettings}
      />
    </section>
  );
}

/** Honest configuration-required notice: explains the actual action each
 *  422 code needs instead of showing a fabricated number. */
function ConfigErrorNotice({
  code,
  message,
  onOpenSettings,
}: {
  code: string;
  message: string;
  onOpenSettings: () => void;
}) {
  return (
    <div className="mt-3">
      <p className="text-2xl font-bold tracking-tight text-white">
        Complete your setup to see your number
      </p>
      <p className="mt-3 text-sm leading-6 text-white/90">{message}</p>
      {code === "SETTINGS_REQUIRED" ? (
        <button
          type="button"
          onClick={onOpenSettings}
          className="mt-4 inline-flex min-h-[36px] items-center rounded-md bg-white px-4 text-sm font-semibold text-[#123B66] transition-colors hover:bg-[#E8F0FA] active:bg-[#D6E5F7] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white"
        >
          Set your minimum safety buffer
        </button>
      ) : (
        <p className="mt-2 text-xs leading-5 text-white/80">
          {code === "NO_CONNECTED_ACCOUNTS" &&
            "Connect a bank account on the Accounts page, then come back."}
          {code === "ACCOUNT_BALANCE_MISSING" &&
            "One of your connected accounts has no balance configured yet."}
          {code === "INCOME_REQUIRED" &&
            "Run salary detection on the Commitments page so your payday can be identified."}
          {code === "PAYDAY_STALE" &&
            "Your confirmed salary's payday has passed â€” re-run salary detection to refresh it."}
          {code === "COMMITMENT_SCHEDULE_STALE" &&
            "One of your commitments has an overdue or missing next due date â€” update its schedule on the Commitments page."}
        </p>
      )}
    </div>
  );
}

