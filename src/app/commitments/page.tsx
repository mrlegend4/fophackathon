import type { Metadata } from "next";
import { Commitments } from "@/features/commitments/components/commitments";

export const metadata: Metadata = {
  title: "Commitments | CommitWise",
  description:
    "Track recurring financial obligations, review detected payments, and see your repayment schedule.",
};

export default function Page() {
  return <Commitments />;
}
