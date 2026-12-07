"use client";

import { useEffect, useState } from "react";
import { formatRelativeTime } from "../lib/format";

// `Date.now()` must not run during prerender, so the relative label is
// computed after mount and falls back to the absolute date on the server.
export function RelativeTime({ iso }: { iso: string }) {
  const [label, setLabel] = useState(() =>
    new Intl.DateTimeFormat("en-MY", {
      day: "numeric",
      month: "short",
      hour: "numeric",
      minute: "2-digit",
      hour12: true,
    }).format(new Date(iso))
  );

  useEffect(() => {
    const update = () => setLabel(formatRelativeTime(iso));
    const timeout = setTimeout(update, 0);
    const interval = setInterval(update, 60_000);
    return () => {
      clearTimeout(timeout);
      clearInterval(interval);
    };
  }, [iso]);

  return <span suppressHydrationWarning>{label}</span>;
}
