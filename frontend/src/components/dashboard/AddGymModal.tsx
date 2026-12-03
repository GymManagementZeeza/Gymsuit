"use client";

import { useState } from "react";
import { createPortal } from "react-dom";
import { X } from "lucide-react";
import ErrorBanner from "@/components/dashboard/ErrorBanner";
import { createMyGym, type Gym } from "@/lib/gyms";

function Field({
  label,
  name,
  required,
  type = "text",
  placeholder,
}: {
  label: string;
  name: string;
  required?: boolean;
  type?: string;
  placeholder?: string;
}) {
  return (
    <label className="flex flex-col gap-1.5">
      <span className="text-[10px] font-bold uppercase tracking-[0.1em] text-[#76766f]">{label}</span>
      <input
        type={type}
        name={name}
        required={required}
        placeholder={placeholder}
        className="h-10 border border-[#d8d8d1] bg-white px-3 text-sm outline-none transition-colors focus:border-[#24241f]"
      />
    </label>
  );
}

/** An owner adds another gym they run. It starts on the Free plan; they set it up after switching to it. */
export default function AddGymModal({ onClose, onCreated }: { onClose: () => void; onCreated: (gym: Gym) => void }) {
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setError(null);
    setLoading(true);

    const data = new FormData(event.currentTarget);
    const value = (key: string) => ((data.get(key) as string | null) ?? "").trim() || undefined;
    try {
      const created = await createMyGym({
        name: (data.get("name") as string).trim(),
        addressLine: value("addressLine"),
        city: value("city"),
        state: value("state"),
        postalCode: value("postalCode"),
        country: value("country") ?? "India",
        phone: value("phone"),
        email: value("email"),
      });
      onCreated(created);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not add the gym.");
      setLoading(false);
    }
  };

  return createPortal(
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#141410]/50 p-4">
      <div className="max-h-[90vh] w-full max-w-xl overflow-y-auto border border-[#d8d8d1] bg-white">
        <div className="flex items-center justify-between border-b border-[#e5e5de] p-5">
          <div>
            <p className="ledger-label">Your gyms</p>
            <h2 className="mt-2 text-lg font-bold tracking-[-0.02em]">Add a gym</h2>
            <p className="mt-1 text-xs text-[#76766f]">
              It starts on the Free plan. Switch to it from the sidebar to add plans, members and staff.
            </p>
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

        <form className="flex flex-col gap-6 p-5" onSubmit={handleSubmit}>
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Gym name" name="name" required />
            <Field label="Phone" name="phone" type="tel" />
            <Field label="Contact email" name="email" type="email" />
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Address" name="addressLine" />
            <Field label="City" name="city" />
            <Field label="State" name="state" />
            <div className="grid grid-cols-2 gap-3">
              <Field label="Postal code" name="postalCode" />
              <Field label="Country" name="country" placeholder="India" />
            </div>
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
              type="submit"
              disabled={loading}
              className="flex h-9 items-center gap-2 bg-[#c7f36a] px-4 text-xs font-bold text-[#25251f] transition hover:bg-[#d8ff8a] disabled:opacity-60"
            >
              {loading ? "Adding…" : "Add gym"}
            </button>
          </div>
        </form>
      </div>
    </div>,
    document.body
  );
}
