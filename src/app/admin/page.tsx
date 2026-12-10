import type { Metadata } from "next";
import { AdminPanel } from "@/features/admin/components/admin-panel";

export const metadata: Metadata = {
  title: "Admin Simulator | CommitWise",
  description: "Manage isolated mock financial data for the CommitWise simulator user.",
};

export default function Page() {
  return <AdminPanel />;
}
