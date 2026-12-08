"use client";

import { useState, type FormEvent } from "react";
import { Modal } from "@/components/modal";
import { Button } from "@/components/button";
import { formatRm } from "@/lib/format";
import { XIcon } from "@/components/icons";
import {
  parseRmAmount,
  type ReserveSettings,
} from "../lib/reserve-settings";

interface ReserveSettingsModalProps {
  open: boolean;
  onClose: () => void;
  settings: ReserveSettings;
  /** True while the initial settings load is in flight. */
  loading: boolean;
  /** True while a save is in flight (disables submission). */
  saving: boolean;
  /** Sync (local update) or async (persisted) save handler; async is
   *  awaited and its failure keeps the modal open. */
  onSave: (next: ReserveSettings) => void | Promise<void>;
}

/**
 * Edit modal for the reserve settings, persisted via the user-settings
 * API. Explains the difference between the two settings: the buffer is
 * the minimum reserve for the user's overall finances (S in the Safe to
 * Spend formula, required); the savings goal is money they hope to set
 * aside across a month (optional, never a substitute). The modal stays
 * open on a failed save and shows the backend's message; it closes only
 * after a successful save. Submission is disabled while saving to
 * prevent duplicate requests.
 */
export function ReserveSettingsModal({
  open,
  onClose,
  settings,
  loading,
  saving,
  onSave,
}: ReserveSettingsModalProps) {
  return (
    <Modal open={open} onClose={onClose} title="Reserve settings">
      {open && (
        <>
          <div className="flex items-start justify-between gap-3 border-b border-line px-5 py-4">
            <div>
              <h2 className="text-base font-semibold text-navy">
                Reserve settings
              </h2>
              <p className="text-xs text-muted">
                Your preferences for the safe-to-spend calculation.
              </p>
            </div>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close reserve settings"
              className="flex h-9 w-9 items-center justify-center rounded-md text-muted transition-colors hover:bg-faint hover:text-navy focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
            >
              <XIcon size={18} />
            </button>
          </div>
          <ReserveSettingsForm
            key="reserve-settings-form"
            settings={settings}
            loading={loading}
            saving={saving}
            onCancel={onClose}
            onSave={onSave}
          />
        </>
      )}
    </Modal>
  );
}

function ReserveSettingsForm({
  settings,
  loading,
  saving,
  onCancel,
  onSave,
}: {
  settings: ReserveSettings;
  loading: boolean;
  saving: boolean;
  onCancel: () => void;
  onSave: (next: ReserveSettings) => void | Promise<void>;
}) {
  const [bufferValue, setBufferValue] = useState(
    settings.minimumSafetyBuffer === null
      ? ""
      : settings.minimumSafetyBuffer.toString()
  );
  const [goalValue, setGoalValue] = useState(
    settings.monthlySavingsGoal === null
      ? ""
      : settings.monthlySavingsGoal.toString()
  );
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (saving) return; // guard against duplicate submissions
    // Minimum Safety Buffer is the required core setting; the backend
    // rejects a null buffer, so an empty field is surfaced as a save
    // error instead of a doomed round trip.
    let minimumSafetyBuffer: number | null = null;
    if (bufferValue.trim() !== "") {
      const buffer = parseRmAmount(bufferValue);
      if (!buffer.ok) {
        setError(`Minimum safety buffer: ${buffer.error}`);
        return;
      }
      minimumSafetyBuffer = buffer.amount;
    }
    // Monthly Savings Goal is optional: empty means skipped.
    let monthlySavingsGoal: number | null = null;
    if (goalValue.trim() !== "") {
      const goal = parseRmAmount(goalValue);
      if (!goal.ok) {
        setError(`Monthly savings goal: ${goal.error}`);
        return;
      }
      monthlySavingsGoal = goal.amount;
    }
    setError(null);
    try {
      // Stays open and shows the error when the backend rejects the save;
      // the saved state only changes after success (the hook owns that).
      await onSave({ minimumSafetyBuffer, monthlySavingsGoal });
      onCancel(); // close only after a successful save
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Could not save your settings. Please try again."
      );
    }
  };

  return (
    <form onSubmit={handleSubmit} className="px-5 py-4" noValidate>
      {loading ? (
        <p className="py-6 text-center text-sm text-muted">
          Loading your reserve settings…
        </p>
      ) : (
        <>
          {/* Minimum Safety Buffer */}
          <div>
            <label
              htmlFor="reserve-buffer-input"
              className="block text-xs font-medium text-[#425466]"
            >
              Minimum safety buffer
            </label>
            <p className="mt-0.5 text-xs leading-5 text-muted">
              The minimum amount of money you want to keep untouched for
              financial security. This is a reserve for your overall
              finances — not a separate reserve for every bank account.
            </p>
            <input
              id="reserve-buffer-input"
              type="text"
              inputMode="decimal"
              value={bufferValue}
              onChange={(event) => setBufferValue(event.target.value)}
              placeholder="e.g. 500"
              aria-describedby="reserve-buffer-help"
              className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm tabular-nums text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo sm:w-48"
            />
            <p id="reserve-buffer-help" className="mt-1.5 text-xs text-muted">
              {settings.minimumSafetyBuffer !== null
                ? `Currently ${formatRm(settings.minimumSafetyBuffer)}. `
                : "Not set yet. "}
              Required for the safe-to-spend calculation.
            </p>
          </div>

          {/* Monthly Savings Goal — visually distinct: separated, optional. */}
          <div className="mt-5 border-t border-line pt-5">
            <div className="flex items-center gap-2">
              <label
                htmlFor="reserve-goal-input"
                className="block text-xs font-medium text-[#425466]"
              >
                Monthly savings goal
              </label>
              <span className="inline-flex items-center rounded-full bg-faint px-2 py-0.5 text-[11px] font-medium text-muted">
                Optional
              </span>
            </div>
            <p className="mt-0.5 text-xs leading-5 text-muted">
              How much you aim to save each month — money you hope to set
              aside, not a minimum you must keep. Different from the safety
              buffer above.
            </p>
            <input
              id="reserve-goal-input"
              type="text"
              inputMode="decimal"
              value={goalValue}
              onChange={(event) => setGoalValue(event.target.value)}
              placeholder="e.g. 300"
              className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm tabular-nums text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo sm:w-48"
            />
            <p className="mt-1.5 text-xs text-muted">
              {settings.monthlySavingsGoal !== null
                ? `Currently ${formatRm(settings.monthlySavingsGoal)}. `
                : "Skipped — safe to spend works without it. "}
              Leave empty to skip.
            </p>
          </div>

          {error && (
            <p role="alert" className="mt-4 text-sm text-[#CD3D64]">
              {error}
            </p>
          )}

          <div className="mt-5 flex items-center justify-end gap-2.5">
            <Button
              variant="secondary"
              type="button"
              onClick={onCancel}
              disabled={saving}
            >
              Cancel
            </Button>
            <Button variant="primary" type="submit" disabled={saving}>
              {saving ? "Saving…" : "Save settings"}
            </Button>
          </div>

          <p className="mt-4 text-xs leading-5 text-muted">
            Settings are saved to your CommitWise account and applied to
            the safe-to-spend calculation.
          </p>
        </>
      )}
    </form>
  );
}
