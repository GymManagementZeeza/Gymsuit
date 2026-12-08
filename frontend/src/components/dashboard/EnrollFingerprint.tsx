"use client";

/* Starts a fingerprint capture or removal on a terminal from the web, then follows what the device reports. */
import { useEffect, useState } from "react";
import { FlexButton } from "@/components/dashboard/ui";
import {
  deleteFingerprints,
  getEnrollment,
  startEnrollment,
  type AttendanceDevice,
  type Enrollment,
} from "@/lib/attendanceDevices";

const fingers = [
  { id: 6, label: "Right index" },
  { id: 5, label: "Right thumb" },
  { id: 3, label: "Left index" },
  { id: 4, label: "Left thumb" },
];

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

export default function EnrollFingerprint({ gymId, devices, memberId }: {
  gymId: number;
  devices: AttendanceDevice[];
  memberId: number;
}) {
  const [deviceId, setDeviceId] = useState(devices[0].id);
  const [fingerId, setFingerId] = useState(fingers[0].id);
  const [started, setStarted] = useState<{ deviceId: number; deleting: boolean; enrollment: Enrollment } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const select = "rounded-xl border border-stone-200 bg-white px-2 py-1.5 text-[11px] text-stone-900";
  const running = started?.enrollment.state === "WAITING" || started?.enrollment.state === "ON_DEVICE";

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

  const send = (deleting: boolean, request: Promise<Enrollment>) => {
    setError(null);
    request
      .then((enrollment) => setStarted({ deviceId, deleting, enrollment }))
      .catch((err) => setError(err instanceof Error ? err.message : "Could not reach the device."));
  };

  const start = () => send(false, startEnrollment(gymId, deviceId, memberId, fingerId));

  const remove = () => {
    if (window.confirm("Delete all of this member's fingerprints from the device? They can't open the door by finger until enrolled again.")) {
      send(true, deleteFingerprints(gymId, deviceId, memberId));
    }
  };

  return (
    <div className="mt-1.5">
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
            <option key={f.id} value={f.id}>{f.label}</option>
          ))}
        </select>
        <FlexButton variant="ghost" className="px-3 py-1.5 text-[11px]" onClick={running ? undefined : start}>
          {running && !started?.deleting ? "Enrolling…" : "Enroll fingerprint"}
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
