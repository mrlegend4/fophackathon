export type ConnectionStatus = "connected" | "syncing" | "disconnected";

export interface BankDefinition {
  id: string;
  name: string;
  shortName: string;
  bankCode: string;
  initial: string;
  brandColor: string;
  logoBg: string;
  logoText: string;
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
