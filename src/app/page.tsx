import type { Metadata } from "next";
import { MyBanks } from "@/features/banks/components/my-banks";
export const metadata: Metadata = {
  title: "My Banks | CommitWise",
  description: "Connect and manage your bank accounts in CommitWise.",
};

export default function Page() {
  return <MyBanks />;
}
