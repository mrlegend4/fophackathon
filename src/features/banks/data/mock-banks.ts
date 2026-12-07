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
    logoText: "M",
    logoBg: "#FABD00",
    logoTextColor: "#0A2540",
  },
  {
    id: "cimb",
    name: "CIMB Bank",
    shortName: "CIMB",
    bankCode: "CIBBMYKL",
    logoText: "C",
    logoBg: "#ED1C24",
    logoTextColor: "#FFFFFF",
  },
  {
    id: "gxbank",
    name: "GXBank",
    shortName: "GXBank",
    bankCode: "GXBXMYKL",
    logoText: "GX",
    logoBg: "#635BFF",
    logoTextColor: "#FFFFFF",
  },
];

// Sync offsets are in minutes, kept relative so labels stay fresh. The
// timestamps are only computed on the client (see buildInitialBanks), never
// during prerender.
const SYNC_OFFSETS_MINUTES: Record<string, number> = {
  "mbb-1542": 2,
  "cimb-8830": 5,
  "gxb-7201": 60,
};

export const LAST_MONTH_DELTA = { percent: 2.4 };

// A plausible 12-point balance trend behind the +2.4% monthly change. The
// last point matches the current total balance.
export const BALANCE_TREND: number[] = [
  18860, 19020, 18940, 19310, 19480, 19390, 19730, 19980, 20110, 20040,
  20380, 20956.58,
];

function connectionFor(accountId: string, connectedAt: string): BankConnection {
  return {
    accountId,
    status: "connected",
    connectedAt,
    lastSyncedAt: null,
  };
}

export const SYNC_OFFSETS = SYNC_OFFSETS_MINUTES;

export function buildInitialBanks(): Bank[] {
  return [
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
      connection: connectionFor("mbb-1542", "2026-11-14T09:12:00+08:00"),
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
      connection: connectionFor("cimb-8830", "2026-11-28T16:40:00+08:00"),
    },
    {
      definition: BANK_DEFINITIONS[2],
      account: {
        id: "gxb-7201",
        bankId: "gxbank",
        accountName: "Aisyah Rahman",
        accountType: "Main Account",
        maskedNumber: "•••• 7201",
        balance: 2185.36,
      },
      connection: connectionFor("gxb-7201", "2026-12-01T11:05:00+08:00"),
    },
  ];
}

// The account a simulated authorisation returns for each bank.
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
        id: "gxb-7201",
        bankId: "gxbank",
        accountName: "Aisyah Rahman",
        accountType: "Main Account",
        maskedNumber: "•••• 7201",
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
  if (accountId === "gxb-7201") {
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
