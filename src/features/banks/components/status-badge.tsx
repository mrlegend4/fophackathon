export function StatusBadge({ status }: { status: "connected" | "syncing" | "disconnected" }) {
  const config = {
    connected: {
      label: "Connected",
      dotClass: "bg-[#1DB954]",
      textClass: "text-[#0E6E3C]",
      bgClass: "bg-[#1DB954]/10",
    },
    syncing: {
      label: "Syncing",
      dotClass: "bg-[#F5A623]",
      textClass: "text-[#8A5A00]",
      bgClass: "bg-[#F5A623]/10",
    },
    disconnected: {
      label: "Not connected",
      dotClass: "bg-muted",
      textClass: "text-muted",
      bgClass: "bg-faint",
    },
  }[status];

  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-medium ${config.bgClass} ${config.textClass}`}
    >
      <span
        aria-hidden="true"
        className={`h-1.5 w-1.5 rounded-full ${config.dotClass}`}
      />
      {config.label}
    </span>
  );
}
