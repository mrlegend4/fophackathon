import { redirect } from "next/navigation";

// Transactions merged into the Money page's Transactions tab; old links
// land here.
export default function Page() {
  redirect("/money");
}
