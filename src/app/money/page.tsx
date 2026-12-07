import type { Metadata } from "next";
import { Money } from "@/features/money/components/money";

export const metadata: Metadata = {
  title: "Money | CommitWise",
  description:
    "Income, expenses, net cash flow, spending breakdown and your full transaction history.",
};

export default function Page() {
  return <Money />;
}
