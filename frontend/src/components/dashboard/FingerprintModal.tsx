"use client";

import { createPortal } from "react-dom";
import { X } from "lucide-react";
import EnrollFingerprint from "@/components/dashboard/EnrollFingerprint";
import type { AttendanceDevice } from "@/lib/attendanceDevices";
import type { Member } from "@/lib/members";

/** Enroll or delete a member's fingerprint on the gym's attendance device, straight from the member list. */
export default function FingerprintModal({
  gymId,
  member,
  devices,
  onClose,
}: {
  gymId: number;
  member: Member;
  /** At least one device. */
  devices: AttendanceDevice[];
  onClose: () => void;
}) {
  return createPortal(
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#141410]/50 p-4">
      <div className="max-h-[90vh] w-full max-w-md overflow-y-auto border border-[#d8d8d1] bg-white">
        <div className="flex items-center justify-between border-b border-[#e5e5de] p-5">
          <div>
            <p className="ledger-label">Fingerprint · Member ID {member.id}</p>
            <h2 className="mt-2 text-lg font-bold tracking-[-0.02em]">
              {member.firstName} {member.lastName}
            </h2>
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
            Pick a finger and press Enroll, then ask {member.firstName} to place it on the device until it confirms.
          </p>
          <EnrollFingerprint gymId={gymId} devices={devices} memberId={member.id} />
        </div>
      </div>
    </div>,
    document.body,
  );
}
