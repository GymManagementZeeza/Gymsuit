"use client";

/* Attendance page: live floor occupancy and entry-control hardware, in the FLEX light design language. */
import { useCallback, useEffect, useState } from "react";
import Image from "next/image";
import { usePathname } from "next/navigation";
import {
  FlexButton,
  FlexCard,
  FlexEmptyState,
  FlexIconBadge,
  FlexPageHeader,
  FlexPill,
  FlexStatCard,
} from "@/components/dashboard/ui";
import DevicesCard, { formatDateTime, issueLabel } from "@/components/dashboard/DevicesCard";
import EntryExitLog from "@/components/dashboard/EntryExitLog";
import { isOnline, useDeviceFeed } from "@/hooks/useDeviceFeed";
import { useSession } from "@/hooks/useSession";
import { listMembers, type Member } from "@/lib/members";
import { listActiveCheckIns, listCheckInsSince, forceCheckOut, type CheckIn } from "@/lib/checkins";
import { Activity, AlertTriangle, Fingerprint } from "lucide-react";

const microLabel = "text-[11px] font-bold uppercase tracking-[0.12em] text-stone-400";

function initialsFor(member: Member) {
  return `${member.firstName[0] ?? ""}${member.lastName[0] ?? ""}`.toUpperCase();
}

function formatTime(iso: string) {
  return new Date(iso).toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });
}

function formatDuration(iso: string) {
  const minutes = Math.max(0, Math.floor((Date.now() - new Date(iso).getTime()) / 60000));
  const hours = Math.floor(minutes / 60);
  const mins = minutes % 60;
  return hours > 0 ? `${hours}h ${String(mins).padStart(2, "0")}m` : `${mins}m`;
}

/** Trainers may see who is in, but not the devices. */
function useEntryFeeds() {
  const session = useSession();
  const gymId = session?.gymId ?? null;
  const checkInFeed = useCheckInFeed(gymId);
  const deviceFeed = useDeviceFeed(session && session.role !== "TRAINER" ? gymId : null);
  return { gymId, checkInFeed, deviceFeed };
}

export default function AttendancePage() {
  const pathname = usePathname();
  const { gymId, checkInFeed, deviceFeed } = useEntryFeeds();

  if (pathname !== "/dashboard/live-floor") {
    return <EntryControl gymId={gymId} checkInFeed={checkInFeed} deviceFeed={deviceFeed} />;
  }

  return (
    <div className="page-enter space-y-5 pb-4">
      <div>
        <p className={microLabel}>Operations · Live floor</p>
        <FlexPageHeader title="Know who's in, now." subtitle="A front-desk view of members currently on the floor." />
      </div>
      {deviceFeed.installed === false && (
        <div className="rounded-2xl bg-amber-50 p-4">
          <div className="flex items-start gap-3">
            <AlertTriangle className="mt-0.5 size-5 shrink-0 text-amber-600" />
            <div>
              <p className="text-sm font-bold text-amber-900">Live floor needs the attendance system</p>
              <p className="mt-0.5 text-sm font-medium text-amber-800">
                This view only shows members checked in through your gym&apos;s attendance system. If your gym
                isn&apos;t integrated yet, the floor will stay empty.
              </p>
            </div>
          </div>
        </div>
      )}
      <LiveFloor feed={checkInFeed} />
    </div>
  );
}

function useCheckInFeed(gymId: number | null) {
  const [checkIns, setCheckIns] = useState<CheckIn[]>([]);
  const [visitsToday, setVisitsToday] = useState<number | null>(null);
  const [members, setMembers] = useState<Map<number, Member>>(new Map());
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [now, setNow] = useState(() => Date.now());
  const [checkingOutId, setCheckingOutId] = useState<number | null>(null);

  const load = useCallback(() => {
    if (gymId === null) return;
    const midnight = new Date();
    midnight.setHours(0, 0, 0, 0);
    // The API returns check-ins strictly after the given time.
    Promise.all([
      listActiveCheckIns(gymId),
      listCheckInsSince(gymId, new Date(midnight.getTime() - 1000)),
      listMembers(gymId),
    ])
      .then(([active, today, memberList]) => {
        setCheckIns(active);
        setVisitsToday(today.length);
        setMembers(new Map(memberList.map((m) => [m.id, m])));
        setNow(Date.now());
        setError(null);
      })
      .catch((err) => setError(err instanceof Error ? err.message : "Could not load attendance data."))
      .finally(() => setLoading(false));
  }, [gymId]);

  useEffect(() => {
    load();
    const interval = setInterval(load, 30000);
    return () => clearInterval(interval);
  }, [load]);

  const handleCheckOut = async (checkInId: number) => {
    if (gymId === null) return;
    setCheckingOutId(checkInId);
    try {
      await forceCheckOut(gymId, checkInId);
      setCheckIns((prev) => prev.filter((c) => c.id !== checkInId));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not check that member out.");
    } finally {
      setCheckingOutId(null);
    }
  };

  return { checkIns, visitsToday, members, loading, error, now, checkingOutId, handleCheckOut };
}

type CheckInFeed = ReturnType<typeof useCheckInFeed>;

function CheckOutButton({ busy, onCheckOut }: { busy: boolean; onCheckOut: () => void }) {
  return (
    <FlexButton
      variant="ghost"
      onClick={busy ? undefined : onCheckOut}
      className={`shrink-0 px-3 py-1.5 text-[11px] ${busy ? "pointer-events-none opacity-50" : ""}`}
    >
      {busy ? "Checking out…" : "Check out"}
    </FlexButton>
  );
}

function LiveFloor({ feed }: { feed: CheckInFeed }) {
  const { checkIns, members, loading, error, now, checkingOutId, handleCheckOut } = feed;
  const lastUpdateLabel = new Date(now).toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });

  return (
    <section className="grid gap-4 xl:grid-cols-12">
      <div className="xl:col-span-5">
        <FlexStatCard
          label="On the floor · Live"
          value={loading ? "…" : String(checkIns.length)}
          detail={loading ? "Loading…" : `member${checkIns.length === 1 ? "" : "s"} are training right now`}
          icon={<Activity className="size-5" />}
          variant="lime"
        />
      </div>
      <FlexCard className="overflow-hidden p-0 xl:col-span-7">
        <div className="flex items-center justify-between gap-3 p-5">
          <div>
            <p className={microLabel}>Currently in gym</p>
            <h2 className="mt-1.5 text-lg font-black tracking-tight text-stone-900">
              {loading ? "…" : `${checkIns.length} checked in`}
            </h2>
          </div>
          <FlexPill tone="lime">{`Last update ${lastUpdateLabel}`}</FlexPill>
        </div>

        {error && <p className="border-t border-stone-100 px-5 py-3 text-sm font-medium text-red-600">{error}</p>}

        {!loading && !error && checkIns.length === 0 && (
          <div className="px-5 pb-5">
            <FlexEmptyState title="Nobody is checked in right now." />
          </div>
        )}

        <div className="divide-y divide-stone-100 border-t border-stone-100">
          {loading &&
            [0, 1, 2].map((i) => (
              <div className="flex items-center gap-3 px-5 py-4" key={i}>
                <div className="size-9 shrink-0 animate-pulse rounded-full bg-stone-200" />
                <div className="h-3 w-2/3 animate-pulse rounded-full bg-stone-200" />
              </div>
            ))}
          {!loading &&
            checkIns.map((entry, index) => {
              const member = members.get(entry.memberId);
              const name = member ? `${member.firstName} ${member.lastName}` : `Member #${entry.memberId}`;
              const initials = member ? initialsFor(member) : "—";
              return (
                <div className="flex items-center gap-3 px-5 py-4" key={entry.id}>
                  <span className={`grid size-9 shrink-0 place-items-center rounded-full text-[10px] font-bold text-stone-800 ${index % 2 ? "bg-[#d7e3fc]" : "bg-[#f4ceb9]"}`}>
                    {initials}
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-bold text-stone-900">{name}</p>
                    <p className="mt-1 text-[11px] text-stone-500">Checked in {formatTime(entry.checkInTime)}</p>
                  </div>
                  <p className="mono hidden text-[10px] text-stone-400 sm:block">{formatDuration(entry.checkInTime)}</p>
                  <CheckOutButton busy={checkingOutId === entry.id} onCheckOut={() => handleCheckOut(entry.id)} />
                </div>
              );
            })}
        </div>
      </FlexCard>
    </section>
  );
}

function EntryControl({ gymId, checkInFeed, deviceFeed }: {
  gymId: number | null;
  checkInFeed: CheckInFeed;
  deviceFeed: ReturnType<typeof useDeviceFeed>;
}) {
  const { checkIns, visitsToday, members, loading, error, now, checkingOutId, handleCheckOut } = checkInFeed;
  const { devices, scans, alerts, installed } = deviceFeed;
  const lastUpdate = new Date(now).toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });
  const online = devices?.filter(isOnline).length ?? 0;
  const feesDue = new Set(alerts.map((scan) => scan.memberId)).size;

  const nameFor = (id: number) => {
    const member = members.get(id);
    return member ? `${member.firstName} ${member.lastName}` : `Member #${id}`;
  };

  return (
    <div className="page-enter space-y-5 pb-4">
      {installed === false && (
        <div className="rounded-[1.75rem] bg-[#ffe3e3] p-5 text-sm font-semibold leading-relaxed text-[#7f1d1d]">
          Automatic unlock system is not installed in this gym. Contact CyberFix Solutions for installation — prices
          are given below.
        </div>
      )}

      <div>
        <p className={microLabel}>Hardware · Attendance</p>
        <FlexPageHeader
          title="Gym attendance, controlled at the entry."
          subtitle="Monitor member access, live occupancy, and biometric hardware from one front-desk screen."
        />
      </div>

      <FlexCard>
        <div className="flex items-start justify-between gap-3">
          <p className={microLabel}>Live facility status</p>
          {devices && devices.length > 0 && (
            <FlexPill tone={online === devices.length ? "lime" : "stone"}>
              {`${online} of ${devices.length} device${devices.length === 1 ? "" : "s"} online`}
            </FlexPill>
          )}
        </div>
        <div className="mt-4 grid grid-cols-3 divide-x divide-stone-200">
          {[
            { label: "On the floor", value: loading ? "…" : checkIns.length },
            { label: "Visits today", value: visitsToday ?? "…" },
            { label: "Fees due today", value: devices ? feesDue : "—" },
          ].map((stat) => (
            <div key={stat.label} className="px-3 first:pl-0">
              <p className="text-4xl font-black tracking-tight text-stone-900">{stat.value}</p>
              <p className="mt-1 text-[10px] font-bold uppercase tracking-[0.12em] text-stone-400">{stat.label}</p>
            </div>
          ))}
        </div>
      </FlexCard>

      {gymId !== null && devices !== null && <DevicesCard gymId={gymId} members={members} feed={deviceFeed} />}
      {deviceFeed.error && devices === null && <p className="text-sm font-medium text-red-600">{deviceFeed.error}</p>}

      <section className="grid gap-4 xl:grid-cols-12">
        <FlexCard className={`overflow-hidden p-0 ${devices ? "xl:col-span-8" : "xl:col-span-12"}`}>
          <div className="flex flex-wrap items-center justify-between gap-3 p-5">
            <div>
              <p className={microLabel}>Live attendance</p>
              <h2 className="mt-1.5 text-lg font-black tracking-tight text-stone-900">Currently in the gym</h2>
            </div>
            <FlexPill tone="lime">{`Updated ${lastUpdate}`}</FlexPill>
          </div>

          {error && (
            <p className="border-t border-stone-100 bg-[#ffe3e3] px-5 py-3 text-sm font-medium text-[#7f1d1d]">{error}</p>
          )}

          {!loading && !error && checkIns.length === 0 && (
            <div className="px-5 pb-5">
              <FlexEmptyState title="The gym floor is clear." hint="New check-ins will appear here." />
            </div>
          )}

          <div className="divide-y divide-stone-100 border-t border-stone-100">
            {loading &&
              [0, 1, 2, 3].map((index) => (
                <div className="flex items-center gap-3 px-5 py-4" key={index}>
                  <div className="size-9 shrink-0 animate-pulse rounded-full bg-stone-200" />
                  <div className="h-3 w-1/2 animate-pulse rounded-full bg-stone-200" />
                </div>
              ))}

            {!loading &&
              checkIns.map((entry, index) => {
                const member = members.get(entry.memberId);
                return (
                  <div className="flex items-center gap-3 px-5 py-4" key={entry.id}>
                    <span className={`grid size-9 shrink-0 place-items-center rounded-full text-[10px] font-bold text-stone-800 ${index % 2 ? "bg-[#d7e3fc]" : "bg-[#f4ceb9]"}`}>
                      {member ? initialsFor(member) : "—"}
                    </span>
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-sm font-bold text-stone-900">{nameFor(entry.memberId)}</p>
                      <p className="mt-1 text-[11px] text-stone-500">Entered at {formatTime(entry.checkInTime)}</p>
                    </div>
                    <div className="hidden text-right sm:block">
                      <p className="mono text-[11px] font-bold text-stone-700">{formatDuration(entry.checkInTime)}</p>
                      <p className="mt-1 text-[10px] font-bold uppercase tracking-[0.1em] text-stone-400">on floor</p>
                    </div>
                    <CheckOutButton busy={checkingOutId === entry.id} onCheckOut={() => handleCheckOut(entry.id)} />
                  </div>
                );
              })}
          </div>
        </FlexCard>

        {devices && (
          <FlexCard className="overflow-hidden p-0 xl:col-span-4">
            <div className="p-5">
              <p className={microLabel}>Recognition feed</p>
              <h2 className="mt-1.5 text-lg font-black tracking-tight text-stone-900">Latest entry activity</h2>
            </div>
            <div className="divide-y divide-stone-100 border-t border-stone-100">
              {scans.length === 0 && <p className="px-5 py-4 text-sm text-stone-500">No scans received yet.</p>}
              {scans.slice(0, 8).map((scan) => {
                const problem = scan.memberId === null ? "Not a member" : scan.membershipIssue && issueLabel(scan);
                return (
                  <div className="flex gap-3 px-5 py-4" key={scan.id}>
                    <FlexIconBadge tone={problem ? "neutral" : "lime"} className="size-8 rounded-full">
                      <Fingerprint className="size-4" />
                    </FlexIconBadge>
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-sm font-bold text-stone-900">
                        {scan.memberId === null ? `Unknown user ID ${scan.pin}` : nameFor(scan.memberId)}
                      </p>
                      <p className="mono mt-1 text-[10px] text-stone-400">{formatDateTime(scan.time)}</p>
                      {problem && (
                        <p className="mt-1 text-[10px] font-bold uppercase tracking-[0.12em] text-red-600">{problem}</p>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </FlexCard>
        )}
      </section>

      {gymId !== null && <EntryExitLog gymId={gymId} members={members} />}

      {installed === false && (
        <section className="grid gap-4 lg:grid-cols-2">
          <HardwareCard
            eyebrow="Identity reader"
            title="Hikvision MinMoe biometric terminal"
            description="Face recognition plus fingerprint verification keeps member entry touch-light, quick, and auditable."
            imageSrc="/hikvision-fingerprint-face-terminal.png"
            imageAlt="Hikvision biometric face and fingerprint recognition terminal"
            icon={<Fingerprint className="size-4" />}
            price="INR 17,000"
            details={["Face + fingerprint"]}
          />
          <HardwareCard
            eyebrow="Physical entry"
            title="Hikvision tripod entry system"
            description="A controlled, bidirectional tripod lane pairs with the reader to verify every passage at the gym entrance."
            imageSrc="/hikvision-tripod-turnstile.png"
            imageAlt="Hikvision stainless-steel tripod turnstile"
            icon={<Activity className="size-4" />}
            price="INR 38,000"
            details={["Entry + exit"]}
          />
        </section>
      )}
    </div>
  );
}

type HardwareCardProps = {
  eyebrow: string;
  title: string;
  description: string;
  imageSrc: string;
  imageAlt: string;
  icon: React.ReactNode;
  price: string;
  details: string[];
};

function HardwareCard({ eyebrow, title, description, imageSrc, imageAlt, icon, price, details }: HardwareCardProps) {
  return (
    <FlexCard className="overflow-hidden">
      <div className="flex flex-col gap-5 sm:flex-row">
        <div className="relative flex shrink-0 items-center justify-center overflow-hidden rounded-2xl bg-stone-50 p-5 sm:w-[42%]">
          <Image
            src={imageSrc}
            alt={imageAlt}
            width={420}
            height={420}
            className="h-auto max-h-[175px] w-full object-contain mix-blend-multiply"
          />
        </div>
        <div className="flex min-w-0 flex-1 flex-col justify-between">
          <div>
            <div className="flex items-start justify-between gap-3">
              <p className={microLabel}>{eyebrow}</p>
              <FlexPill tone="lime">{price}</FlexPill>
            </div>
            <h2 className="mt-1.5 text-lg font-black leading-tight tracking-tight text-stone-900">{title}</h2>
            <p className="mt-2 text-xs font-medium leading-relaxed text-stone-500">{description}</p>
          </div>
          <div className="mt-4 flex flex-wrap gap-2">
            {details.map((detail) => (
              <FlexPill key={detail} tone="stone" className="gap-1.5">
                {icon} {detail}
              </FlexPill>
            ))}
          </div>
        </div>
      </div>
    </FlexCard>
  );
}
