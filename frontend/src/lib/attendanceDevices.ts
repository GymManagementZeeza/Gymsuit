import { authFetch } from "@/lib/auth";

export type AttendanceDevice = {
  id: number;
  serialNumber: string;
  name: string | null;
  lastSeenAt: string | null;
  blockingMode: "OFF" | "TEST" | "ALL";
  testMemberId: number | null;
  greetingMode: "OFF" | "TEST" | "ALL";
  greetingTestMemberId: number | null;
};

export type DoorStatus = {
  totalMembers: number;
  unpaidMembers: number;
  entries: {
    deviceId: number;
    memberId: number;
    state: "BACKING_UP" | "BLOCKED" | "RESTORING" | "SKIPPED";
    note: string | null;
  }[];
};

export type DeviceScan = {
  id: number;
  pin: string;
  memberId: number | null;
  time: string;
  membershipIssue: "EXPIRED" | "NO_PLAN" | null;
  planEndedOn: string | null;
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

export function removeAttendanceDevice(gymId: number, deviceId: number, force = false) {
  return authFetch<void>(`/api/gyms/${gymId}/attendance-devices/${deviceId}?force=${force}`, { method: "DELETE" });
}

export function listDeviceScans(gymId: number) {
  return authFetch<DeviceScan[]>(`/api/gyms/${gymId}/attendance-devices/scans`);
}

/** Today's scans by members without a paid-up plan. */
export function listDeviceAlerts(gymId: number) {
  return authFetch<DeviceScan[]>(`/api/gyms/${gymId}/attendance-devices/alerts`);
}

export function getDoorStatus(gymId: number) {
  return authFetch<DoorStatus>(`/api/gyms/${gymId}/attendance-devices/door-status`);
}

export function setDoorBlocking(
  gymId: number,
  deviceId: number,
  mode: AttendanceDevice["blockingMode"],
  testMemberId: number | null
) {
  return authFetch<AttendanceDevice>(`/api/gyms/${gymId}/attendance-devices/${deviceId}/blocking`, {
    method: "PUT",
    body: JSON.stringify({ mode, testMemberId }),
  });
}

export type Enrollment = {
  id: number;
  state: "WAITING" | "ON_DEVICE" | "DONE" | "FAILED";
  returnCode: number | null;
};

export function startEnrollment(gymId: number, deviceId: number, memberId: number, fingerId: number) {
  return authFetch<Enrollment>(`/api/gyms/${gymId}/attendance-devices/${deviceId}/enrollments`, {
    method: "POST",
    body: JSON.stringify({ memberId, fingerId }),
  });
}

export function getEnrollment(gymId: number, deviceId: number, enrollmentId: number) {
  return authFetch<Enrollment>(`/api/gyms/${gymId}/attendance-devices/${deviceId}/enrollments/${enrollmentId}`);
}

export function setGreetings(
  gymId: number,
  deviceId: number,
  mode: AttendanceDevice["greetingMode"],
  testMemberId: number | null
) {
  return authFetch<AttendanceDevice>(`/api/gyms/${gymId}/attendance-devices/${deviceId}/greetings`, {
    method: "PUT",
    body: JSON.stringify({ mode, testMemberId }),
  });
}

export function deleteFingerprints(gymId: number, deviceId: number, memberId: number) {
  return authFetch<Enrollment>(`/api/gyms/${gymId}/attendance-devices/${deviceId}/members/${memberId}/fingerprints`, {
    method: "DELETE",
  });
}

export type EnrolledFingers = {
  /** ZKTeco finger numbers, 0-9. */
  fingerIds: number[];
  /** A fresh check is waiting for the device. */
  checking: boolean;
  /** When the device last answered a check; null if never. */
  checkedAt: string | null;
};

export function getEnrolledFingers(gymId: number, deviceId: number, memberId: number) {
  return authFetch<EnrolledFingers>(`/api/gyms/${gymId}/attendance-devices/${deviceId}/members/${memberId}/fingers`);
}

/** Asks the device which fingers the member has; poll getEnrolledFingers until checking is false. */
export function checkEnrolledFingers(gymId: number, deviceId: number, memberId: number) {
  return authFetch<EnrolledFingers>(`/api/gyms/${gymId}/attendance-devices/${deviceId}/members/${memberId}/fingers/check`, {
    method: "POST",
  });
}

/** Staff who can hold a fingerprint on the terminal. The owner is a manager record too. */
export type StaffKind = "MANAGER" | "TRAINER";

export function startStaffEnrollment(
  gymId: number,
  deviceId: number,
  kind: StaffKind,
  staffId: number,
  fingerId: number
) {
  return authFetch<Enrollment>(`/api/gyms/${gymId}/attendance-devices/${deviceId}/staff/enrollments`, {
    method: "POST",
    body: JSON.stringify({ kind, staffId, fingerId }),
  });
}

export function deleteStaffFingerprints(gymId: number, deviceId: number, kind: StaffKind, staffId: number) {
  return authFetch<Enrollment>(
    `/api/gyms/${gymId}/attendance-devices/${deviceId}/staff/${kind}/${staffId}/fingerprints`,
    { method: "DELETE" }
  );
}

export function getStaffEnrolledFingers(gymId: number, deviceId: number, kind: StaffKind, staffId: number) {
  return authFetch<EnrolledFingers>(
    `/api/gyms/${gymId}/attendance-devices/${deviceId}/staff/${kind}/${staffId}/fingers`
  );
}

/** Asks the device which fingers the staff member has; poll getStaffEnrolledFingers until checking is false. */
export function checkStaffEnrolledFingers(gymId: number, deviceId: number, kind: StaffKind, staffId: number) {
  return authFetch<EnrolledFingers>(
    `/api/gyms/${gymId}/attendance-devices/${deviceId}/staff/${kind}/${staffId}/fingers/check`,
    { method: "POST" }
  );
}
