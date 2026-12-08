"use client";

import { useCallback, useEffect, useState } from "react";
import {
  ApiError,
  fetchUserSettings,
  updateUserSettings,
} from "@/features/safetospend/lib/api";

// Reserve settings for Safe to Spend, persisted through the real
// user-settings API (GET on mount, PUT on save). minimumSafetyBuffer is
// the minimum reserve the user wants untouched overall — S in the Daily
// Safe to Spend formula and required by the engine. monthlySavingsGoal is
// a separate, optional monthly target; it never substitutes for the
// buffer. All financial calculation stays in the Java backend; these
// values change no displayed financial figure on the frontend.

export interface ReserveSettings {
  /** RM the user wants to keep untouched overall (not per account). Null
   *  until the user sets one — never silently defaulted. */
  minimumSafetyBuffer: number | null;
  /** RM the user aims to save each month. Optional: null means skipped. */
  monthlySavingsGoal: number | null;
}

export const EMPTY_RESERVE_SETTINGS: ReserveSettings = {
  minimumSafetyBuffer: null,
  monthlySavingsGoal: null,
};

export interface ReserveSettingsState {
  settings: ReserveSettings;
  /** True until the initial GET resolves. */
  loading: boolean;
  /** Loading or saving failure message; null when healthy. */
  error: string | null;
  /** True while a PUT is in flight. */
  saving: boolean;
  setMinimumSafetyBuffer: (amount: number | null) => void;
  setMonthlySavingsGoal: (amount: number | null) => void;
  /** Persists both settings; the displayed settings update only after a
   *  successful backend response. Rejects with ApiError on failure (the
   *  saved state stays unchanged). */
  saveSettings: (next: ReserveSettings) => Promise<void>;
}

/**
 * Reserve settings backed by the user-settings API. Loads on mount;
 * saves through PUT. On load failure the settings stay empty with an
 * honest error (never silently defaulted). On save failure the previous
 * values remain displayed.
 */
export function useReserveSettings(): ReserveSettingsState {
  const [settings, setSettings] = useState<ReserveSettings>(
    EMPTY_RESERVE_SETTINGS
  );
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let cancelled = false;
    fetchUserSettings()
      .then((loaded) => {
        if (cancelled) return;
        setSettings({
          minimumSafetyBuffer: loaded.minimumSafetyBuffer,
          monthlySavingsGoal: loaded.monthlySavingsGoal,
        });
        setError(null);
      })
      .catch((err) => {
        if (cancelled) return;
        setError(
          err instanceof ApiError
            ? err.message
            : "Could not load your reserve settings."
        );
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const setMinimumSafetyBuffer = useCallback((amount: number | null) => {
    setSettings((prev) => ({ ...prev, minimumSafetyBuffer: amount }));
  }, []);

  const setMonthlySavingsGoal = useCallback((amount: number | null) => {
    setSettings((prev) => ({ ...prev, monthlySavingsGoal: amount }));
  }, []);

  const saveSettings = useCallback(async (next: ReserveSettings) => {
    if (next.minimumSafetyBuffer === null) {
      // The backend requires the buffer; mirror its validation
      // client-side with the same honest message instead of a doomed
      // round trip.
      throw new ApiError(
        "SETTINGS_REQUIRED",
        "A minimum safety buffer must be configured.",
        0
      );
    }
    setSaving(true);
    setError(null);
    try {
      // The backend response is the authority: update the displayed
      // settings only after it succeeds.
      const saved = await updateUserSettings({
        minimumSafetyBuffer: next.minimumSafetyBuffer,
        monthlySavingsGoal: next.monthlySavingsGoal,
      });
      setSettings({
        minimumSafetyBuffer: saved.minimumSafetyBuffer,
        monthlySavingsGoal: saved.monthlySavingsGoal,
      });
    } finally {
      setSaving(false);
    }
    // A rejected promise leaves the previous settings displayed; the
    // modal surfaces the error and the failure is never reported as
    // success.
  }, []);

  return {
    settings,
    loading,
    error,
    saving,
    setMinimumSafetyBuffer,
    setMonthlySavingsGoal,
    saveSettings,
  };
}

export function parseRmAmount(
  value: string
): { ok: true; amount: number } | { ok: false; error: string } {
  const trimmed = value.trim();
  if (!trimmed) {
    return { ok: false, error: "Enter an amount in RM." };
  }
  const parsed = Number(trimmed);
  if (!Number.isFinite(parsed) || parsed < 0) {
    return { ok: false, error: "Enter a valid amount in RM." };
  }
  return { ok: true, amount: parsed };
}
