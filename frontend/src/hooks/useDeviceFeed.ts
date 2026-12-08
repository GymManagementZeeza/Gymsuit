"use client";

import { useCallback, useEffect, useState } from "react";
import {
  getDoorStatus,
  listAttendanceDevices,
  listDeviceAlerts,
  listDeviceScans,
  type AttendanceDevice,
  type DeviceScan,
  type DoorStatus,
} from "@/lib/attendanceDevices";

/** Biometric devices and what they are sending. Pass null for roles that may not see them (trainers). */
export function useDeviceFeed(gymId: number | null) {
  const [devices, setDevices] = useState<AttendanceDevice[] | null>(null);
  const [scans, setScans] = useState<DeviceScan[]>([]);
  const [alerts, setAlerts] = useState<DeviceScan[]>([]);
  const [door, setDoor] = useState<DoorStatus | null>(null);
  const [error, setError] = useState<string | null>(null);

  const reload = useCallback(() => {
    if (gymId === null) return;
    Promise.all([listAttendanceDevices(gymId), listDeviceScans(gymId), listDeviceAlerts(gymId), getDoorStatus(gymId)])
      .then(([deviceList, scanList, alertList, doorStatus]) => {
        setDevices(deviceList);
        setScans(scanList);
        setAlerts(alertList);
        setDoor(doorStatus);
        setError(null);
      })
      .catch((err) => setError(err instanceof Error ? err.message : "Could not load devices."));
  }, [gymId]);

  // Refresh quickly while a member is being blocked or restored.
  const changing = door?.entries.some((e) => e.state === "BACKING_UP" || e.state === "RESTORING") ?? false;

  useEffect(() => {
    reload();
    const interval = setInterval(reload, changing ? 5000 : 30000);
    return () => clearInterval(interval);
  }, [reload, changing]);

  /** Null until known. True once any registered device has actually reached the server. */
  const installed = devices === null ? null : devices.some((device) => device.lastSeenAt !== null);

  return { devices, scans, alerts, door, error, reload, installed };
}

export type DeviceFeed = ReturnType<typeof useDeviceFeed>;

/** The device polls every few seconds and the server records it once a minute. */
export const isOnline = (device: AttendanceDevice) =>
  device.lastSeenAt !== null && Date.now() - new Date(device.lastSeenAt).getTime() < 3 * 60000;
