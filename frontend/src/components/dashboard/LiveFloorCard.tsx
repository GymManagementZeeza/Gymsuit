"use client";

/* Overview card for who is in the gym right now; opens a modal with staff and customers. */
import { useCallback, useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { Activity, ChevronRight, UserRound, UsersRound, X } from "lucide-react";
import { useLanguage } from "@/lib/i18n/LanguageContext";
import { useSession } from "@/hooks/useSession";
import { listActiveCheckIns, type CheckIn } from "@/lib/checkins";
import { listMembers, type Member } from "@/lib/members";
import { checkOutStaffVisit, listPresentStaff, type PresentStaff } from "@/lib/staffAttendance";

function formatTime(iso: string) {
  return new Date(iso).toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });
}

function formatDuration(iso: string) {
  const minutes = Math.max(0, Math.floor((Date.now() - new Date(iso).getTime()) / 60000));
  const hours = Math.floor(minutes / 60);
  return hours > 0 ? `${hours}h ${String(minutes % 60).padStart(2, "0")}m` : `${minutes}m`;
}

export default function LiveFloorCard() {
  const session = useSession();
  const gymId = session?.gymId ?? null;
  const { t } = useLanguage();
  const [checkIns, setCheckIns] = useState<CheckIn[] | null>(null);
  const [members, setMembers] = useState<Map<number, Member>>(new Map());
  const [staff, setStaff] = useState<PresentStaff[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [open, setOpen] = useState(false);
  const [checkingOut, setCheckingOut] = useState<number | null>(null);
  const canAdjust = session?.role === "OWNER" || session?.role === "MANAGER";

  const handleStaffCheckOut = async (visitId: number) => {
    if (gymId === null) return;
    setCheckingOut(visitId);
    try {
      await checkOutStaffVisit(gymId, visitId);
      setStaff((prev) => (prev ?? []).filter((p) => p.visitId !== visitId));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not check that person out.");
    } finally {
      setCheckingOut(null);
    }
  };

  const load = useCallback(() => {
    if (gymId === null) return;
    Promise.all([listActiveCheckIns(gymId), listMembers(gymId)])
      .then(([active, memberList]) => {
        setCheckIns(active);
        setMembers(new Map(memberList.map((m) => [m.id, m])));
        setError(null);
      })
      .catch((err) => setError(err instanceof Error ? err.message : "Could not load who is in the gym."));
    listPresentStaff(gymId)
      .then(setStaff)
      .catch(() => setStaff([]));
  }, [gymId]);

  useEffect(() => {
    load();
    const interval = setInterval(load, 30000);
    return () => clearInterval(interval);
  }, [load]);

  const customers = checkIns?.length ?? 0;

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        className="flex w-full items-center gap-4 rounded-[1.75rem] bg-white p-5 text-left text-stone-900 shadow-[0_2px_16px_rgba(20,20,16,0.06)] transition hover:-translate-y-0.5"
      >
        <span className="grid size-11 shrink-0 place-items-center rounded-2xl bg-[#c7f36a] text-stone-900">
          <Activity className="size-5" />
        </span>
        <span className="min-w-0 flex-1">
          <span className="block text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">
            {t.dashboard.liveFloor}
          </span>
          <span className="mt-1 block text-lg font-black tracking-tight">
            {checkIns === null ? "…" : `${customers} in the gym`}
          </span>
        </span>
        <ChevronRight className="size-5 shrink-0 text-stone-400" />
      </button>

      {open &&
        createPortal(
          <div
            className="fixed inset-0 z-50 flex items-center justify-center bg-[#141410]/50 p-4"
            onClick={() => setOpen(false)}
          >
            <div
              className="max-h-[90vh] w-full max-w-md overflow-y-auto rounded-[1.75rem] bg-white shadow-xl"
              onClick={(e) => e.stopPropagation()}
            >
              <div className="flex items-start justify-between gap-3 border-b border-stone-100 p-5">
                <div>
                  <p className="text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">
                    {t.dashboard.liveFloor}
                  </p>
                  <h2 className="mt-1 text-xl font-black tracking-tight text-stone-900">Who&apos;s in the gym</h2>
                </div>
                <button
                  type="button"
                  onClick={() => setOpen(false)}
                  className="grid size-8 shrink-0 place-items-center rounded-full transition hover:bg-stone-100"
                  aria-label="Close"
                >
                  <X className="size-4" />
                </button>
              </div>

              <div className="grid grid-cols-2 divide-x divide-stone-100 border-b border-stone-100">
                <div className="p-5">
                  <p className="text-4xl font-black tracking-tight text-stone-900">{staff === null ? "…" : staff.length}</p>
                  <p className="mt-1 text-[10px] font-bold uppercase tracking-[0.12em] text-stone-400">Staff</p>
                </div>
                <div className="p-5">
                  <p className="text-4xl font-black tracking-tight text-stone-900">
                    {checkIns === null ? "…" : customers}
                  </p>
                  <p className="mt-1 text-[10px] font-bold uppercase tracking-[0.12em] text-stone-400">Customers</p>
                </div>
              </div>

              {error && <p className="bg-[#ffe3e3] px-5 py-3 text-sm font-medium text-[#7f1d1d]">{error}</p>}

              <section className="p-5">
                <h3 className="flex items-center gap-2 text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">
                  <UserRound className="size-3.5" /> Staff
                </h3>
                {staff !== null && staff.length === 0 && (
                  <p className="mt-2 text-sm text-stone-500">No staff have scanned in right now.</p>
                )}
                <ul className="mt-2 divide-y divide-stone-100">
                  {(staff ?? []).map((person) => (
                    <li className="flex items-center gap-3 py-3" key={`${person.kind}-${person.staffId}`}>
                      <span className="grid size-9 shrink-0 place-items-center rounded-full bg-[#c7f36a] text-[10px] font-bold text-stone-900">
                        {person.name
                          .split(" ")
                          .map((w) => w[0] ?? "")
                          .slice(0, 2)
                          .join("")
                          .toUpperCase()}
                      </span>
                      <div className="min-w-0 flex-1">
                        <p className="truncate text-sm font-bold text-stone-900">{person.name}</p>
                        <p className="mt-0.5 text-[11px] text-stone-500">
                          {person.role} · In at {formatTime(person.checkInTime)}
                        </p>
                      </div>
                      <p className="mono text-[11px] font-bold text-stone-600">{formatDuration(person.checkInTime)}</p>
                      {canAdjust && (
                        <button
                          type="button"
                          disabled={checkingOut === person.visitId}
                          onClick={() => handleStaffCheckOut(person.visitId)}
                          className="shrink-0 rounded-full bg-stone-100 px-3 py-1.5 text-[11px] font-bold text-stone-700 transition hover:bg-stone-200 disabled:opacity-50"
                        >
                          {checkingOut === person.visitId ? "…" : "Check out"}
                        </button>
                      )}
                    </li>
                  ))}
                </ul>
              </section>

              <section className="border-t border-stone-100 p-5">
                <h3 className="flex items-center gap-2 text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">
                  <UsersRound className="size-3.5" /> Customers
                </h3>
                {checkIns !== null && checkIns.length === 0 && (
                  <p className="mt-2 text-sm text-stone-500">Nobody is checked in right now.</p>
                )}
                <ul className="mt-2 divide-y divide-stone-100">
                  {(checkIns ?? []).map((entry) => {
                    const member = members.get(entry.memberId);
                    return (
                      <li className="flex items-center gap-3 py-3" key={entry.id}>
                        <span className="grid size-9 shrink-0 place-items-center rounded-full bg-stone-100 text-[10px] font-bold text-stone-700">
                          {member ? `${member.firstName[0] ?? ""}${member.lastName[0] ?? ""}`.toUpperCase() : "—"}
                        </span>
                        <div className="min-w-0 flex-1">
                          <p className="truncate text-sm font-bold text-stone-900">
                            {member ? `${member.firstName} ${member.lastName}` : `Member #${entry.memberId}`}
                          </p>
                          <p className="mt-0.5 text-[11px] text-stone-500">In at {formatTime(entry.checkInTime)}</p>
                        </div>
                        <p className="mono text-[11px] font-bold text-stone-600">{formatDuration(entry.checkInTime)}</p>
                      </li>
                    );
                  })}
                </ul>
              </section>
            </div>
          </div>,
          document.body,
        )}
    </>
  );
}
