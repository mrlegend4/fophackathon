export function StatusBadge({ status }: { status: "connected" | "syncing" | "disconnected" }) {
  const config = {
    connected: {
      label: "Connected",
      dotClass: "bg-[#0E9F6E]",
      textClass: "text-[#0B7A57]",
      bgClass: "bg-[#0E9F6E]/10",
    },
    syncing: {
      label: "Syncing",
      dotClass: "bg-[#D97706]",
      textClass: "text-[#92400E]",
      bgClass: "bg-[#D97706]/10",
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
