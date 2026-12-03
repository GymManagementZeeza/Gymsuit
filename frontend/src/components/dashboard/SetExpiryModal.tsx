"use client";

import { useState } from "react";
import { createPortal } from "react-dom";
import { X } from "lucide-react";
import ErrorBanner from "@/components/dashboard/ErrorBanner";
import type { Member } from "@/lib/members";
import { setMemberExpiry, type MemberSubscription } from "@/lib/memberSubscriptions";

/** Today in the browser's local time, as yyyy-MM-dd for a date input. */
function todayIso() {
  const now = new Date();
  const local = new Date(now.getTime() - now.getTimezoneOffset() * 60_000);
  return local.toISOString().slice(0, 10);
}

/**
 * Lets staff set a member's membership expiry by hand, overriding the plan's own end date.
 * For a plan still awaiting payment, saving activates it until the chosen date.
 */
export default function SetExpiryModal({
  gymId,
  member,
  subscription,
  onClose,
  onSaved,
}: {
  gymId: number;
  member: Member;
  /** The member's active plan, or the one awaiting payment. */
  subscription: MemberSubscription;
  onClose: () => void;
  onSaved: () => void;
}) {
  const awaitingPayment = subscription.status === "PENDING";
  const [expiryDate, setExpiryDate] = useState(subscription.currentPeriodEnd ?? "");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // An active plan may end any day from its current period's start; a pending one from today.
  const minDate = (!awaitingPayment && subscription.currentPeriodStart) || todayIso();

  const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!expiryDate) return;
    setSaving(true);
    setError(null);
    try {
      await setMemberExpiry(gymId, member.id, expiryDate);
      onSaved();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not set the expiry date.");
      setSaving(false);
    }
  };

  return createPortal(
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#141410]/50 p-4">
      <div className="max-h-[90vh] w-full max-w-md overflow-y-auto border border-[#d8d8d1] bg-white">
        <div className="flex items-center justify-between border-b border-[#e5e5de] p-5">
          <div>
            <p className="ledger-label">Membership expiry</p>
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

        <form className="flex flex-col gap-5 p-5" onSubmit={handleSubmit}>
          <div className="text-xs leading-relaxed text-[#76766f]">
            <p>
              <span className="font-bold text-[#24241f]">{subscription.planName}</span>
              {subscription.currentPeriodEnd
                ? ` — the plan currently ends on ${subscription.currentPeriodEnd}.`
                : " — awaiting payment."}
            </p>
            <p className="mt-2">
              {awaitingPayment
                ? "Setting a date marks this plan as paid outside GymSuit and makes it active from today until that date."
                : "This overrides the date the plan worked out. Renewals continue from the new date."}
            </p>
          </div>

          <label className="flex flex-col gap-1.5">
            <span className="text-[10px] font-bold uppercase tracking-[0.1em] text-[#76766f]">Expires on</span>
            <input
              type="date"
              required
              min={minDate}
              value={expiryDate}
              onChange={(event) => setExpiryDate(event.target.value)}
              className="h-10 border border-[#d8d8d1] bg-white px-3 text-sm outline-none transition-colors focus:border-[#24241f]"
            />
          </label>

          {error && <ErrorBanner message={error} />}

          <div className="flex items-center justify-end gap-2 border-t border-[#e5e5de] pt-5">
            <button
              type="button"
              onClick={onClose}
              className="h-9 border border-[#d8d8d1] px-4 text-xs font-bold transition hover:bg-[#f7f7f2]"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={saving || !expiryDate}
              className="flex h-9 items-center gap-2 bg-[#c7f36a] px-4 text-xs font-bold text-[#25251f] transition hover:bg-[#d8ff8a] disabled:opacity-60"
            >
              {saving ? "Saving…" : "Save expiry date"}
            </button>
          </div>
        </form>
      </div>
    </div>,
    document.body
  );
}
