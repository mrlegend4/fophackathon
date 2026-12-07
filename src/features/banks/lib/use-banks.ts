"use client";

import { useCallback, useMemo, useState, useSyncExternalStore } from "react";
import type { Bank } from "@/features/banks/types";
import {
  buildInitialBanks,
  createAccountForBank,
  createConnection,
} from "@/features/banks/data/mock-banks";

// Shared mock bank-connection state so Today and Accounts agree on what is
// connected. Connected bank ids persist in localStorage; balances and
// account shapes stay in the existing mock-data architecture. Replace with
// the Spring Boot REST API later.

const STORAGE_KEY = "commitwise:connected-bank-ids";

// Stable references: getSnapshot must return a cached value while the
// underlying raw string is unchanged, so the parsed result is cached by it.
const EMPTY_IDS: string[] = [];
let cachedRaw: string | null = null;
let cachedIds: string[] = EMPTY_IDS;

function readStoredIds(): string[] {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (raw === cachedRaw) return cachedIds;
    let ids: string[] = EMPTY_IDS;
    if (raw !== null) {
      const parsed: unknown = JSON.parse(raw);
      if (Array.isArray(parsed)) {
        const filtered = parsed.filter((v): v is string => typeof v === "string");
        if (filtered.length > 0) ids = filtered;
      }
    }
    cachedRaw = raw;
    cachedIds = ids;
    return cachedIds;
  } catch {
    return EMPTY_IDS;
  }
}

function writeStoredIds(ids: string[]) {
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(ids));
  } catch {
    // Storage unavailable (private mode); state stays in-memory only.
  }
  // storage events do not fire in the tab that made the change.
  window.dispatchEvent(new Event("storage"));
}

function subscribe(callback: () => void) {
  window.addEventListener("storage", callback);
  return () => window.removeEventListener("storage", callback);
}

// Rebuilds a Bank with its account and connection when its id is connected.
function applyConnections(banks: Bank[], connectedIds: string[]): Bank[] {
  return banks.map((bank) => {
    const isConnected = connectedIds.includes(bank.definition.id);
    if (isConnected && !bank.connection) {
      const account = createAccountForBank(bank.definition.id);
      return { ...bank, account, connection: createConnection(account.id) };
    }
    if (!isConnected && bank.connection) {
      return { ...bank, account: null, connection: null };
    }
    return bank;
  });
}

export function useBanks() {
  // useSyncExternalStore gives an SSR-safe read: the server snapshot is an
  // empty list, so prerendered HTML matches the first client render.
  const storedIds = useSyncExternalStore(
    subscribe,
    readStoredIds,
    () => EMPTY_IDS
  );

  // Sync stamps and syncing status are ephemeral UI state, not persisted.
  const [syncState, setSyncState] = useState<{
    syncing: string[];
    lastSynced: Record<string, string>;
  }>({ syncing: [], lastSynced: {} });

  const banks = useMemo(() => {
    const withConnections = applyConnections(buildInitialBanks(), storedIds);
    return withConnections.map((bank) => {
      const id = bank.definition.id;
      if (!bank.connection) return bank;
      return {
        ...bank,
        connection: {
          ...bank.connection,
          status: (syncState.syncing.includes(id) ? "syncing" : "connected") as
            | "syncing"
            | "connected",
          lastSyncedAt: syncState.lastSynced[id] ?? bank.connection.lastSyncedAt,
        },
      };
    });
  }, [storedIds, syncState]);

  const handleConnected = useCallback((bankId: string) => {
    writeStoredIds([...readStoredIds(), bankId]);
  }, []);

  const handleDisconnect = useCallback((bankId: string) => {
    writeStoredIds(readStoredIds().filter((id) => id !== bankId));
  }, []);

  const handleSync = useCallback((bankId: string) => {
    setSyncState((prev) => ({
      ...prev,
      syncing: [...prev.syncing, bankId],
    }));
    setTimeout(() => {
      setSyncState((prev) => ({
        syncing: prev.syncing.filter((id) => id !== bankId),
        lastSynced: {
          ...prev.lastSynced,
          [bankId]: new Date().toISOString(),
        },
      }));
    }, 1500);
  }, []);

  return { banks, handleConnected, handleDisconnect, handleSync };
}
