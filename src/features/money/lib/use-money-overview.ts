"use client";

import { useCallback, useEffect, useState } from "react";
import {
  getMoneyOverview,
  MoneyApiError,
  type MoneyOverview,
} from "./api";
import { currentMode } from "@/lib/user-context";

// Money Overview aggregation from the Java backend (GET
// /api/money/overview). Three states are explicit — loading, loaded
// (including genuinely empty aggregates), and error with a Retry. Never
// a mock fallback; every displayed figure comes from the backend.
//
// A stale-response guard (cancelled flag per fetch effect) prevents an
// in-flight response from a previous load from overwriting newer state,
// and a single reload-token effect per mount avoids duplicate requests.

export interface UseMoneyOverviewResult {
  data: MoneyOverview | null;
  loadState: "loading" | "loaded" | "error";
  error: string | null;
  loading: boolean;
  reload: () => void;
}

// Simulator data refresh event: the admin Transaction Simulator fires
// this after every successful backend write (see transaction-simulator.tsx).
const SIMULATOR_EVENT = "commitwise:simulator-transactions-updated";

export function useMoneyOverview(): UseMoneyOverviewResult {
  const [data, setData] = useState<MoneyOverview | null>(null);
  const [loadState, setLoadState] = useState<"loading" | "loaded" | "error">("loading");
  const [error, setError] = useState<string | null>(null);
  const [reloadToken, setReloadToken] = useState(0);

  // Simulator transactions change these aggregates: the admin
  // Transaction Simulator dispatches simulator-transactions-updated
  // after a successful backend write, and this hook refetches — but
  // only while Simulator Mode is active, so demo data is never touched.
  useEffect(() => {
    const handler = () => {
      if (currentMode() === "simulator") {
        setReloadToken((token) => token + 1);
      }
    };
    window.addEventListener(SIMULATOR_EVENT, handler);
    return () => window.removeEventListener(SIMULATOR_EVENT, handler);
  }, []);

  useEffect(() => {
    let cancelled = false;
    getMoneyOverview()
      .then((result) => {
        if (cancelled) return;
        setData(result);
        setLoadState("loaded");
        setError(null);
      })
      .catch((err: unknown) => {
        if (cancelled) return;
        // Honest error state — never mock aggregates.
        setData(null);
        setLoadState("error");
        setError(
          err instanceof MoneyApiError
            ? err.message
            : "Could not load your money overview."
        );
      });
    return () => {
      cancelled = true;
    };
  }, [reloadToken]);

  const reload = useCallback(() => {
    setReloadToken((token) => token + 1);
  }, []);

  return { data, loadState, error, loading: loadState === "loading", reload };
}
