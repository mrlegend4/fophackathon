import { forwardRef, type ButtonHTMLAttributes, type ReactNode } from "react";
import { RefreshIcon } from "./icons";

type Variant = "primary" | "secondary" | "ghost" | "danger";

const variantClasses: Record<Variant, string> = {
  primary:
    "bg-indigo text-white border border-transparent hover:bg-indigo-hover active:bg-indigo-pressed disabled:bg-indigo/50",
  secondary:
    "bg-white text-navy border border-line-strong hover:bg-faint hover:border-line-strong active:bg-line disabled:text-muted/50",
  ghost:
    "bg-transparent text-navy border border-transparent hover:bg-faint active:bg-line disabled:text-muted/50",
  danger:
    "bg-white text-[#CD3D64] border border-line-strong hover:bg-[#CD3D64]/5 hover:border-[#CD3D64]/30 active:bg-[#CD3D64]/10 disabled:text-[#CD3D64]/40",
};

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
  icon?: ReactNode;
}

export const Button = forwardRef<HTMLButtonElement, ButtonProps>(
  function Button({ variant = "secondary", icon, className = "", children, ...props }, ref) {
    return (
      <button
        ref={ref}
        className={`inline-flex min-h-[44px] items-center justify-center gap-2 rounded-md px-4 text-sm font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none ${variantClasses[variant]} ${className}`}
        {...props}
      >
        {icon}
        {children}
      </button>
    );
  }
);

export function SyncButton({
  onClick,
  syncing,
  label = "Sync now",
}: {
  onClick: () => void;
  syncing: boolean;
  label?: string;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={syncing}
      className="inline-flex min-h-[44px] items-center justify-center gap-1.5 rounded-md border border-transparent bg-indigo px-3.5 text-sm font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:bg-indigo/50 sm:px-4"
    >
      <RefreshIcon
        size={14}
        className={syncing ? "animate-spin" : undefined}
      />
      {syncing ? "Syncing" : label}
    </button>
  );
}
