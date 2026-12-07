import { forwardRef, type ButtonHTMLAttributes } from "react";

type Variant = "primary" | "secondary" | "danger";

const variantClasses: Record<Variant, string> = {
  primary:
    "bg-indigo text-white border border-transparent hover:bg-indigo-hover active:bg-indigo-pressed disabled:bg-indigo/50",
  secondary:
    "bg-white text-navy border border-line-strong hover:bg-faint hover:border-line-strong active:bg-line disabled:text-muted/50",
  danger:
    "bg-white text-[#DF1B41] border border-line-strong hover:bg-[#DF1B41]/5 hover:border-[#DF1B41]/30 active:bg-[#DF1B41]/10 disabled:text-[#DF1B41]/40",
};

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
}

export const Button = forwardRef<HTMLButtonElement, ButtonProps>(
  function Button({ variant = "secondary", className = "", ...props }, ref) {
    return (
      <button
        ref={ref}
        className={`inline-flex min-h-[36px] items-center justify-center gap-2 rounded-md px-4 text-sm font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none ${variantClasses[variant]} ${className}`}
        {...props}
      />
    );
  }
);
