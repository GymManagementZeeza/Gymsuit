"use client";

/* Per-device switch that removes members without a paid-up plan from the terminal, and puts them back. */
import { useState } from "react";
import { FlexButton } from "@/components/dashboard/ui";
import type { AttendanceDevice, DoorStatus } from "@/lib/attendanceDevices";

const stateLabel = {
  BACKING_UP: "Saving fingerprint",
  BLOCKED: "Blocked",
  RESTORING: "Restoring access",
  SKIPPED: "Not blocked",
};

type Props = {
  device: AttendanceDevice;
  status: DoorStatus | null;
  busy: boolean;
  memberName: (id: number) => string;
  onChange: (mode: AttendanceDevice["blockingMode"], testMemberId: number | null) => void;
};

export default function DoorBlocking({ device, status, busy, memberName, onChange }: Props) {
  const [testId, setTestId] = useState("");
  const entries = status?.entries.filter((entry) => entry.deviceId === device.id) ?? [];
  const button = "px-3 py-1.5 text-[11px]";

  const consent = "GymSuit will keep an encrypted copy of the fingerprint while a member is blocked. " +
    "Only continue if your members have agreed to this.";

  return (
    <div className="w-full rounded-2xl bg-stone-50 p-4">
      <p className="text-sm font-bold text-stone-900">
        Door blocking:{" "}
        {device.blockingMode === "ALL"
          ? "on for all members"
          : device.blockingMode === "TEST"
            ? `testing with ${memberName(device.testMemberId ?? 0)}`
            : "off"}
      </p>
      <p className="mt-1 text-[11px] leading-relaxed text-stone-500">
        Members without an active plan are removed from the device and restored when they pay. Test with one member
        first.
      </p>

      <div className="mt-3 flex flex-wrap items-center gap-2">
        {device.blockingMode === "OFF" && (
          <>
            <input
              className="w-32 rounded-xl border border-stone-200 bg-white px-3 py-1.5 text-sm text-stone-900"
              inputMode="numeric"
              placeholder="Member ID"
              aria-label="Member ID to test with"
              value={testId}
              onChange={(e) => setTestId(e.target.value.replace(/\D/g, ""))}
            />
            <FlexButton
              variant="ghost"
              className={button}
              onClick={() => {
                if (!busy && testId && window.confirm(consent)) onChange("TEST", Number(testId));
              }}
            >
              Test one member
            </FlexButton>
          </>
        )}
        {device.blockingMode !== "ALL" && (
          <FlexButton
            variant="ghost"
            className={button}
            onClick={() => {
              const impact = `${status?.unpaidMembers ?? "?"} of ${status?.totalMembers ?? "?"} members have no active plan and will lose door access.`;
              if (!busy && status && window.confirm(`${impact}\n\n${consent}`)) onChange("ALL", null);
            }}
          >
            Turn on for all
          </FlexButton>
        )}
        {device.blockingMode !== "OFF" && (
          <FlexButton variant="ghost" className={button} onClick={() => !busy && onChange("OFF", null)}>
            Turn off and restore everyone
          </FlexButton>
        )}
      </div>

      {entries.map((entry) => (
        <p key={entry.memberId} className="mt-2 text-sm text-stone-700">
          {memberName(entry.memberId)} · <span className="font-bold">{stateLabel[entry.state]}</span>
          {entry.note && <span className="text-stone-500"> ({entry.note})</span>}
        </p>
      ))}
    </div>
  );
}
