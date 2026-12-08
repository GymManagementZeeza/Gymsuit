"use client";

/* Biometric terminals that push scans to GymSuit over ADMS: register by serial number, see what arrives. */
import { useCallback, useEffect, useState } from "react";
import DoorBlocking from "@/components/dashboard/DoorBlocking";
import { FlexButton, FlexCard, FlexPill } from "@/components/dashboard/ui";
import {
  addAttendanceDevice,
  getDoorStatus,
  listAttendanceDevices,
  listDeviceAlerts,
  listDeviceScans,
  removeAttendanceDevice,
  setDoorBlocking,
  type AttendanceDevice,
  type DeviceScan,
  type DoorStatus,
} from "@/lib/attendanceDevices";
import type { Member } from "@/lib/members";

const microLabel = "text-[11px] font-bold uppercase tracking-[0.12em] text-stone-400";
const input = "rounded-xl border border-stone-200 px-3 py-2 text-sm text-stone-900 outline-none focus:border-stone-400";

const formatDateTime = (iso: string) =>
  new Date(iso).toLocaleString(undefined, { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" });

const issueLabel = (scan: DeviceScan) =>
  scan.planEndedOn
    ? `Plan ended ${new Date(`${scan.planEndedOn}T00:00`).toLocaleDateString(undefined, { day: "numeric", month: "short" })}`
    : "No active plan";

/** The device polls every few seconds and the server records it once a minute. */
const isOnline = (device: AttendanceDevice) =>
  device.lastSeenAt !== null && Date.now() - new Date(device.lastSeenAt).getTime() < 3 * 60000;

export default function DevicesCard({ gymId, members }: { gymId: number; members: Map<number, Member> }) {
  const [devices, setDevices] = useState<AttendanceDevice[] | null>(null);
  const [scans, setScans] = useState<DeviceScan[]>([]);
  const [alerts, setAlerts] = useState<DeviceScan[]>([]);
  const [door, setDoor] = useState<DoorStatus | null>(null);
  const [serialNumber, setSerialNumber] = useState("");
  const [name, setName] = useState("");
  const [search, setSearch] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    Promise.all([listAttendanceDevices(gymId), listDeviceScans(gymId), listDeviceAlerts(gymId), getDoorStatus(gymId)])
      .then(([deviceList, scanList, alertList, doorStatus]) => {
        setDoor(doorStatus);
        setAlerts(alertList);
        setDevices(deviceList);
        setScans(scanList);
      })
      .catch((err) => setError(err instanceof Error ? err.message : "Could not load devices."));
  }, [gymId]);

  useEffect(() => {
    load();
    const interval = setInterval(load, 30000);
    return () => clearInterval(interval);
  }, [load]);

  const run = async (action: () => Promise<unknown>) => {
    setBusy(true);
    setError(null);
    try {
      await action();
      load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "That didn't work.");
    } finally {
      setBusy(false);
    }
  };

  const memberName = (id: number) => {
    const member = members.get(id);
    return member ? `${member.firstName} ${member.lastName}` : `Member #${id}`;
  };

  // One row per member, however many times they scanned today.
  const due = [...new Map(alerts.map((scan) => [scan.memberId, scan])).values()];

  const query = search.trim().toLowerCase();
  const matches = query
    ? [...members.values()].filter((m) => `${m.firstName} ${m.lastName}`.toLowerCase().includes(query)).slice(0, 8)
    : [];

  return (
    <FlexCard>
      <p className={microLabel}>Biometric devices · ADMS</p>
      <h2 className="mt-1.5 text-lg font-black tracking-tight text-stone-900">eSSL / ZKTeco attendance</h2>
      <p className="mt-1 text-xs font-medium leading-relaxed text-stone-500">
        On the device, open Cloud Server (ADMS) settings, enter server api.gymsuit.app and port 80, then add its serial
        number here. Enrol each member on the device with their GymSuit member ID as the User ID.
      </p>

      {due.length > 0 && (
        <div role="alert" className="mt-4 rounded-2xl bg-[#ffe3e3] p-4 text-[#7f1d1d]">
          <p className="text-sm font-bold">
            {due.length === 1 ? "1 member" : `${due.length} members`} with fees due came in today
          </p>
          {due.map((scan) => (
            <p key={scan.id} className="mt-2 flex flex-wrap justify-between gap-x-3 text-sm font-medium">
              <span>{scan.memberId !== null && memberName(scan.memberId)} · {issueLabel(scan)}</span>
              <span className="mono text-[11px]">{formatDateTime(scan.time)}</span>
            </p>
          ))}
        </div>
      )}

      {error && <p className="mt-3 text-sm font-medium text-red-600">{error}</p>}

      <form
        className="mt-4 flex flex-wrap gap-2"
        onSubmit={(event) => {
          event.preventDefault();
          run(async () => {
            await addAttendanceDevice(gymId, serialNumber.trim(), name.trim());
            setSerialNumber("");
            setName("");
          });
        }}
      >
        <input className={input} required placeholder="Serial number" aria-label="Serial number" value={serialNumber} onChange={(e) => setSerialNumber(e.target.value)} />
        <input className={input} placeholder="Name (e.g. Main door)" aria-label="Device name" value={name} onChange={(e) => setName(e.target.value)} />
        <button type="submit" disabled={busy} className="rounded-full bg-stone-900 px-4 py-2 text-xs font-bold text-white disabled:opacity-50">
          Add device
        </button>
      </form>

      <div className="mt-4 divide-y divide-stone-100">
        {devices?.map((device) => (
          <div key={device.id} className="flex flex-wrap items-center gap-3 py-3">
            <div className="min-w-0 flex-1">
              <p className="truncate text-sm font-bold text-stone-900">{device.name || device.serialNumber}</p>
              <p className="mt-1 text-[11px] text-stone-500">
                SN {device.serialNumber} · {device.lastSeenAt ? `last seen ${formatDateTime(device.lastSeenAt)}` : "never connected"}
              </p>
            </div>
            <FlexPill tone={isOnline(device) ? "lime" : "stone"}>{isOnline(device) ? "Online" : "Offline"}</FlexPill>
            <FlexButton
              variant="ghost"
              className="px-3 py-1.5 text-[11px]"
              onClick={() => {
                if (!busy && window.confirm(`Remove device ${device.serialNumber}? Its scan log is deleted; check-ins stay.`)) {
                  run(() => removeAttendanceDevice(gymId, device.id));
                }
              }}
            >
              Remove
            </FlexButton>
            <DoorBlocking
              device={device}
              status={door}
              busy={busy}
              memberName={memberName}
              onChange={(mode, testMemberId) => run(() => setDoorBlocking(gymId, device.id, mode, testMemberId))}
            />
          </div>
        ))}
        {devices?.length === 0 && <p className="py-3 text-sm text-stone-500">No devices added yet.</p>}
      </div>

      <div className="mt-4 grid gap-5 border-t border-stone-100 pt-4 lg:grid-cols-2">
        <div>
          <p className={microLabel}>Find a member ID</p>
          <input className={`${input} mt-2 w-full`} placeholder="Search by name" aria-label="Search members" value={search} onChange={(e) => setSearch(e.target.value)} />
          {matches.map((member) => (
            <p key={member.id} className="mt-2 flex justify-between text-sm text-stone-700">
              <span>{memberName(member.id)}</span>
              <span className="mono font-bold">{member.id}</span>
            </p>
          ))}
        </div>
        <div>
          <p className={microLabel}>Latest scans</p>
          {scans.length === 0 && <p className="mt-2 text-sm text-stone-500">Nothing received yet.</p>}
          {scans.slice(0, 8).map((scan) => (
            <p key={scan.id} className="mt-2 flex justify-between gap-3 text-sm text-stone-700">
              <span className={scan.memberId === null || scan.membershipIssue ? "font-bold text-red-600" : ""}>
                {scan.memberId === null ? `Unknown user ID ${scan.pin}` : memberName(scan.memberId)}
                {scan.membershipIssue && ` · ${issueLabel(scan)}`}
              </span>
              <span className="mono shrink-0 text-[11px] text-stone-400">{formatDateTime(scan.time)}</span>
            </p>
          ))}
        </div>
      </div>
    </FlexCard>
  );
}
