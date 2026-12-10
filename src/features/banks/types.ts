export type ConnectionStatus = "connected" | "syncing" | "disconnected";

/**
 * Kind of financial institution a catalogue entry represents. Display
 * metadata only — accounts are persisted backend-side by name, with no
 * provider-type field.
 */
export type ProviderType = "bank" | "ewallet" | "payment-network";

export interface BankDefinition {
  id: string;
  name: string;
  shortName: string;
  bankCode: string;
  logoText: string;
  logoBg: string;
  logoTextColor: string;
  /** Omitted on plain banks — "Bank" is the default classification. */
  providerType?: ProviderType;
}

export interface BankAccount {
  id: string;
  bankId: string;
  accountName: string;
  accountType: string;
  maskedNumber: string;
  balance: number;
}

export interface BankConnection {
  accountId: string;
  status: ConnectionStatus;
  connectedAt: string;
  lastSyncedAt: string | null;
}

export interface Bank {
  definition: BankDefinition;
  account: BankAccount | null;
  connection: BankConnection | null;
}

export interface Transaction {
  id: string;
  description: string;
  amount: number;
  date: string;
}
