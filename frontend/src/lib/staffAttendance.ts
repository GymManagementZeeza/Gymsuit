import { authFetch } from "@/lib/auth";

export type PresentStaff = {
  visitId: number;
  kind: "MANAGER" | "TRAINER";
  staffId: number;
  name: string;
  role: string;
  checkInTime: string;
};

export type StaffVisit = { id: number; checkInTime: string; checkOutTime: string | null; minutes: number };

export type StaffReportRow = {
  kind: "MANAGER" | "TRAINER";
  staffId: number;
  name: string;
  role: string;
  daysPresent: number;
  totalMinutes: number;
  visits: StaffVisit[];
};

export type StaffAttendanceReport = { from: string; to: string; rows: StaffReportRow[] };

export function listPresentStaff(gymId: number) {
  return authFetch<PresentStaff[]>(`/api/gyms/${gymId}/staff-attendance/present`);
}

export function getStaffAttendanceReport(gymId: number, from: string, to: string) {
  return authFetch<StaffAttendanceReport>(
    `/api/gyms/${gymId}/staff-attendance/report?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`,
  );
}

/** Fixes a visit's times (local date-times, "YYYY-MM-DDTHH:mm"); no check-out leaves it open. */
export function adjustStaffVisit(gymId: number, visitId: number, checkInTime: string, checkOutTime: string | null) {
  return authFetch<StaffVisit>(`/api/gyms/${gymId}/staff-attendance/visits/${visitId}`, {
    method: "PUT",
    body: JSON.stringify({ checkInTime, checkOutTime }),
  });
}

/** Checks out someone who forgot to scan out: at the given time, or now. */
export function checkOutStaffVisit(gymId: number, visitId: number, at?: string) {
  const query = at ? `?at=${encodeURIComponent(at)}` : "";
  return authFetch<StaffVisit>(`/api/gyms/${gymId}/staff-attendance/visits/${visitId}/checkout${query}`, {
    method: "POST",
  });
}
