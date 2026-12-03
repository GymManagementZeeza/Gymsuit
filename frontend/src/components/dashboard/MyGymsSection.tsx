"use client";

import { useEffect, useState } from "react";
import { Building2, Plus } from "lucide-react";
import { FlexButton, FlexCard, FlexIconBadge, FlexPill } from "@/components/dashboard/ui";
import AddGymModal from "@/components/dashboard/AddGymModal";
import ErrorBanner from "@/components/dashboard/ErrorBanner";
import { switchToGym } from "@/lib/auth";
import { listMyGyms, type Gym } from "@/lib/gyms";

function gymLocation(gym: Gym) {
  return [gym.city, gym.state].filter(Boolean).join(", ") || "No address yet";
}

/** Settings → Your gyms: every gym the owner runs, which one is open, and adding another. Owner only. */
export default function MyGymsSection({ activeGymId }: { activeGymId: number | null }) {
  const [gyms, setGyms] = useState<Gym[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);

  useEffect(() => {
    listMyGyms()
      .then(setGyms)
      .catch((err) => setError(err instanceof Error ? err.message : "Could not load your gyms."));
  }, []);

  return (
    <FlexCard className="scroll-mt-24" id="gyms">
      <div className="flex flex-col gap-3 pb-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-[11px] font-bold uppercase tracking-[0.12em] text-stone-500">
            {gyms ? `${gyms.length} ${gyms.length === 1 ? "gym" : "gyms"}` : "Your gyms"}
          </p>
          <h2 className="mt-1 text-lg font-black tracking-tight text-stone-900">Your gyms</h2>
          <p className="mt-1 text-xs text-stone-500">
            Run more than one gym from one login. Each gym keeps its own members, staff, plans and payments.
          </p>
        </div>
        <FlexButton variant="lime" onClick={() => setAdding(true)}>
          <Plus className="size-4" />
          Add a gym
        </FlexButton>
      </div>

      {error && (
        <div className="pb-2">
          <ErrorBanner message={error} />
        </div>
      )}

      <div className="divide-y divide-stone-100">
        {gyms === null && !error && <p className="py-4 text-xs text-stone-500">Loading…</p>}
        {gyms?.map((gym) => {
          const active = gym.id === activeGymId;
          return (
            <div key={gym.id} className="flex flex-col gap-4 py-4 sm:flex-row sm:items-center">
              <FlexIconBadge>
                <Building2 className="size-5" />
              </FlexIconBadge>
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2">
                  <p className="truncate text-sm font-bold text-stone-900">{gym.name}</p>
                  {active && <FlexPill tone="lime">Open now</FlexPill>}
                  <FlexPill tone="stone">{gym.plan === "PREMIUM" ? "Premium" : "Free"}</FlexPill>
                </div>
                <p className="mt-1 text-xs text-stone-500">{gymLocation(gym)}</p>
              </div>
              {!active && (
                <button
                  type="button"
                  onClick={() => switchToGym(gym.id)}
                  className="h-9 shrink-0 rounded-full border border-stone-200 bg-white px-4 text-xs font-bold text-stone-800 transition hover:bg-stone-50"
                >
                  Switch to this gym
                </button>
              )}
            </div>
          );
        })}
      </div>

      {adding && (
        <AddGymModal
          onClose={() => setAdding(false)}
          onCreated={(gym) => {
            setAdding(false);
            setGyms((current) => [...(current ?? []), gym]);
          }}
        />
      )}
    </FlexCard>
  );
}
