import type { BankDefinition } from "@/features/banks/types";
import { bankFromCatalogue } from "@/features/banks/data/bank-catalogue";

// Bank tiles are resolved through the data-driven bank catalogue; banks
// not present in the catalogue get the generic navy fallback with the
// name's initials. No bank ever renders as another bank (an unknown name
// never falls back to Maybank).

export function BankTile({
  bankId,
  size = "md",
}: {
  bankId: string;
  size?: "md" | "lg";
}) {
  // The passed id may be a catalogue id or a raw bank name (cross-feature
  // lists carry names); both resolve through the catalogue.
  const bank = bankFromCatalogue(bankId);
  const dimensions =
    size === "lg"
      ? "h-12 w-12 text-lg rounded-lg"
      : "h-11 w-11 text-base rounded-lg";
  return (
    <div
      aria-hidden="true"
      className={`flex shrink-0 items-center justify-center font-bold ${dimensions}`}
      style={{ backgroundColor: bank.logoBg, color: bank.logoTextColor }}
    >
      {bank.logoText}
    </div>
  );
}

/** Resolves a bank name to its catalogue id (or a stable generic id for
 *  unknown names). Used where only the name is known. */
export function bankIdOf(bank: string): string {
  return bankFromCatalogue(bank).id;
}

export function BankLogo({
  bank,
  size = "md",
}: {
  bank: BankDefinition;
  size?: "md" | "lg";
}) {
  return <BankTile bankId={bank.id} size={size} />;
}
