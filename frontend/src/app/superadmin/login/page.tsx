import type { Metadata } from "next";
import SuperAdminLoginCard from "@/components/superadmin/SuperAdminLoginCard";

export const metadata: Metadata = {
  title: "Super admin sign-in — GymSuit",
  robots: { index: false, follow: false },
};

export default function SuperAdminLoginPage() {
  return <SuperAdminLoginCard />;
}
