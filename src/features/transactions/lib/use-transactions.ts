"use client";

import { useCallback, useEffect, useState } from "react";
import {
  getTransactions,
  TransactionApiError,
  type TransactionDto,
} from "./api";
import { currentMode } from "@/lib/user-context";

const SIMULATOR_EVENT = "commitwise:simulator-transactions-updated";

// Transaction history from the Java backend (GET /api/transactions).
// The response is the sole source of truth: connected, disconnected AND
// archived account history, already ordered date-desc with an id-desc
// tiebreaker. Three states are explicit — loading, loaded (including a
// genuinely empty list), and error with a Retry — never a mock fallback.

export interface UseTransactionsResult {
  transactions: TransactionDto[];
  loadState: "loading" | "loaded" | "error";
  error: string | null;
  loading: boolean;
  reload: () => void;
}

export function useTransactions(): UseTransactionsResult {
  const [transactions, setTransactions] = useState<TransactionDto[]>([]);
  const [loadState, setLoadState] = useState<"loading" | "loaded" | "error">("loading");
  const [error, setError] = useState<string | null>(null);
  const [reloadToken, setReloadToken] = useState(0);

  // Simulator transactions land here via the admin Transaction
  // Simulator's simulator-transactions-updated event — refetch only
  // while Simulator Mode is active, so demo transactions are never
  // touched by simulator writes.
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
    getTransactions()
      .then((result) => {
        if (cancelled) return;
        setTransactions(result);
        setLoadState("loaded");
        setError(null);
      })
      .catch((err: unknown) => {
        if (cancelled) return;
        // Honest error state — never mock transactions.
        setTransactions([]);
        setLoadState("error");
        setError(
          err instanceof TransactionApiError
            ? err.message
            : "Could not load your transactions."
        );
      });
    return () => {
      cancelled = true;
    };
  }, [reloadToken]);

  const reload = useCallback(() => {
    setReloadToken((token) => token + 1);
  }, []);

  return {
    transactions,
    loadState,
    error,
    loading: loadState === "loading",
    reload,
  };
}
