"use client";

/* Biometric terminals that push scans to GymSuit over ADMS: register by serial number, see what arrives. */
import { useState } from "react";
import DeviceGreetings from "@/components/dashboard/DeviceGreetings";
import DoorBlocking from "@/components/dashboard/DoorBlocking";
import EnrollFingerprint from "@/components/dashboard/EnrollFingerprint";
import { FlexButton, FlexCard, FlexPill } from "@/components/dashboard/ui";
import {
  addAttendanceDevice,
  removeAttendanceDevice,
  setDoorBlocking,
  setGreetings,
  type DeviceScan,
} from "@/lib/attendanceDevices";
import { isOnline, type DeviceFeed } from "@/hooks/useDeviceFeed";
import type { Member } from "@/lib/members";

const microLabel = "text-[11px] font-bold uppercase tracking-[0.12em] text-stone-400";
const input = "rounded-xl border border-stone-200 px-3 py-2 text-sm text-stone-900 outline-none focus:border-stone-400";

export const formatDateTime = (iso: string) =>
  new Date(iso).toLocaleString("en-IN", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" });

export const issueLabel = (scan: DeviceScan) =>
  scan.planEndedOn
    ? `Plan ended ${new Date(`${scan.planEndedOn}T00:00`).toLocaleDateString("en-IN", { day: "numeric", month: "short" })}`
    : "No active plan";

export default function DevicesCard({ gymId, members, feed }: {
  gymId: number;
  members: Map<number, Member>;
  feed: DeviceFeed;
}) {
  const { devices, alerts, door, reload } = feed;
  const [serialNumber, setSerialNumber] = useState("");
  const [name, setName] = useState("");
  const [search, setSearch] = useState("");
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const error = actionError ?? feed.error;

  const run = async (action: () => Promise<unknown>) => {
    setBusy(true);
    setActionError(null);
    try {
      await action();
      reload();
    } catch (err) {
      setActionError(err instanceof Error ? err.message : "That didn't work.");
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
                if (busy) return;
                // Members GymSuit has taken off this device, whose only fingerprint copy goes with it.
                const held = door?.entries.filter(
                  (e) => e.deviceId === device.id && (e.state === "BLOCKED" || e.state === "RESTORING")
                ).length ?? 0;
                const question = held
                  ? `${held === 1 ? "1 member is" : `${held} members are`} blocked from this device. Removing it deletes their saved fingerprints, and they must be enrolled again.\n\nIf the device still works, press Cancel and use "Turn off and restore everyone" first.\n\nRemove anyway?`
                  : `Remove device ${device.serialNumber}? Its scan log is deleted; check-ins stay.`;
                if (window.confirm(question)) {
                  run(() => removeAttendanceDevice(gymId, device.id, held > 0));
                }
              }}
            >
              Remove
            </FlexButton>
            <DeviceGreetings
              device={device}
              busy={busy}
              memberName={memberName}
              onChange={(mode, testMemberId) => run(() => setGreetings(gymId, device.id, mode, testMemberId))}
            />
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

      <div className="mt-4 border-t border-stone-100 pt-4">
        <div className="max-w-md">
          <p className={microLabel}>Find a member · Enroll fingerprint</p>
          <input className={`${input} mt-2 w-full`} placeholder="Search by name" aria-label="Search members" value={search} onChange={(e) => setSearch(e.target.value)} />
          {matches.map((member) => (
            <div key={member.id} className="mt-3">
              <p className="flex justify-between text-sm text-stone-700">
                <span>{memberName(member.id)}</span>
                <span className="mono font-bold">{member.id}</span>
              </p>
              {devices && devices.length > 0 && (
                <EnrollFingerprint gymId={gymId} devices={devices} person={{ type: "member", id: member.id }} />
              )}
            </div>
          ))}
        </div>
      </div>
    </FlexCard>
  );
}
