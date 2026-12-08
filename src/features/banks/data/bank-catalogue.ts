// Data-driven bank catalogue: display metadata only, fully separate from
// connected account records (which come from the backend). Adding a bank
// is a single entry here — no business logic changes. Nothing in this
// file implies a real bank API integration: connections are mock/demo.
//
// Entries are matched case/whitespace-insensitively against the
// backend's bankName field; unknown banks fall back to a generic navy
// tile with initials — never to another bank.

import type { BankDefinition } from "@/features/banks/types";

/**
 * Catalogue entry. `aliases` catch backend/display name variants (e.g.
 * "CIMB Bank" → "CIMB"); matching normalizes case, spaces and hyphens.
 * Bank id is a catalogue key only — connected accounts are identified by
 * the backend's numeric id, and a bank can have multiple accounts.
 */
export interface CatalogueBank extends BankDefinition {
  /** Additional name variants that resolve to this entry. */
  aliases?: string[];
}

/** Catalogue of selectable banks. Ordered as they should be offered. */
export const BANK_CATALOGUE: CatalogueBank[] = [
  {
    id: "maybank",
    name: "Maybank",
    shortName: "Maybank",
    aliases: ["malayan banking berhad"],
    bankCode: "MBBEMYKL",
    logoText: "M",
    logoBg: "#FABD00",
    logoTextColor: "#0A2540",
  },
  {
    id: "cimb",
    name: "CIMB Bank",
    shortName: "CIMB",
    aliases: ["cimb", "cimb malaysia"],
    bankCode: "CIBBMYKL",
    logoText: "C",
    logoBg: "#ED1C24",
    logoTextColor: "#FFFFFF",
  },
  {
    id: "gxbank",
    name: "GXBank",
    shortName: "GXBank",
    aliases: ["gx bank"],
    bankCode: "GXBXMYKL",
    logoText: "GX",
    logoBg: "#635BFF",
    logoTextColor: "#FFFFFF",
  },
  {
    id: "rhb",
    name: "RHB Bank",
    shortName: "RHB",
    aliases: ["rhb"],
    bankCode: "RHBBMYKL",
    logoText: "R",
    logoBg: "#5C2D91",
    logoTextColor: "#FFFFFF",
  },
  {
    id: "public-bank",
    name: "Public Bank",
    shortName: "Public Bank",
    aliases: ["pbb"],
    bankCode: "MBBEMYKL",
    logoText: "P",
    logoBg: "#C8102E",
    logoTextColor: "#FFFFFF",
  },
  {
    id: "hong-leong",
    name: "Hong Leong Bank",
    shortName: "Hong Leong",
    aliases: ["hong leong", "hlb"],
    bankCode: "HLBBMYKL",
    logoText: "H",
    logoBg: "#E31B23",
    logoTextColor: "#FFFFFF",
  },
  {
    id: "bank-islam",
    name: "Bank Islam",
    shortName: "Bank Islam",
    aliases: ["bank islam malaysia berhad"],
    bankCode: "BIMBMYKL",
    logoText: "B",
    logoBg: "#0A6E3C",
    logoTextColor: "#FFFFFF",
  },
  {
    id: "bsn",
    name: "BSN",
    shortName: "BSN",
    aliases: ["bank simpanan nasional"],
    bankCode: "BSNMMYKL",
    logoText: "S",
    logoBg: "#1B4298",
    logoTextColor: "#FFFFFF",
  },
  {
    id: "ambank",
    name: "AmBank",
    shortName: "AmBank",
    aliases: ["ambank malaysia"],
    bankCode: "ARBKMYKL",
    logoText: "A",
    logoBg: "#0F5CA8",
    logoTextColor: "#FFFFFF",
  },
  {
    id: "bank-rakyat",
    name: "Bank Rakyat",
    shortName: "Bank Rakyat",
    aliases: ["rakyat"],
    bankCode: "BKIMMYKL",
    logoText: "R",
    logoBg: "#D71920",
    logoTextColor: "#FFFFFF",
  },
];

/** Canonical comparison key for bank names: lowercase, collapsed
 *  whitespace, hyphens → spaces. */
function nameKey(name: string): string {
  return name
    .trim()
    .toLowerCase()
    .replace(/-/g, " ")
    .replace(/\s+/g, " ");
}

/**
 * Resolves a catalogue entry for a bank name (exact name, short name or
 * alias; case/separator-insensitive). Unknown banks return the GENERIC
 * fallback — never another bank's entry.
 */
export function bankFromCatalogue(bankName: string): CatalogueBank {
  if (bankName) {
    const key = nameKey(bankName);
    for (const bank of BANK_CATALOGUE) {
      if (nameKey(bank.name) === key || nameKey(bank.shortName) === key) {
        return bank;
      }
      if (bank.aliases?.some((alias) => nameKey(alias) === key)) {
        return bank;
      }
    }
  }
  return genericBankFor(bankName);
}

/**
 * The generic fallback for banks outside the catalogue: navy tile, the
 * name's initials, the raw name preserved for display. Id is derived
 * from the name so repeat lookups are stable.
 */
export function genericBankFor(bankName: string): CatalogueBank {
  const displayName = bankName?.trim() || "Bank";
  const initials = displayName
    .split(/\s+/)
    .map((word) => word.charAt(0).toUpperCase())
    .filter((c) => /[A-Z0-9]/.test(c))
    .slice(0, 2)
    .join("");
  return {
    id: `generic-${nameKey(displayName).replace(/\s+/g, "-")}`,
    name: displayName,
    shortName: displayName,
    bankCode: "",
    logoText: initials || "?",
    logoBg: "#0A2540",
    logoTextColor: "#FFFFFF",
  };
}

/** All catalogue banks in offer order (for the selection UI). */
export function listCatalogueBanks(): CatalogueBank[] {
  return BANK_CATALOGUE;
}
