"use client";

import { useState } from "react";
import { createPortal } from "react-dom";
import { Fingerprint, WalletCards, X } from "lucide-react";
import EnrollFingerprint, { type FingerprintPerson } from "@/components/dashboard/EnrollFingerprint";
import StaffPayModal, { type PayableStaff } from "@/components/dashboard/StaffPayModal";
import type { AttendanceDevice } from "@/lib/attendanceDevices";

export type StaffDetailField = { label: string; value: string | null | undefined; href?: string };

/** Everything about one staff member or trainer: details, fingerprints on the door device, and pay. */
export default function StaffDetailModal({
  gymId,
  person,
  roleLabel,
  fields,
  fingerprintPerson,
  devices,
  payable,
  onEdit,
  onRemove,
  onClose,
}: {
  gymId: number;
  person: { firstName: string; lastName: string };
  roleLabel: string;
  fields: StaffDetailField[];
  fingerprintPerson: FingerprintPerson;
  /** Attendance devices; fingerprint management shows only when there is at least one. */
  devices: AttendanceDevice[];
  /** Set when the viewer may pay this person. */
  payable?: PayableStaff;
  onEdit?: () => void;
  onRemove?: () => void;
  onClose: () => void;
}) {
  const [payOpen, setPayOpen] = useState(false);
  const shown = fields.filter((f) => f.value);

  return createPortal(
    <>
      <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#141410]/50 p-4">
        <div className="max-h-[90vh] w-full max-w-lg overflow-y-auto rounded-[1.75rem] bg-white shadow-xl">
          <div className="flex items-start justify-between gap-3 border-b border-stone-100 p-5">
            <div>
              <p className="text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">{roleLabel}</p>
              <h2 className="mt-1 text-xl font-black tracking-tight text-stone-900">
                {person.firstName} {person.lastName}
              </h2>
            </div>
            <button
              type="button"
              onClick={onClose}
              className="grid size-8 shrink-0 place-items-center rounded-full transition hover:bg-stone-100"
              aria-label="Close"
            >
              <X className="size-4" />
            </button>
          </div>

          <div className="space-y-6 p-5">
            <section>
              <h3 className="text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">Details</h3>
              <dl className="mt-3 divide-y divide-stone-100 text-sm">
                {shown.map((f) => (
                  <div className="flex gap-4 py-2.5" key={f.label}>
                    <dt className="w-28 shrink-0 text-stone-500">{f.label}</dt>
                    <dd className="min-w-0 flex-1 break-words font-semibold text-stone-900">
                      {f.href ? (
                        <a href={f.href} target="_blank" rel="noreferrer" className="underline underline-offset-2">
                          {f.value}
                        </a>
                      ) : (
                        f.value
                      )}
                    </dd>
                  </div>
                ))}
              </dl>
            </section>

            {payable && (
              <section>
                <h3 className="text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">Pay</h3>
                <button
                  type="button"
                  onClick={() => setPayOpen(true)}
                  className="mt-3 inline-flex items-center gap-2 rounded-full bg-[#c7f36a] px-4 py-2.5 text-sm font-bold text-stone-900 transition hover:brightness-95 active:scale-[0.97]"
                >
                  <WalletCards className="size-4" /> Pay staff
                </button>
              </section>
            )}

            {devices.length > 0 && (
              <section>
                <h3 className="flex items-center gap-2 text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">
                  <Fingerprint className="size-3.5" /> Fingerprints
                </h3>
                <p className="mt-2 text-xs leading-relaxed text-stone-500">
                  Pick a finger and press Enroll, then ask them to place it on the device until it confirms.
                </p>
                <EnrollFingerprint gymId={gymId} devices={devices} person={fingerprintPerson} />
              </section>
            )}
          </div>

          {(onEdit || onRemove) && (
            <div className="flex flex-wrap justify-end gap-2 border-t border-stone-100 p-4">
              {onEdit && (
                <button
                  type="button"
                  onClick={onEdit}
                  className="rounded-full bg-stone-100 px-4 py-2 text-xs font-bold text-stone-700 transition hover:bg-stone-200"
                >
                  Edit
                </button>
              )}
              {onRemove && (
                <button
                  type="button"
                  onClick={onRemove}
                  className="rounded-full border border-red-200 px-4 py-2 text-xs font-bold text-red-700 transition hover:bg-[#ffe3e3]"
                >
                  Remove
                </button>
              )}
            </div>
          )}
        </div>
      </div>

      {payOpen && payable && (
        <StaffPayModal
          gymId={gymId}
          staff={[payable]}
          initialSelected={payable}
          onClose={() => setPayOpen(false)}
          onPaid={() => {}}
        />
      )}
    </>,
    document.body,
  );
}
