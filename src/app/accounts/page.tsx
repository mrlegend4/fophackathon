import type { Metadata } from "next";
import { MyBanks } from "@/features/banks/components/my-banks";

export const metadata: Metadata = {
  title: "Accounts | CommitWise",
  description:
    "Manage your connected bank accounts: balances, sync status and connections.",
};

export default function Page() {
  return <MyBanks />;
}
