import type { Metadata } from "next";
import { Today } from "@/features/today/components/today";

export const metadata: Metadata = {
  title: "Today | CommitWise",
  description:
    "Your safe-to-spend amount, purchase checks, bank accounts and upcoming commitments for today.",
};

export default function Page() {
  return <Today />;
}
