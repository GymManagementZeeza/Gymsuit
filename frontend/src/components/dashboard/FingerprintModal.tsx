"use client";

import { createPortal } from "react-dom";
import { X } from "lucide-react";
import EnrollFingerprint, { type FingerprintPerson } from "@/components/dashboard/EnrollFingerprint";
import type { AttendanceDevice } from "@/lib/attendanceDevices";

/** Enroll or delete a person's fingerprint on the gym's attendance device: a member, or staff from team access. */
export default function FingerprintModal({
  gymId,
  person,
  name,
  idLabel,
  devices,
  onClose,
}: {
  gymId: number;
  person: FingerprintPerson;
  name: string;
  /** Small line over the name, e.g. "Fingerprint · Member ID 12" or "Fingerprint · Trainer". */
  idLabel: string;
  /** At least one device. */
  devices: AttendanceDevice[];
  onClose: () => void;
}) {
  return createPortal(
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#141410]/50 p-4">
      <div className="max-h-[90vh] w-full max-w-md overflow-y-auto border border-[#d8d8d1] bg-white">
        <div className="flex items-center justify-between border-b border-[#e5e5de] p-5">
          <div>
            <p className="ledger-label">{idLabel}</p>
            <h2 className="mt-2 text-lg font-bold tracking-[-0.02em]">{name}</h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="grid size-8 place-items-center transition hover:bg-[#efefe9]"
            aria-label="Close"
          >
            <X className="size-4" />
          </button>
        </div>
        <div className="p-5">
          <p className="text-xs leading-relaxed text-[#76766f]">
            Pick a finger and press Enroll, then ask them to place it on the device until it confirms.
          </p>
          <EnrollFingerprint gymId={gymId} devices={devices} person={person} />
        </div>
      </div>
    </div>,
    document.body,
  );
}
