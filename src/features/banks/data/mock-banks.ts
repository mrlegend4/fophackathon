import type {
  Bank,
  BankAccount,
  BankConnection,
  BankDefinition,
  Transaction,
} from "../types";

// Mock data for the My Banks feature. When the Spring Boot REST API lands,
// replace these exports with API calls and keep the types unchanged.
// Balances, account names and numbers are illustrative, not real accounts.

export const BANK_DEFINITIONS: BankDefinition[] = [
  {
    id: "maybank",
    name: "Maybank",
    shortName: "Maybank",
    bankCode: "MBBEMYKL",
    initial: "M",
    brandColor: "#FABD00",
    logoBg: "#0A2540",
    logoText: "#FABD00",
  },
  {
    id: "cimb",
    name: "CIMB Bank",
    shortName: "CIMB",
    bankCode: "CIBBMYKL",
    initial: "C",
    brandColor: "#ED1C24",
    logoBg: "#ED1C24",
    logoText: "#FFFFFF",
  },
  {
    id: "gxbank",
    name: "GXBank",
    shortName: "GXBank",
    bankCode: "GXBXMYKL",
    initial: "G",
    brandColor: "#00B899",
    logoBg: "#0A2540",
    logoText: "#00B899",
  },
];

export const INITIAL_BANKS: Bank[] = [
  {
    definition: BANK_DEFINITIONS[0],
    account: {
      id: "mbb-1542",
      bankId: "maybank",
      accountName: "Aisyah Rahman",
      accountType: "Savings Account",
      maskedNumber: "•••• 1542",
      balance: 12450.8,
    },
    connection: {
      accountId: "mbb-1542",
      status: "connected",
      connectedAt: "2026-11-14T09:12:00+08:00",
      lastSyncedAt: "2026-12-07T07:45:00+08:00",
    },
  },
  {
    definition: BANK_DEFINITIONS[1],
    account: {
      id: "cimb-8830",
      bankId: "cimb",
      accountName: "Aisyah Rahman",
      accountType: "Current Account",
      maskedNumber: "•••• 8830",
      balance: 6320.42,
    },
    connection: {
      accountId: "cimb-8830",
      status: "connected",
      connectedAt: "2026-11-28T16:40:00+08:00",
      lastSyncedAt: "2026-12-06T22:10:00+08:00",
    },
  },
  {
    definition: BANK_DEFINITIONS[2],
    account: null,
    connection: null,
  },
];

export function createAccountForBank(bankId: string): BankAccount {
  switch (bankId) {
    case "maybank":
      return {
        id: "mbb-1542",
        bankId: "maybank",
        accountName: "Aisyah Rahman",
        accountType: "Savings Account",
        maskedNumber: "•••• 1542",
        balance: 12450.8,
      };
    case "cimb":
      return {
        id: "cimb-8830",
        bankId: "cimb",
        accountName: "Aisyah Rahman",
        accountType: "Current Account",
        maskedNumber: "•••• 8830",
        balance: 6320.42,
      };
    case "gxbank":
      return {
        id: "gxb-2214",
        bankId: "gxbank",
        accountName: "Aisyah Rahman",
        accountType: "Main Account",
        maskedNumber: "•••• 2214",
        balance: 2185.36,
      };
    default:
      throw new Error(`Unknown bank id: ${bankId}`);
  }
}

export function createConnection(accountId: string): BankConnection {
  return {
    accountId,
    status: "connected",
    connectedAt: new Date().toISOString(),
    lastSyncedAt: new Date().toISOString(),
  };
}

export function getTransactionsForAccount(accountId: string): Transaction[] {
  if (accountId === "gxb-2214") {
    return [
      {
        id: "gxb-t1",
        description: "Touch 'n Go eWallet top-up",
        amount: -50,
        date: "2026-12-06T18:22:00+08:00",
      },
      {
        id: "gxb-t2",
        description: "Salary - monthly payroll",
        amount: 4500,
        date: "2026-12-05T00:10:00+08:00",
      },
      {
        id: "gxb-t3",
        description: "Shopee - purchase",
        amount: -79.9,
        date: "2026-12-04T14:03:00+08:00",
      },
    ];
  }
  if (accountId === "cimb-8830") {
    return [
      {
        id: "cimb-t1",
        description: "GIRO transfer to Savings",
        amount: -1500,
        date: "2026-12-06T09:00:00+08:00",
      },
      {
        id: "cimb-t2",
        description: "TNB electricity bill",
        amount: -210.35,
        date: "2026-12-05T10:41:00+08:00",
      },
    ];
  }
  if (accountId === "mbb-1542") {
    return [
      {
        id: "mbb-t1",
        description: "GIRO transfer from Current",
        amount: 1500,
        date: "2026-12-06T09:01:00+08:00",
      },
      {
        id: "mbb-t2",
        description: "Tesco Bukit Jalil",
        amount: -184.22,
        date: "2026-12-03T19:26:00+08:00",
      },
      {
        id: "mbb-t3",
        description: "Unifi broadband",
        amount: -139,
        date: "2026-12-02T08:15:00+08:00",
      },
    ];
  }
  return [];
}
