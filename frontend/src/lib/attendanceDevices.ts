import { authFetch } from "@/lib/auth";

export type AttendanceDevice = {
  id: number;
  serialNumber: string;
  name: string | null;
  lastSeenAt: string | null;
};

export type DeviceScan = {
  id: number;
  pin: string;
  memberId: number | null;
  time: string;
};

export function listAttendanceDevices(gymId: number) {
  return authFetch<AttendanceDevice[]>(`/api/gyms/${gymId}/attendance-devices`);
}

export function addAttendanceDevice(gymId: number, serialNumber: string, name: string) {
  return authFetch<AttendanceDevice>(`/api/gyms/${gymId}/attendance-devices`, {
    method: "POST",
    body: JSON.stringify({ serialNumber, name }),
  });
}

export function removeAttendanceDevice(gymId: number, deviceId: number) {
  return authFetch<void>(`/api/gyms/${gymId}/attendance-devices/${deviceId}`, { method: "DELETE" });
}

export function listDeviceScans(gymId: number) {
  return authFetch<DeviceScan[]>(`/api/gyms/${gymId}/attendance-devices/scans`);
}
