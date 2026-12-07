import { redirect } from "next/navigation";

// Insights merged into the Money page; old links land here.
export default function Page() {
  redirect("/money");
}
