"use client";

import { useRef, useState } from "react";
import { createPortal } from "react-dom";
import { CircleCheck, Download, FileSpreadsheet, Upload, X } from "lucide-react";
import ErrorBanner from "@/components/dashboard/ErrorBanner";
import {
  BULK_IMPORT_COLUMNS,
  bulkImportMembers,
  downloadBulkImportTemplate,
  type BulkImportResult,
} from "@/lib/members";

function formatBytes(bytes: number) {
  if (bytes < 1024) return `${bytes} B`;
  return `${(bytes / 1024).toFixed(1)} KB`;
}

export default function BulkAddMembersModal({
  gymId,
  onClose,
  onImported,
}: {
  gymId: number;
  onClose: () => void;
  onImported: () => void;
}) {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  const [uploading, setUploading] = useState(false);
  const [templateLoading, setTemplateLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<BulkImportResult | null>(null);

  const handleDownloadTemplate = async () => {
    setTemplateLoading(true);
    setError(null);
    try {
      const blob = await downloadBulkImportTemplate(gymId);
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = "gymsuit-member-import-template.xlsx";
      link.click();
      URL.revokeObjectURL(url);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not download the template.");
    } finally {
      setTemplateLoading(false);
    }
  };

  const handleUpload = async () => {
    if (!file) {
      setError("Choose an Excel file first.");
      return;
    }
    setUploading(true);
    setError(null);
    try {
      const res = await bulkImportMembers(gymId, file);
      setResult(res);
      if (res.imported > 0) onImported();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not upload this file.");
    } finally {
      setUploading(false);
    }
  };

  return createPortal(
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#141410]/50 p-4">
      <div className="max-h-[90vh] w-full max-w-2xl overflow-y-auto border border-[#d8d8d1] bg-white">
        <div className="flex items-center justify-between border-b border-[#e5e5de] p-5">
          <div>
            <p className="ledger-label">Members · Bulk add</p>
            <h2 className="mt-2 text-lg font-bold tracking-[-0.02em]">
              {result ? "Import finished" : "Add many members at once"}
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

        {result ? (
          <div className="flex flex-col gap-5 p-5">
            <div className="flex items-start gap-3 rounded-xl border border-[#d8d8d1] bg-[#fafaf6] p-4">
              <CircleCheck className="mt-0.5 size-5 shrink-0 text-emerald-700" />
              <p className="text-sm text-[#4a4a44]">
                <strong className="text-[#24241f]">
                  {result.imported} of {result.totalRows} member{result.totalRows === 1 ? "" : "s"} added
                </strong>
                {result.failed > 0
                  ? ` — ${result.failed} row${result.failed === 1 ? "" : "s"} skipped. Fix those rows and upload again; the members already added won't be added twice.`
                  : " — every row went in. They each have an active plan until their expiry date."}
              </p>
            </div>

            {result.errors.length > 0 && (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead>
                    <tr className="text-[10px] uppercase tracking-[0.12em] text-stone-500">
                      <th className="py-2 pr-3 font-bold">Row</th>
                      <th className="py-2 pr-3 font-bold">Email</th>
                      <th className="py-2 font-bold">Why it was skipped</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-stone-100">
                    {result.errors.map((e) => (
                      <tr key={`${e.row}-${e.email}`}>
                        <td className="py-2 pr-3 text-stone-500">{e.row}</td>
                        <td className="py-2 pr-3 text-stone-900">{e.email || "—"}</td>
                        <td className="py-2 text-stone-700">{e.message}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}

            <div className="flex items-center justify-end gap-2 border-t border-[#e5e5de] pt-5">
              <button
                type="button"
                onClick={onClose}
                className="flex h-9 items-center gap-2 bg-[#c7f36a] px-4 text-xs font-bold text-[#25251f] transition hover:bg-[#d8ff8a]"
              >
                Done
              </button>
            </div>
          </div>
        ) : (
          <div className="flex flex-col gap-6 p-5">
            <p className="text-sm text-[#5a5a54]">
              Upload an Excel file of the gym&apos;s existing members. Each row becomes a member with an
              active plan that runs until that member&apos;s own expiry date — no payment is taken for
              them here.
            </p>

            <div>
              <input
                ref={fileInputRef}
                type="file"
                accept=".xlsx,.xls"
                className="hidden"
                onChange={(e) => {
                  setFile(e.target.files?.[0] ?? null);
                  setError(null);
                }}
              />
              <button
                type="button"
                onClick={() => fileInputRef.current?.click()}
                className="flex w-full items-center gap-3 rounded-xl border border-dashed border-[#d8d8d1] bg-[#fafaf6] p-4 text-left transition hover:border-[#24241f]"
              >
                <FileSpreadsheet className="size-6 shrink-0 text-[#76766f]" />
                <span className="min-w-0 flex-1">
                  {file ? (
                    <>
                      <span className="block truncate text-sm font-bold text-[#24241f]">{file.name}</span>
                      <span className="text-xs text-[#76766f]">{formatBytes(file.size)} · Excel file</span>
                    </>
                  ) : (
                    <>
                      <span className="block text-sm font-bold text-[#24241f]">Choose an Excel file</span>
                      <span className="text-xs text-[#76766f]">.xlsx or .xls, up to 500 members</span>
                    </>
                  )}
                </span>
                <Upload className="size-4 shrink-0 text-[#76766f]" />
              </button>
            </div>

            <div className="flex flex-col gap-3 rounded-xl border border-[#d8d8d1] p-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <p className="text-[11px] font-bold uppercase tracking-[0.12em] text-[#76766f]">
                  Excel format
                </p>
                <button
                  type="button"
                  onClick={handleDownloadTemplate}
                  disabled={templateLoading}
                  className="flex h-8 items-center gap-1.5 rounded-full border border-[#d8d8d1] px-3 text-xs font-bold text-[#24241f] transition hover:bg-[#f7f7f2] disabled:opacity-60"
                >
                  <Download className="size-3.5" />
                  {templateLoading ? "Downloading…" : "Download template"}
                </button>
              </div>

              <div className="overflow-x-auto">
                <table className="w-full min-w-[520px] text-left text-sm">
                  <thead>
                    <tr className="text-[10px] uppercase tracking-[0.12em] text-stone-500">
                      <th className="py-2 pr-3 font-bold">Column</th>
                      <th className="py-2 pr-3 font-bold">Required</th>
                      <th className="py-2 font-bold">Format</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-stone-100">
                    {BULK_IMPORT_COLUMNS.map((column) => (
                      <tr key={column.name}>
                        <td className="py-2 pr-3 font-semibold text-stone-900">{column.name}</td>
                        <td className="py-2 pr-3">
                          <span
                            className={`rounded-full px-2 py-0.5 text-[11px] font-bold ${
                              column.required ? "bg-[#ffe3e3] text-red-700" : "bg-stone-100 text-stone-600"
                            }`}
                          >
                            {column.required ? "Required" : "Optional"}
                          </span>
                        </td>
                        <td className="py-2 text-stone-600">{column.format}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              <ul className="list-disc space-y-1 pl-5 text-xs leading-relaxed text-[#76766f]">
                <li>The first row must be the column headers above; one member per row after that.</li>
                <li>Dates are YYYY-MM-DD — a real Excel date cell works too.</li>
                <li>Plan name must match an active plan in this gym exactly, including spelling.</li>
                <li>The email becomes the member&apos;s login and must not already exist in GymSuit.</li>
                <li>Rows with a problem are skipped and listed here — the good rows still go in.</li>
              </ul>
            </div>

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
                type="button"
                onClick={handleUpload}
                disabled={!file || uploading}
                className="flex h-9 items-center gap-2 bg-[#c7f36a] px-4 text-xs font-bold text-[#25251f] transition hover:bg-[#d8ff8a] disabled:opacity-60"
              >
                {uploading ? "Adding members…" : "Upload & add members"}
              </button>
            </div>
          </div>
        )}
      </div>
    </div>,
    document.body
  );
}
