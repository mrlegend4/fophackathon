import { redirect } from "next/navigation";

// Dashboard went Insights, then merged into Money; old links land here.
export default function Page() {
  redirect("/money");
}
