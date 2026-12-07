import type { BankDefinition } from "@/features/banks/types";

const BANK_TILE: Record<
  string,
  { text: string; bg: string; fg: string }
> = {
  maybank: { text: "M", bg: "#FABD00", fg: "#0A2540" },
  cimb: { text: "C", bg: "#ED1C24", fg: "#FFFFFF" },
  gxbank: { text: "GX", bg: "#635BFF", fg: "#FFFFFF" },
};

// Bank tile keyed by bank id (string), used by My Banks (BankDefinition) and
// by cross-feature lists (commitments, detected payments) that only carry the
// bank name.
export function BankTile({
  bankId,
  size = "md",
}: {
  bankId: string;
  size?: "md" | "lg";
}) {
  const tile = BANK_TILE[bankId] ?? { text: bankId[0].toUpperCase(), bg: "#0A2540", fg: "#FFFFFF" };
  const dimensions =
    size === "lg"
      ? "h-12 w-12 text-lg rounded-lg"
      : "h-11 w-11 text-base rounded-lg";
  return (
    <div
      aria-hidden="true"
      className={`flex shrink-0 items-center justify-center font-bold ${dimensions}`}
      style={{ backgroundColor: tile.bg, color: tile.fg }}
    >
      {tile.text}
    </div>
  );
}

export function bankIdOf(bank: string): string {
  switch (bank.toLowerCase()) {
    case "maybank":
      return "maybank";
    case "cimb":
    case "cimb bank":
      return "cimb";
    case "gxbank":
      return "gxbank";
    default:
      return bank.toLowerCase();
  }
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
