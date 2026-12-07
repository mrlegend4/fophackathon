"use client";

import { useCallback, useSyncExternalStore } from "react";

// Onboarding state without a new backend system: a localStorage flag
// records that this browser's user dismissed the welcome modal. Users
// with connected accounts never see it again.

const SKIP_KEY = "commitwise:onboarding-dismissed";

function readDismissed(): boolean {
  try {
    return window.localStorage.getItem(SKIP_KEY) === "true";
  } catch {
    return false;
  }
}

function subscribe(callback: () => void) {
  window.addEventListener("storage", callback);
  return () => window.removeEventListener("storage", callback);
}

export function useOnboarding(hasConnectedBanks: boolean) {
  // Server snapshot false: the modal never renders during prerender, and
  // the first client render matches, so there is no flash.
  const dismissed = useSyncExternalStore(subscribe, readDismissed, () => false);

  const skip = useCallback(() => {
    try {
      window.localStorage.setItem(SKIP_KEY, "true");
    } catch {
      // Storage unavailable; the flag holds for this session only.
    }
    // storage events do not fire in the writing tab.
    window.dispatchEvent(new Event("storage"));
  }, []);

  const showModal = !dismissed && !hasConnectedBanks;

  return { showModal, dismissed, skip };
}
