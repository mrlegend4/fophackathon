import type { BankDefinition } from "../types";

export function BankLogo({
  bank,
  size = "md",
}: {
  bank: BankDefinition;
  size?: "md" | "lg";
}) {
  const dimensions =
    size === "lg"
      ? "h-12 w-12 text-xl rounded-lg"
      : "h-10 w-10 text-base rounded-md";
  return (
    <div
      aria-hidden="true"
      className={`flex shrink-0 items-center justify-center font-bold ${dimensions}`}
      style={{ backgroundColor: bank.logoBg, color: bank.logoText }}
    >
      {bank.initial}
    </div>
  );
}
