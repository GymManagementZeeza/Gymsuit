"use client";

/* Starts a fingerprint capture or removal on a terminal from the web, then follows what the device reports. */
import { useCallback, useEffect, useState } from "react";
import { FlexButton } from "@/components/dashboard/ui";
import {
  checkEnrolledFingers,
  checkStaffEnrolledFingers,
  deleteFingerprints,
  deleteStaffFingerprints,
  getEnrolledFingers,
  getEnrollment,
  getStaffEnrolledFingers,
  startEnrollment,
  startStaffEnrollment,
  type AttendanceDevice,
  type EnrolledFingers,
  type Enrollment,
  type StaffKind,
} from "@/lib/attendanceDevices";

/** Whose fingerprint: a gym member, or staff (owner/manager/trainer) with no door restriction. */
export type FingerprintPerson = { type: "member"; id: number } | { type: StaffKind; id: number };

const fingers = [
  { id: 6, label: "Right index" },
  { id: 5, label: "Right thumb" },
  { id: 3, label: "Left index" },
  { id: 4, label: "Left thumb" },
];

/** ZKTeco finger numbers. */
const fingerNames: Record<number, string> = {
  0: "Left little",
  1: "Left ring",
  2: "Left middle",
  3: "Left index",
  4: "Left thumb",
  5: "Right thumb",
  6: "Right index",
  7: "Right middle",
  8: "Right ring",
  9: "Right little",
};

function message(enrollment: Enrollment, deleting: boolean) {
  if (deleting) {
    if (enrollment.state === "DONE") return "Fingerprints deleted. You can enroll them again now.";
    if (enrollment.state === "FAILED") {
      return `The device didn't delete them${enrollment.returnCode ? ` (code ${enrollment.returnCode})` : ""}. Remove them on the device under User Mgt.`;
    }
    return "Deleting on the device…";
  }
  switch (enrollment.state) {
    case "WAITING":
      return "Sending to the device…";
    case "ON_DEVICE":
      return "Ask them to place the same finger on the device until it confirms.";
    case "DONE":
      return "The device accepted the request. Finish on its screen if asked, then scan once to check.";
    case "FAILED":
      return `The device didn't enroll them${enrollment.returnCode ? ` (code ${enrollment.returnCode})` : ""}. Add the finger on the device under User Mgt.`;
  }
}

export default function EnrollFingerprint({ gymId, devices, person }: {
  gymId: number;
  devices: AttendanceDevice[];
  person: FingerprintPerson;
}) {
  const check = (deviceId: number) =>
    person.type === "member"
      ? checkEnrolledFingers(gymId, deviceId, person.id)
      : checkStaffEnrolledFingers(gymId, deviceId, person.type, person.id);
  const fetchFingers = (deviceId: number) =>
    person.type === "member"
      ? getEnrolledFingers(gymId, deviceId, person.id)
      : getStaffEnrolledFingers(gymId, deviceId, person.type, person.id);
  const [deviceId, setDeviceId] = useState(devices[0].id);
  const [fingerId, setFingerId] = useState(fingers[0].id);
  const [started, setStarted] = useState<{ deviceId: number; deleting: boolean; enrollment: Enrollment } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [enrolled, setEnrolled] = useState<EnrolledFingers | null>(null);
  const select = "rounded-xl border border-stone-200 bg-white px-2 py-1.5 text-[11px] text-stone-900";
  const running = started?.enrollment.state === "WAITING" || started?.enrollment.state === "ON_DEVICE";

  /** Asks the device which fingers it holds; falls back to the last known list if it can't be reached. */
  const checkFingers = useCallback(() => {
    check(deviceId)
      .then(setEnrolled)
      .catch(() =>
        fetchFingers(deviceId)
          .then(setEnrolled)
          .catch(() => setEnrolled(null))
      );
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [gymId, deviceId, person.type, person.id]);

  useEffect(() => {
    checkFingers();
  }, [checkFingers]);

  // Follow the check until the device answers.
  useEffect(() => {
    if (!enrolled?.checking) return;
    const timer = setTimeout(() => {
      fetchFingers(deviceId)
        .then(setEnrolled)
        .catch(() => setEnrolled({ ...enrolled }));
    }, 2000);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [gymId, deviceId, person.type, person.id, enrolled]);

  useEffect(() => {
    if (!started || !running) return;
    const timer = setTimeout(() => {
      getEnrollment(gymId, started.deviceId, started.enrollment.id)
        .then((enrollment) => setStarted({ ...started, enrollment }))
        // Keep trying; a copy of the object restarts the timer.
        .catch(() => setStarted({ ...started }));
    }, 2000);
    return () => clearTimeout(timer);
  }, [gymId, started, running]);

  // Once the device finishes an enroll or delete, look again at what it holds.
  const finishedId = started?.enrollment.state === "DONE" ? started.enrollment.id : null;
  useEffect(() => {
    if (finishedId === null) return;
    const timer = setTimeout(checkFingers, 3000);
    return () => clearTimeout(timer);
  }, [finishedId, checkFingers]);

  const send = (deleting: boolean, request: Promise<Enrollment>) => {
    setError(null);
    request
      .then((enrollment) => setStarted({ deviceId, deleting, enrollment }))
      .catch((err) => setError(err instanceof Error ? err.message : "Could not reach the device."));
  };

  const start = () =>
    send(
      false,
      person.type === "member"
        ? startEnrollment(gymId, deviceId, person.id, fingerId)
        : startStaffEnrollment(gymId, deviceId, person.type, person.id, fingerId)
    );

  const remove = () => {
    if (window.confirm("Delete all of their fingerprints from the device? They can't open the door by finger until enrolled again.")) {
      send(
        true,
        person.type === "member"
          ? deleteFingerprints(gymId, deviceId, person.id)
          : deleteStaffFingerprints(gymId, deviceId, person.type, person.id)
      );
    }
  };

  const enrolledIds = new Set(enrolled?.fingerIds ?? []);

  return (
    <div className="mt-1.5">
      <div className="mb-2 flex flex-wrap items-center gap-1.5 text-[11px]" aria-live="polite">
        <span className="font-bold text-stone-500">Enrolled:</span>
        {enrolled === null ? (
          <span className="text-stone-400">Loading…</span>
        ) : enrolled.fingerIds.length > 0 ? (
          enrolled.fingerIds.map((id) => (
            <span key={id} className="rounded-full bg-[#e4f7c4] px-2 py-0.5 font-bold text-[#365314]">
              ✓ {fingerNames[id] ?? `Finger ${id}`}
            </span>
          ))
        ) : enrolled.checking ? null : enrolled.checkedAt ? (
          <span className="text-stone-500">No fingerprints on the device yet</span>
        ) : (
          <span className="text-stone-400">Not checked yet</span>
        )}
        {enrolled?.checking ? (
          <span className="text-stone-400">Checking the device…</span>
        ) : (
          enrolled !== null && (
            <button type="button" onClick={checkFingers} className="font-bold text-stone-500 underline underline-offset-2 hover:text-stone-900">
              Refresh
            </button>
          )
        )}
      </div>
      <div className="flex flex-wrap items-center gap-2">
        {devices.length > 1 && (
          <select className={select} aria-label="Device" value={deviceId} onChange={(e) => setDeviceId(Number(e.target.value))}>
            {devices.map((d) => (
              <option key={d.id} value={d.id}>{d.name || d.serialNumber}</option>
            ))}
          </select>
        )}
        <select className={select} aria-label="Finger" value={fingerId} onChange={(e) => setFingerId(Number(e.target.value))}>
          {fingers.map((f) => (
            <option key={f.id} value={f.id}>{f.label}{enrolledIds.has(f.id) ? " (enrolled)" : ""}</option>
          ))}
        </select>
        <FlexButton variant="ghost" className="px-3 py-1.5 text-[11px]" onClick={running ? undefined : start}>
          {running && !started?.deleting ? "Enrolling…" : enrolledIds.has(fingerId) ? "Re-enroll fingerprint" : "Enroll fingerprint"}
        </FlexButton>
        <FlexButton variant="ghost" className="px-3 py-1.5 text-[11px] text-red-600" onClick={running ? undefined : remove}>
          {running && started?.deleting ? "Deleting…" : "Delete fingerprints"}
        </FlexButton>
      </div>
      {started && <p className="mt-1 text-[11px] text-stone-500" role="status">{message(started.enrollment, started.deleting)}</p>}
      {error && <p className="mt-1 text-[11px] font-medium text-red-600">{error}</p>}
    </div>
  );
}
