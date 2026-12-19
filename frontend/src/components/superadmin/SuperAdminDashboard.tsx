"use client";

import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import {
  Building2,
  Crown,
  Dumbbell,
  LogOut,
  RefreshCw,
  Search,
  ShieldCheck,
  Trash2,
  UserCheck,
  UserX,
  Users,
} from "lucide-react";
import ErrorBanner from "@/components/ErrorBanner";
import { FlexCard, FlexEmptyState, FlexPill, FlexStatCard } from "@/components/dashboard/ui";
import { useSession } from "@/hooks/useSession";
import { AuthRequiredError, logout, requestOtp } from "@/lib/auth";
import { cn } from "@/lib/utils";
import {
  clearSuperAdminEmail,
  deleteGym,
  deleteUserLogin,
  getAdminStats,
  getSuperAdminEmail,
  listAdminGyms,
  listAdminUsers,
  setGymPlan,
  setUserEnabled,
  subscribeSuperAdminEmail,
  type AdminGym,
  type AdminStats,
  type AdminUser,
  type DeleteResult,
} from "@/lib/superAdmin";

type Tab = "overview" | "gyms" | "users";

const ROLE_ORDER = ["SUPER_ADMIN", "ADMIN", "OWNER", "MANAGER", "TRAINER", "NUTRITIONIST", "MEMBER"];

function fetchPlatformData() {
  return Promise.all([getAdminStats(), listAdminGyms(), listAdminUsers()]);
}

function errorText(err: unknown, fallback: string) {
  return err instanceof Error ? err.message : fallback;
}

export default function SuperAdminDashboard() {
  const router = useRouter();
  const session = useSession("/superadmin/login");
  const adminEmail = useSyncExternalStore(subscribeSuperAdminEmail, getSuperAdminEmail, () => null);

  const [tab, setTab] = useState<Tab>("overview");
  const [stats, setStats] = useState<AdminStats | null>(null);
  const [gyms, setGyms] = useState<AdminGym[]>([]);
  const [users, setUsers] = useState<AdminUser[]>([]);
  const [loading, setLoading] = useState(true);
  const [denied, setDenied] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const [confirm, setConfirm] = useState<{
    title: string;
    description: string;
    label: string;
    danger?: boolean;
    run: () => Promise<void>;
  } | null>(null);
  const [busy, setBusy] = useState(false);
  const [gymToDelete, setGymToDelete] = useState<AdminGym | null>(null);

  const loadedOnce = useRef(false);

  const signOut = useCallback(async () => {
    await logout();
    clearSuperAdminEmail();
    router.replace("/superadmin/login");
  }, [router]);

  const applyData = useCallback(([nextStats, nextGyms, nextUsers]: [AdminStats, AdminGym[], AdminUser[]]) => {
    setStats(nextStats);
    setGyms(nextGyms);
    setUsers(nextUsers);
    setDenied(false);
    setError(null);
    setLoading(false);
    loadedOnce.current = true;
  }, []);

  const applyError = useCallback(
    (err: unknown) => {
      setLoading(false);
      if (err instanceof AuthRequiredError) {
        router.replace("/superadmin/login");
        return;
      }
      // /api/admin answers 403 to every account but the super admin.
      if (!loadedOnce.current) setDenied(true);
      setError(errorText(err, "Could not load the platform data."));
    },
    [router]
  );

  const load = useCallback(() => {
    setLoading(true);
    return fetchPlatformData().then(applyData, applyError);
  }, [applyData, applyError]);

  useEffect(() => {
    if (!session) return;
    let cancelled = false;
    fetchPlatformData().then(
      (data) => !cancelled && applyData(data),
      (err) => !cancelled && applyError(err)
    );
    return () => {
      cancelled = true;
    };
  }, [session, applyData, applyError]);

  const gymNames = useMemo(() => new Map(gyms.map((g) => [g.id, g.name])), [gyms]);

  const runConfirmed = async () => {
    if (!confirm) return;
    setBusy(true);
    setError(null);
    try {
      await confirm.run();
      setConfirm(null);
    } catch (err) {
      setError(errorText(err, "That didn't work."));
      setConfirm(null);
    } finally {
      setBusy(false);
    }
  };

  const askTogglePlan = (gym: AdminGym) => {
    const next = gym.plan === "PREMIUM" ? "FREE" : "PREMIUM";
    setConfirm({
      title: next === "PREMIUM" ? `Make ${gym.name} Premium?` : `Move ${gym.name} to Free?`,
      description:
        next === "PREMIUM"
          ? "The gym gets every Premium feature straight away."
          : "The gym loses Premium features straight away. Its data stays.",
      label: next === "PREMIUM" ? "Make Premium" : "Move to Free",
      run: async () => {
        await setGymPlan(gym.id, next);
        setGyms((list) => list.map((g) => (g.id === gym.id ? { ...g, plan: next } : g)));
        setNotice(`${gym.name} is now ${next === "PREMIUM" ? "Premium" : "Free"}.`);
        setStats(await getAdminStats());
      },
    });
  };

  const askToggleUser = (user: AdminUser) => {
    const enable = !user.enabled;
    setConfirm({
      title: enable ? `Restore ${user.email}?` : `Disable ${user.email}?`,
      description: enable
        ? "They can sign in again."
        : "They can't sign in on the web or the app, and their token refresh stops working. Nothing is deleted, and you can undo this.",
      label: enable ? "Restore access" : "Disable",
      danger: !enable,
      run: async () => {
        const updated = await setUserEnabled(user.id, enable);
        setUsers((list) => list.map((u) => (u.id === user.id ? updated : u)));
        setNotice(`${user.email} ${enable ? "can sign in again" : "is disabled"}.`);
      },
    });
  };

  const askDeleteUser = (user: AdminUser) => {
    setConfirm({
      title: `Delete the login for ${user.email}?`,
      description:
        "This permanently removes the login and its sessions. Their member, trainer or manager records and their gym data stay. This can't be undone — disabling is usually the better choice.",
      label: "Delete login",
      danger: true,
      run: async () => {
        await deleteUserLogin(user.id);
        setUsers((list) => list.filter((u) => u.id !== user.id));
        setNotice(`Deleted the login for ${user.email}.`);
        setStats(await getAdminStats());
      },
    });
  };

  if (!session) return null;

  if (denied) {
    return (
      <Centered>
        <ShieldCheck className="mx-auto size-8 text-stone-400" />
        <h1 className="mt-4 text-xl font-black">No super admin access</h1>
        <p className="mt-2 text-sm text-stone-500">
          {error ?? "This account can't open the platform dashboard."}
        </p>
        <button
          type="button"
          onClick={() => void signOut()}
          className="mt-6 rounded-full bg-stone-900 px-5 py-2.5 text-sm font-bold text-white"
        >
          Sign in with another account
        </button>
      </Centered>
    );
  }

  return (
    <div className="min-h-screen bg-[#f4f4ef] text-stone-900">
      <header className="sticky top-0 z-30 border-b border-black/5 bg-stone-950 text-white">
        <div className="mx-auto flex max-w-7xl items-center gap-4 px-5 py-3">
          <span className="grid size-9 place-items-center rounded-xl bg-[#c7f36a] text-stone-900">
            <ShieldCheck className="size-4.5" />
          </span>
          <div className="mr-auto leading-tight">
            <p className="text-sm font-black">GymSuit super admin</p>
            {adminEmail && <p className="text-[11px] text-white/50">{adminEmail}</p>}
          </div>
          <button
            type="button"
            onClick={() => void load()}
            disabled={loading}
            className="inline-flex items-center gap-1.5 rounded-full bg-white/10 px-3 py-2 text-xs font-bold hover:bg-white/20 disabled:opacity-50"
          >
            <RefreshCw className={cn("size-3.5", loading && "animate-spin")} /> Refresh
          </button>
          <button
            type="button"
            onClick={() => void signOut()}
            className="inline-flex items-center gap-1.5 rounded-full bg-white/10 px-3 py-2 text-xs font-bold hover:bg-white/20"
          >
            <LogOut className="size-3.5" /> Sign out
          </button>
        </div>
        <nav className="mx-auto flex max-w-7xl gap-1 px-5 pb-2">
          {(
            [
              ["overview", "Overview"],
              ["gyms", `Gyms${stats ? ` · ${stats.totalGyms}` : ""}`],
              ["users", `Users${stats ? ` · ${stats.totalUsers}` : ""}`],
            ] as [Tab, string][]
          ).map(([key, label]) => (
            <button
              key={key}
              type="button"
              onClick={() => setTab(key)}
              className={cn(
                "rounded-full px-4 py-1.5 text-sm font-bold transition",
                tab === key ? "bg-white text-stone-900" : "text-white/60 hover:text-white"
              )}
            >
              {label}
            </button>
          ))}
        </nav>
      </header>

      <main className="mx-auto flex max-w-7xl flex-col gap-5 px-5 py-6">
        {error && <ErrorBanner message={error} />}
        {notice && (
          <div className="flex items-center justify-between rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">
            <span>{notice}</span>
            <button type="button" onClick={() => setNotice(null)} className="text-xs font-bold">
              Dismiss
            </button>
          </div>
        )}

        {loading && !stats ? (
          <p className="py-20 text-center text-sm font-semibold text-stone-400">Loading platform data…</p>
        ) : stats ? (
          <>
            {tab === "overview" && <Overview stats={stats} gyms={gyms} onOpenGyms={() => setTab("gyms")} />}
            {tab === "gyms" && (
              <GymsTab gyms={gyms} onTogglePlan={askTogglePlan} onDelete={setGymToDelete} />
            )}
            {tab === "users" && (
              <UsersTab
                users={users}
                gymNames={gymNames}
                adminEmail={adminEmail}
                onToggle={askToggleUser}
                onDelete={askDeleteUser}
              />
            )}
          </>
        ) : null}
      </main>

      {confirm && (
        <Modal>
          <h2 className="text-base font-black">{confirm.title}</h2>
          <p className="mt-2 text-sm leading-6 text-stone-500">{confirm.description}</p>
          <div className="mt-6 flex justify-end gap-2">
            <button
              type="button"
              disabled={busy}
              onClick={() => setConfirm(null)}
              className="rounded-full bg-stone-100 px-4 py-2 text-sm font-bold hover:bg-stone-200 disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={busy}
              onClick={() => void runConfirmed()}
              className={cn(
                "rounded-full px-4 py-2 text-sm font-bold disabled:opacity-50",
                confirm.danger ? "bg-red-600 text-white hover:bg-red-700" : "bg-[#c7f36a] hover:bg-[#d8ff8a]"
              )}
            >
              {busy ? "Working…" : confirm.label}
            </button>
          </div>
        </Modal>
      )}

      {gymToDelete && (
        <DeleteGymDialog
          gym={gymToDelete}
          adminEmail={adminEmail}
          onClose={() => setGymToDelete(null)}
          onDeleted={async (result) => {
            setGymToDelete(null);
            setGyms((list) => list.filter((g) => g.id !== result.gymId));
            setNotice(
              result.failed.length
                ? `Deleted ${result.gymName}, but some items couldn't be removed: ${result.failed.join(", ")}`
                : `Deleted ${result.gymName} and everything in it.`
            );
            await load();
          }}
        />
      )}
    </div>
  );
}

/* ------------------------------- Overview ------------------------------- */

function Overview({ stats, gyms, onOpenGyms }: { stats: AdminStats; gyms: AdminGym[]; onOpenGyms: () => void }) {
  const roles = ROLE_ORDER.filter((r) => stats.usersByRole[r] !== undefined).concat(
    Object.keys(stats.usersByRole).filter((r) => !ROLE_ORDER.includes(r))
  );
  const maxRole = Math.max(1, ...roles.map((r) => stats.usersByRole[r] ?? 0));
  const premiumShare = stats.totalGyms ? Math.round((stats.premiumGyms / stats.totalGyms) * 100) : 0;
  const biggest = [...gyms].sort((a, b) => b.memberCount - a.memberCount).slice(0, 5);

  return (
    <>
      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <FlexStatCard
          label="Gyms"
          value={String(stats.totalGyms)}
          detail={`${stats.premiumGyms} Premium · ${stats.freeGyms} Free`}
          icon={<Building2 className="size-4" />}
          variant="lime"
        />
        <FlexStatCard
          label="Premium share"
          value={`${premiumShare}%`}
          detail={`${stats.premiumGyms} of ${stats.totalGyms} gyms`}
          icon={<Crown className="size-4" />}
          variant="amber"
        />
        <FlexStatCard
          label="Members"
          value={stats.totalMembers.toLocaleString()}
          detail={`${stats.gymOwners} gym owners`}
          icon={<Users className="size-4" />}
        />
        <FlexStatCard
          label="Trainers"
          value={stats.totalTrainers.toLocaleString()}
          detail={`${stats.totalUsers.toLocaleString()} logins in total`}
          icon={<Dumbbell className="size-4" />}
        />
      </div>

      <div className="grid gap-5 lg:grid-cols-2">
        <FlexCard>
          <h2 className="text-base font-black">Logins by role</h2>
          <div className="mt-4 flex flex-col gap-3">
            {roles.map((role) => {
              const count = stats.usersByRole[role] ?? 0;
              return (
                <div key={role} className="grid grid-cols-[120px_1fr_48px] items-center gap-3 text-sm">
                  <span className="font-semibold text-stone-600">{prettyRole(role)}</span>
                  <span className="h-2.5 overflow-hidden rounded-full bg-stone-100">
                    <span
                      className="block h-full rounded-full bg-stone-800"
                      style={{ width: `${(count / maxRole) * 100}%` }}
                    />
                  </span>
                  <span className="text-right font-bold tabular-nums">{count.toLocaleString()}</span>
                </div>
              );
            })}
          </div>
        </FlexCard>

        <FlexCard>
          <div className="flex items-center justify-between">
            <h2 className="text-base font-black">Largest gyms</h2>
            <button type="button" onClick={onOpenGyms} className="text-xs font-bold text-stone-500 hover:text-stone-900">
              All gyms →
            </button>
          </div>
          {biggest.length === 0 ? (
            <div className="mt-4">
              <FlexEmptyState title="No gyms yet" />
            </div>
          ) : (
            <ul className="mt-3 divide-y divide-stone-100">
              {biggest.map((gym) => (
                <li key={gym.id} className="flex items-center gap-3 py-2.5 text-sm">
                  <span className="min-w-0 flex-1 truncate font-bold">{gym.name}</span>
                  <PlanPill plan={gym.plan} />
                  <span className="w-24 text-right tabular-nums text-stone-500">{gym.memberCount} members</span>
                </li>
              ))}
            </ul>
          )}
        </FlexCard>
      </div>
    </>
  );
}

/* --------------------------------- Gyms --------------------------------- */

function GymsTab({
  gyms,
  onTogglePlan,
  onDelete,
}: {
  gyms: AdminGym[];
  onTogglePlan: (gym: AdminGym) => void;
  onDelete: (gym: AdminGym) => void;
}) {
  const [query, setQuery] = useState("");
  const [plan, setPlan] = useState<"ALL" | "PREMIUM" | "FREE">("ALL");
  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return gyms
      .filter((g) => plan === "ALL" || g.plan === plan)
      .filter((g) => {
        if (!q) return true;
        const owner = g.owner ? `${g.owner.firstName} ${g.owner.lastName} ${g.owner.email ?? ""}` : "";
        return `${g.name} ${owner} ${g.id}`.toLowerCase().includes(q);
      });
  }, [gyms, query, plan]);

  return (
    <FlexCard className="p-0">
      <div className="flex flex-wrap items-center gap-3 border-b border-stone-100 p-4">
        <SearchBox value={query} onChange={setQuery} placeholder="Search gym, owner or ID" />
        <Chips value={plan} onChange={setPlan} options={["ALL", "PREMIUM", "FREE"]} />
        <span className="ml-auto text-xs font-semibold text-stone-400">{visible.length} shown</span>
      </div>
      {visible.length === 0 ? (
        <div className="p-4">
          <FlexEmptyState title="No gyms match" />
        </div>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="text-[11px] font-bold uppercase tracking-[0.1em] text-stone-400">
              <tr>
                <th className="px-4 py-3">Gym</th>
                <th className="px-4 py-3">Owner</th>
                <th className="px-4 py-3 text-right">Members</th>
                <th className="px-4 py-3 text-right">Trainers</th>
                <th className="px-4 py-3">Plan</th>
                <th className="px-4 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {visible.map((gym) => (
                <tr key={gym.id} className="hover:bg-stone-50">
                  <td className="px-4 py-3">
                    <p className="font-bold">{gym.name}</p>
                    <p className="text-xs text-stone-400">ID {gym.id}</p>
                  </td>
                  <td className="px-4 py-3">
                    {gym.owner ? (
                      <>
                        <p className="font-semibold">
                          {gym.owner.firstName} {gym.owner.lastName}
                        </p>
                        <p className="text-xs text-stone-400">{gym.owner.email ?? gym.owner.phone ?? "—"}</p>
                      </>
                    ) : (
                      <span className="text-stone-400">No owner</span>
                    )}
                  </td>
                  <td className="px-4 py-3 text-right tabular-nums">{gym.memberCount}</td>
                  <td className="px-4 py-3 text-right tabular-nums">{gym.trainerCount}</td>
                  <td className="px-4 py-3">
                    <PlanPill plan={gym.plan} />
                  </td>
                  <td className="px-4 py-3">
                    <div className="flex justify-end gap-2">
                      <SmallButton onClick={() => onTogglePlan(gym)}>
                        <Crown className="size-3.5" />
                        {gym.plan === "PREMIUM" ? "Move to Free" : "Make Premium"}
                      </SmallButton>
                      <SmallButton danger onClick={() => onDelete(gym)}>
                        <Trash2 className="size-3.5" /> Delete
                      </SmallButton>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </FlexCard>
  );
}

function DeleteGymDialog({
  gym,
  adminEmail,
  onClose,
  onDeleted,
}: {
  gym: AdminGym;
  adminEmail: string | null;
  onClose: () => void;
  onDeleted: (result: DeleteResult) => Promise<void>;
}) {
  const [sent, setSent] = useState(false);
  const [otp, setOtp] = useState("");
  const [typedName, setTypedName] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const nameMatches = typedName.trim() === gym.name.trim();

  const send = async () => {
    if (!adminEmail) {
      setError("Sign out and back in so the dashboard knows which email to send the code to.");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await requestOtp(adminEmail);
      setSent(true);
    } catch (err) {
      setError(errorText(err, "Could not send the code."));
    } finally {
      setBusy(false);
    }
  };

  const remove = async () => {
    setBusy(true);
    setError(null);
    try {
      const result = await deleteGym(gym.id, otp);
      await onDeleted(result);
    } catch (err) {
      setError(errorText(err, "Could not delete the gym."));
      setBusy(false);
    }
  };

  return (
    <Modal>
      <div className="flex items-start gap-3">
        <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-red-50 text-red-600">
          <Trash2 className="size-4" />
        </span>
        <div>
          <h2 className="text-base font-black">Delete {gym.name} permanently?</h2>
          <p className="mt-1.5 text-sm leading-6 text-stone-500">
            This removes the gym and everything inside it: {gym.memberCount} members, {gym.trainerCount} trainers,
            their logins, sessions, payments, plans and activity. It can&apos;t be undone.
          </p>
        </div>
      </div>

      <label className="mt-5 flex flex-col gap-1.5">
        <span className="text-[11px] font-bold uppercase tracking-[0.12em] text-stone-400">
          Type the gym name to confirm
        </span>
        <input
          value={typedName}
          onChange={(e) => setTypedName(e.target.value)}
          placeholder={gym.name}
          className="rounded-xl border border-stone-200 px-3 py-2.5 text-sm outline-none focus:border-stone-900"
        />
      </label>

      {sent && (
        <label className="mt-4 flex flex-col gap-1.5">
          <span className="text-[11px] font-bold uppercase tracking-[0.12em] text-stone-400">
            Code sent to {adminEmail}
          </span>
          <input
            inputMode="numeric"
            autoComplete="one-time-code"
            maxLength={6}
            value={otp}
            onChange={(e) => setOtp(e.target.value.replace(/\D/g, ""))}
            placeholder="123456"
            className="rounded-xl border border-stone-200 px-3 py-2.5 text-sm font-semibold tracking-[0.3em] outline-none focus:border-stone-900"
          />
        </label>
      )}

      {error && (
        <div className="mt-4">
          <ErrorBanner message={error} />
        </div>
      )}

      <div className="mt-6 flex justify-end gap-2">
        <button
          type="button"
          disabled={busy}
          onClick={onClose}
          className="rounded-full bg-stone-100 px-4 py-2 text-sm font-bold hover:bg-stone-200 disabled:opacity-50"
        >
          Cancel
        </button>
        {sent ? (
          <button
            type="button"
            disabled={busy || otp.length !== 6 || !nameMatches}
            onClick={() => void remove()}
            className="rounded-full bg-red-600 px-4 py-2 text-sm font-bold text-white hover:bg-red-700 disabled:opacity-50"
          >
            {busy ? "Deleting…" : "Delete gym"}
          </button>
        ) : (
          <button
            type="button"
            disabled={busy || !nameMatches}
            onClick={() => void send()}
            className="rounded-full bg-stone-900 px-4 py-2 text-sm font-bold text-white hover:bg-stone-700 disabled:opacity-50"
          >
            {busy ? "Sending…" : "Email me a code"}
          </button>
        )}
      </div>
    </Modal>
  );
}

/* --------------------------------- Users -------------------------------- */

function UsersTab({
  users,
  gymNames,
  adminEmail,
  onToggle,
  onDelete,
}: {
  users: AdminUser[];
  gymNames: Map<number, string>;
  adminEmail: string | null;
  onToggle: (user: AdminUser) => void;
  onDelete: (user: AdminUser) => void;
}) {
  const [query, setQuery] = useState("");
  const [role, setRole] = useState("ALL");
  const [status, setStatus] = useState<"ALL" | "ACTIVE" | "DISABLED">("ALL");
  const roles = useMemo(
    () => ["ALL", ...ROLE_ORDER.filter((r) => users.some((u) => u.role === r))],
    [users]
  );
  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return users
      .filter((u) => role === "ALL" || u.role === role)
      .filter((u) => status === "ALL" || (status === "ACTIVE" ? u.enabled : !u.enabled))
      .filter((u) => {
        if (!q) return true;
        const gym = u.gymId != null ? gymNames.get(u.gymId) ?? "" : "";
        return `${u.email} ${gym} ${u.id}`.toLowerCase().includes(q);
      });
  }, [users, query, role, status, gymNames]);

  const shown = visible.slice(0, 300);

  return (
    <FlexCard className="p-0">
      <div className="flex flex-wrap items-center gap-3 border-b border-stone-100 p-4">
        <SearchBox value={query} onChange={setQuery} placeholder="Search email, gym or ID" />
        <Chips value={role} onChange={setRole} options={roles} format={prettyRole} />
        <Chips value={status} onChange={setStatus} options={["ALL", "ACTIVE", "DISABLED"]} />
        <span className="ml-auto text-xs font-semibold text-stone-400">
          {visible.length > shown.length ? `First ${shown.length} of ${visible.length}` : `${visible.length} shown`}
        </span>
      </div>
      {shown.length === 0 ? (
        <div className="p-4">
          <FlexEmptyState title="No users match" />
        </div>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="text-[11px] font-bold uppercase tracking-[0.1em] text-stone-400">
              <tr>
                <th className="px-4 py-3">Email</th>
                <th className="px-4 py-3">Role</th>
                <th className="px-4 py-3">Gym</th>
                <th className="px-4 py-3">Status</th>
                <th className="px-4 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {shown.map((user) => {
                const isMe = !!adminEmail && user.email.toLowerCase() === adminEmail.toLowerCase();
                return (
                  <tr key={user.id} className="hover:bg-stone-50">
                    <td className="px-4 py-3">
                      <p className="font-semibold">
                        {user.email} {isMe && <span className="text-xs font-bold text-stone-400">(you)</span>}
                      </p>
                      <p className="text-xs text-stone-400">User {user.id}</p>
                    </td>
                    <td className="px-4 py-3">
                      <FlexPill tone={user.role === "SUPER_ADMIN" || user.role === "ADMIN" ? "lime" : "stone"}>
                        {prettyRole(user.role).toUpperCase()}
                      </FlexPill>
                    </td>
                    <td className="px-4 py-3 text-stone-600">
                      {user.gymId != null ? gymNames.get(user.gymId) ?? `Gym ${user.gymId}` : "—"}
                    </td>
                    <td className="px-4 py-3">
                      <FlexPill tone={user.enabled ? "green" : "red"}>{user.enabled ? "ACTIVE" : "DISABLED"}</FlexPill>
                    </td>
                    <td className="px-4 py-3">
                      {isMe ? (
                        <p className="text-right text-xs text-stone-400">Your account</p>
                      ) : (
                        <div className="flex justify-end gap-2">
                          <SmallButton onClick={() => onToggle(user)}>
                            {user.enabled ? <UserX className="size-3.5" /> : <UserCheck className="size-3.5" />}
                            {user.enabled ? "Disable" : "Restore"}
                          </SmallButton>
                          <SmallButton danger onClick={() => onDelete(user)}>
                            <Trash2 className="size-3.5" /> Delete login
                          </SmallButton>
                        </div>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </FlexCard>
  );
}

/* -------------------------------- Shared -------------------------------- */

function prettyRole(role: string) {
  if (role === "ALL") return "All";
  return role
    .toLowerCase()
    .split("_")
    .map((w) => w.charAt(0).toUpperCase() + w.slice(1))
    .join(" ");
}

function PlanPill({ plan }: { plan: string }) {
  return <FlexPill tone={plan === "PREMIUM" ? "lime" : "stone"}>{plan}</FlexPill>;
}

function SearchBox({ value, onChange, placeholder }: { value: string; onChange: (v: string) => void; placeholder: string }) {
  return (
    <label className="flex min-w-[220px] flex-1 items-center gap-2 rounded-full bg-stone-100 px-4 py-2 sm:max-w-xs">
      <Search className="size-4 text-stone-400" />
      <input
        value={value}
        onChange={(e) => onChange(e.target.value)}
        placeholder={placeholder}
        className="w-full bg-transparent text-sm outline-none placeholder:text-stone-400"
      />
    </label>
  );
}

function Chips<T extends string>({
  value,
  onChange,
  options,
  format = prettyRole,
}: {
  value: T;
  onChange: (v: T) => void;
  options: T[];
  format?: (v: string) => string;
}) {
  return (
    <div className="flex flex-wrap gap-1">
      {options.map((option) => (
        <button
          key={option}
          type="button"
          onClick={() => onChange(option)}
          className={cn(
            "rounded-full px-3 py-1.5 text-xs font-bold transition",
            value === option ? "bg-stone-900 text-white" : "bg-stone-100 text-stone-600 hover:bg-stone-200"
          )}
        >
          {format(option)}
        </button>
      ))}
    </div>
  );
}

function SmallButton({ children, onClick, danger }: { children: ReactNode; onClick: () => void; danger?: boolean }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={cn(
        "inline-flex items-center gap-1.5 whitespace-nowrap rounded-full px-3 py-1.5 text-xs font-bold transition",
        danger ? "bg-red-50 text-red-700 hover:bg-red-100" : "bg-stone-100 text-stone-700 hover:bg-stone-200"
      )}
    >
      {children}
    </button>
  );
}

function Modal({ children }: { children: ReactNode }) {
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-stone-950/50 p-4">
      <div className="w-full max-w-md rounded-[1.5rem] bg-white p-6 shadow-xl">{children}</div>
    </div>
  );
}

function Centered({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-screen items-center justify-center bg-[#f4f4ef] px-6 text-center">
      <div className="max-w-sm">{children}</div>
    </div>
  );
}
