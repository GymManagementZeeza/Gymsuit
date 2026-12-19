import type { Metadata } from "next";
import SuperAdminDashboard from "@/components/superadmin/SuperAdminDashboard";

export const metadata: Metadata = {
  title: "Super admin — GymSuit",
  robots: { index: false, follow: false },
};

export default function SuperAdminPage() {
  return <SuperAdminDashboard />;
}
