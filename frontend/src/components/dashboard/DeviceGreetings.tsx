"use client";

/* Per-device switch for "Welcome / Bye" on the terminal screen. */
import { useState } from "react";
import { FlexButton } from "@/components/dashboard/ui";
import type { AttendanceDevice } from "@/lib/attendanceDevices";

type Props = {
  device: AttendanceDevice;
  busy: boolean;
  memberName: (id: number) => string;
  onChange: (mode: AttendanceDevice["greetingMode"], testMemberId: number | null) => void;
};

export default function DeviceGreetings({ device, busy, memberName, onChange }: Props) {
  const [testId, setTestId] = useState("");
  const button = "px-3 py-1.5 text-[11px]";

  return (
    <div className="w-full rounded-2xl bg-stone-50 p-4">
      <p className="text-sm font-bold text-stone-900">
        Screen greetings:{" "}
        {device.greetingMode === "ALL"
          ? "on"
          : device.greetingMode === "TEST"
            ? `testing with ${memberName(device.greetingTestMemberId ?? 0)}`
            : "off"}
      </p>
      <p className="mt-1 text-[11px] leading-relaxed text-stone-500">
        The device shows &ldquo;Welcome&rdquo; on check-in and &ldquo;Bye&rdquo; on check-out. Names update a few
        seconds after each scan.
      </p>
      <div className="mt-3 flex flex-wrap items-center gap-2">
        {device.greetingMode === "OFF" && (
          <>
            <input
              className="w-32 rounded-xl border border-stone-200 bg-white px-3 py-1.5 text-sm text-stone-900"
              inputMode="numeric"
              placeholder="Member ID"
              aria-label="Member ID to test greetings with"
              value={testId}
              onChange={(e) => setTestId(e.target.value.replace(/\D/g, ""))}
            />
            <FlexButton variant="ghost" className={button} onClick={() => !busy && testId && onChange("TEST", Number(testId))}>
              Test one member
            </FlexButton>
          </>
        )}
        {device.greetingMode !== "ALL" && (
          <FlexButton variant="ghost" className={button} onClick={() => !busy && onChange("ALL", null)}>
            Turn on
          </FlexButton>
        )}
        {device.greetingMode !== "OFF" && (
          <FlexButton variant="ghost" className={button} onClick={() => !busy && onChange("OFF", null)}>
            Turn off
          </FlexButton>
        )}
      </div>
    </div>
  );
}
