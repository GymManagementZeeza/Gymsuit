"use client";

import { useState } from "react";
import { createPortal } from "react-dom";
import { Download, X } from "lucide-react";
import ErrorBanner from "@/components/dashboard/ErrorBanner";
import {
  adjustStaffVisit,
  checkOutStaffVisit,
  getStaffAttendanceReport,
  type StaffAttendanceReport,
  type StaffVisit,
} from "@/lib/staffAttendance";

function isoDay(date: Date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}

function hoursLabel(minutes: number) {
  return `${Math.floor(minutes / 60)}h ${String(minutes % 60).padStart(2, "0")}m`;
}

function csvCell(value: string | number) {
  const text = String(value);
  return /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
}

function timeOf(iso: string) {
  return new Date(iso).toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });
}

function localInput(iso: string | null) {
  return iso ? iso.slice(0, 16) : "";
}

/** One visit with its times, and the controls to correct them or check out a forgotten exit. */
function VisitLine({ gymId, visit, onChanged }: { gymId: number; visit: StaffVisit; onChanged: () => void }) {
  const [editing, setEditing] = useState(false);
  const [inTime, setInTime] = useState(localInput(visit.checkInTime));
  const [outTime, setOutTime] = useState(localInput(visit.checkOutTime));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const run = async (action: () => Promise<unknown>) => {
    setBusy(true);
    setError(null);
    try {
      await action();
      setEditing(false);
      onChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save that change.");
    } finally {
      setBusy(false);
    }
  };

  const day = new Date(visit.checkInTime).toLocaleDateString(undefined, { day: "numeric", month: "short" });
  const small = "rounded-full px-3 py-1.5 text-[11px] font-bold transition disabled:opacity-50";

  return (
    <div className="py-2.5">
      {editing ? (
        <div className="space-y-2">
          <div className="flex flex-wrap gap-2">
            <label className="min-w-40 flex-1 text-[10px] font-bold uppercase tracking-[0.12em] text-stone-500">
              In
              <input type="datetime-local" value={inTime} onChange={(e) => setInTime(e.target.value)}
                className="mt-1 w-full rounded-xl border border-stone-200 px-2 py-1.5 text-xs font-semibold text-stone-900" />
            </label>
            <label className="min-w-40 flex-1 text-[10px] font-bold uppercase tracking-[0.12em] text-stone-500">
              Out (empty = still in)
              <input type="datetime-local" value={outTime} onChange={(e) => setOutTime(e.target.value)}
                className="mt-1 w-full rounded-xl border border-stone-200 px-2 py-1.5 text-xs font-semibold text-stone-900" />
            </label>
          </div>
          <div className="flex gap-2">
            <button type="button" disabled={busy || !inTime} className={`${small} bg-[#c7f36a] text-stone-900`}
              onClick={() => run(() => adjustStaffVisit(gymId, visit.id, inTime, outTime || null))}>
              {busy ? "Saving…" : "Save"}
            </button>
            <button type="button" disabled={busy} className={`${small} bg-stone-100 text-stone-700`}
              onClick={() => setEditing(false)}>
              Cancel
            </button>
          </div>
        </div>
      ) : (
        <div className="flex flex-wrap items-center gap-2 text-xs">
          <span className="w-14 font-bold text-stone-900">{day}</span>
          <span className="text-stone-600">
            {timeOf(visit.checkInTime)} – {visit.checkOutTime ? timeOf(visit.checkOutTime) : "no exit scan"}
          </span>
          {visit.checkOutTime && <span className="text-stone-400">{hoursLabel(visit.minutes)}</span>}
          <span className="flex-1" />
          {!visit.checkOutTime && (
            <button type="button" disabled={busy} className={`${small} bg-[#c7f36a] text-stone-900`}
              onClick={() => run(() => checkOutStaffVisit(gymId, visit.id))}>
              Check out now
            </button>
          )}
          <button type="button" disabled={busy} className={`${small} bg-stone-100 text-stone-700`}
            onClick={() => setEditing(true)}>
            Adjust time
          </button>
        </div>
      )}
      {error && <p className="mt-1 text-xs font-medium text-red-600">{error}</p>}
    </div>
  );
}

/** Staff attendance over a period: a summary per person, and a CSV with every visit. */
export default function StaffAttendanceReportModal({ gymId, onClose }: { gymId: number; onClose: () => void }) {
  const today = new Date();
  const [from, setFrom] = useState(isoDay(new Date(today.getFullYear(), today.getMonth(), 1)));
  const [to, setTo] = useState(isoDay(today));
  const [report, setReport] = useState<StaffAttendanceReport | null>(null);
  const [openKey, setOpenKey] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const run = async () => {
    setError(null);
    setLoading(true);
    try {
      setReport(await getStaffAttendanceReport(gymId, from, to));
    } catch (err) {
      setReport(null);
      setError(err instanceof Error ? err.message : "Could not load the attendance report.");
    } finally {
      setLoading(false);
    }
  };

  const download = () => {
    if (!report) return;
    const lines = [["Name", "Role", "Date", "In", "Out", "Minutes"].join(",")];
    for (const row of report.rows) {
      if (row.visits.length === 0) {
        lines.push([row.name, row.role, "", "", "", 0].map(csvCell).join(","));
      }
      for (const visit of row.visits) {
        lines.push(
          [
            row.name,
            row.role,
            visit.checkInTime.slice(0, 10),
            timeOf(visit.checkInTime),
            visit.checkOutTime ? timeOf(visit.checkOutTime) : "",
            visit.checkOutTime ? visit.minutes : "",
          ]
            .map(csvCell)
            .join(","),
        );
      }
    }
    const blob = new Blob([lines.join("\n")], { type: "text/csv;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `staff-attendance-${report.from}-to-${report.to}.csv`;
    link.click();
    URL.revokeObjectURL(url);
  };

  const inputClass = "mt-1 w-full rounded-xl border border-stone-200 bg-white px-3 py-2 text-sm font-semibold text-stone-900";

  return createPortal(
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#141410]/50 p-4">
      <div className="max-h-[90vh] w-full max-w-xl overflow-y-auto rounded-[1.75rem] bg-white shadow-xl">
        <div className="flex items-start justify-between gap-3 border-b border-stone-100 p-5">
          <div>
            <p className="text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">Staff</p>
            <h2 className="mt-1 text-xl font-black tracking-tight text-stone-900">Attendance report</h2>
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

        <div className="space-y-4 p-5">
          <div className="flex flex-wrap items-end gap-3">
            <label className="min-w-32 flex-1 text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">
              From
              <input type="date" className={inputClass} value={from} max={to} onChange={(e) => setFrom(e.target.value)} />
            </label>
            <label className="min-w-32 flex-1 text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">
              To
              <input type="date" className={inputClass} value={to} min={from} onChange={(e) => setTo(e.target.value)} />
            </label>
            <button
              type="button"
              onClick={run}
              disabled={loading || !from || !to}
              className="rounded-full bg-[#c7f36a] px-5 py-2.5 text-sm font-bold text-stone-900 transition hover:brightness-95 disabled:opacity-50"
            >
              {loading ? "Loading…" : "Get report"}
            </button>
          </div>

          {error && <ErrorBanner message={error} />}

          {report && (
            <>
              {report.rows.length === 0 ? (
                <p className="text-sm text-stone-500">No staff to report on.</p>
              ) : (
                <div className="divide-y divide-stone-100 rounded-2xl border border-stone-100">
                  {report.rows.map((row) => {
                    const key = `${row.kind}-${row.staffId}`;
                    return (
                      <div key={key}>
                        <button
                          type="button"
                          onClick={() => setOpenKey(openKey === key ? null : key)}
                          className="flex w-full items-center gap-3 p-4 text-left transition hover:bg-stone-50"
                        >
                          <div className="min-w-0 flex-1">
                            <p className="truncate text-sm font-bold text-stone-900">{row.name}</p>
                            <p className="mt-0.5 text-xs text-stone-500">{row.role}</p>
                          </div>
                          <div className="text-right">
                            <p className="text-sm font-black text-stone-900">
                              {row.daysPresent} day{row.daysPresent === 1 ? "" : "s"}
                            </p>
                            <p className="mt-0.5 text-xs text-stone-500">{hoursLabel(row.totalMinutes)}</p>
                          </div>
                        </button>
                        {openKey === key && (
                          <div className="divide-y divide-stone-100 border-t border-stone-100 bg-stone-50/60 px-4">
                            {row.visits.length === 0 && (
                              <p className="py-3 text-xs text-stone-500">No visits in this period.</p>
                            )}
                            {row.visits.map((visit) => (
                              <VisitLine key={visit.id} gymId={gymId} visit={visit} onChanged={run} />
                            ))}
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
              <p className="text-xs text-stone-500">
                Tap a person to see their visits, adjust times, or check out a forgotten exit. Hours only count visits with an exit.
              </p>
              <button
                type="button"
                onClick={download}
                className="inline-flex items-center gap-2 rounded-full bg-stone-100 px-4 py-2.5 text-sm font-bold text-stone-700 transition hover:bg-stone-200"
              >
                <Download className="size-4" /> Download CSV
              </button>
            </>
          )}
        </div>
      </div>
    </div>,
    document.body,
  );
}
