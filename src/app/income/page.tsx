import { redirect } from "next/navigation";

// The standalone Income page moved into Commitments as the Income tab.
// Old links land here and are redirected with the tab preselected.
export default function Page() {
  redirect("/commitments?tab=income");
}
