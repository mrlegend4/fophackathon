import type { Metadata } from "next";
import { Check } from "@/features/check/components/check";

export const metadata: Metadata = {
  title: "Check | CommitWise",
  description:
    "Check how a planned purchase affects your safe-to-spend amount and upcoming commitments.",
};

export default function Page() {
  return <Check />;
}
