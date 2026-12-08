"use client";

/* Who came in and when they left, for any date range. Built from check-in records (device scans and manual). */
import { useEffect, useState } from "react";
import { FlexCard, FlexEmptyState } from "@/components/dashboard/ui";
import { listCheckInsSince, type CheckIn } from "@/lib/checkins";
import type { Member } from "@/lib/members";

const microLabel = "text-[11px] font-bold uppercase tracking-[0.12em] text-stone-400";
const input = "rounded-xl border border-stone-200 bg-white px-3 py-1.5 text-sm text-stone-900";

/** The server closes a forgotten visit after this long. */
const AUTO_CHECKOUT_MS = 4 * 60 * 60 * 1000;

const dayValue = (date: Date) =>
  `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;

const time = (iso: string) => new Date(iso).toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });
const day = (iso: string) => new Date(iso).toLocaleDateString(undefined, { day: "numeric", month: "short" });

function duration(visit: CheckIn) {
  if (!visit.checkOutTime) return "—";
  const minutes = Math.round((new Date(visit.checkOutTime).getTime() - new Date(visit.checkInTime).getTime()) / 60000);
  return minutes < 60 ? `${minutes}m` : `${Math.floor(minutes / 60)}h ${String(minutes % 60).padStart(2, "0")}m`;
}

function exit(visit: CheckIn) {
  if (!visit.checkOutTime) return <span className="font-bold text-green-700">Still in</span>;
  const auto = new Date(visit.checkOutTime).getTime() - new Date(visit.checkInTime).getTime() === AUTO_CHECKOUT_MS;
  const sameDay = day(visit.checkOutTime) === day(visit.checkInTime);
  return (
    <>
      {sameDay ? "" : `${day(visit.checkOutTime)}, `}
      {time(visit.checkOutTime)}
      {auto && <span className="ml-1 text-[10px] font-bold uppercase text-stone-400">auto</span>}
    </>
  );
}

export default function EntryExitLog({ gymId, members }: { gymId: number; members: Map<number, Member> }) {
  const today = dayValue(new Date());
  const [from, setFrom] = useState(today);
  const [to, setTo] = useState(today);
  const [result, setResult] = useState<{ key: string; visits: CheckIn[]; error: string | null } | null>(null);
  const key = `${gymId}:${from}:${to}`;

  useEffect(() => {
    let current = true;
    const load = () => {
      const start = new Date(`${from}T00:00:00`);
      const end = new Date(`${to}T23:59:59.999`);
      // The API returns check-ins strictly after the given time, with no upper bound.
      listCheckInsSince(gymId, new Date(start.getTime() - 1000))
        .then((all) => {
          const visits = all.filter((v) => new Date(v.checkInTime) <= end).reverse();
          if (current) setResult({ key, visits, error: null });
        })
        .catch((err) => {
          const error = err instanceof Error ? err.message : "Could not load the log.";
          if (current) setResult({ key, visits: [], error });
        });
    };
    load();
    const interval = setInterval(load, 30000);
    return () => {
      current = false;
      clearInterval(interval);
    };
  }, [gymId, from, to, key]);

  // Until the answer for the chosen dates arrives, don't show another range's rows.
  const shown = result?.key === key ? result : null;

  const nameFor = (id: number) => {
    const member = members.get(id);
    return member ? `${member.firstName} ${member.lastName}` : `Member #${id}`;
  };

  return (
    <FlexCard className="overflow-hidden p-0">
      <div className="flex flex-wrap items-end justify-between gap-3 p-5">
        <div>
          <p className={microLabel}>Entry and exit log</p>
          <h2 className="mt-1.5 text-lg font-black tracking-tight text-stone-900">
            {shown ? `${shown.visits.length} visit${shown.visits.length === 1 ? "" : "s"}` : "Loading…"}
          </h2>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <label className="flex items-center gap-2 text-[11px] font-bold text-stone-500">
            From
            <input type="date" className={input} value={from} max={today} onChange={(e) => {
              if (!e.target.value) return;
              setFrom(e.target.value);
              if (e.target.value > to) setTo(e.target.value);
            }} />
          </label>
          <label className="flex items-center gap-2 text-[11px] font-bold text-stone-500">
            To
            <input type="date" className={input} value={to} max={today} onChange={(e) => {
              if (!e.target.value) return;
              setTo(e.target.value);
              if (e.target.value < from) setFrom(e.target.value);
            }} />
          </label>
        </div>
      </div>

      {shown?.error && <p className="border-t border-stone-100 px-5 py-3 text-sm font-medium text-red-600">{shown.error}</p>}
      {shown && !shown.error && shown.visits.length === 0 && (
        <div className="px-5 pb-5">
          <FlexEmptyState title="No visits on these dates." />
        </div>
      )}

      {shown && shown.visits.length > 0 && (
        <div className="max-h-[28rem] overflow-auto border-t border-stone-100">
          <table className="w-full text-left text-sm text-stone-700">
            <thead className="sticky top-0 bg-white">
              <tr>
                {["Member", "Date", "Entry", "Exit", "Duration"].map((heading) => (
                  <th key={heading} scope="col" className={`${microLabel} px-5 py-3`}>{heading}</th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {shown.visits.map((visit) => (
                <tr key={visit.id}>
                  <td className="px-5 py-3 font-bold text-stone-900">{nameFor(visit.memberId)}</td>
                  <td className="whitespace-nowrap px-5 py-3">{day(visit.checkInTime)}</td>
                  <td className="whitespace-nowrap px-5 py-3">{time(visit.checkInTime)}</td>
                  <td className="whitespace-nowrap px-5 py-3">{exit(visit)}</td>
                  <td className="mono whitespace-nowrap px-5 py-3 text-[11px]">{duration(visit)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </FlexCard>
  );
}
