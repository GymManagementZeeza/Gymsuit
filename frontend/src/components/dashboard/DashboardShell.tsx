"use client";

import { useEffect, useState, type ReactNode } from "react";
import Link from "next/link";
import Image from "next/image";
import { usePathname, useRouter } from "next/navigation";
import { useSession } from "@/hooks/useSession";
import { dashboardPathForRole, logout, switchToGym, type LoginResponse } from "@/lib/auth";
import { getGym, listMyGyms, type Gym } from "@/lib/gyms";
import { getCurrentUser } from "@/lib/users";
import { listSessionRequests } from "@/lib/sessionRequests";
import ConfirmDialog from "@/components/dashboard/ConfirmDialog";
import NotificationSheet from "@/components/dashboard/NotificationSheet";
import { LightString, SantaHat, Snowfall } from "@/components/dashboard/ChristmasDecor";
import { useLanguage } from "@/lib/i18n/LanguageContext";
import type { Dictionary } from "@/lib/i18n/dictionaries";
import { BUILD_INFO } from "@/generated/build-info";
import type { LucideIcon } from "lucide-react";
import {
  Bell,
  Check,
  ChevronsUpDown,
  Plus,
  BookOpenCheck,
  CalendarCheck2,
  CreditCard,
  Crown,
  Dumbbell,
  Gauge,
  Landmark,
  Lock,
  LockKeyhole,
  LogOut,
  Menu,
  Receipt,
  Settings2,
  ShieldCheck,
  UsersRound,
  WalletCards,
  X,
} from "lucide-react";

type NavItem = { label: string; href: string; icon: LucideIcon; premium?: boolean };

function buildNavGroups(t: Dictionary): { label: string; items: NavItem[] }[] {
  return [
    { label: t.nav.groups.command, items: [{ label: t.nav.overview, href: "/dashboard", icon: Gauge }] },
    {
      label: t.nav.groups.people,
      items: [
        { label: t.nav.members, href: "/dashboard/members", icon: UsersRound },
        { label: t.nav.trainers, href: "/dashboard/trainers", icon: Dumbbell, premium: true },
        { label: t.nav.teamAccess, href: "/dashboard/team-access", icon: ShieldCheck, premium: true },
      ],
    },
    // Hidden for now: session requests and schedule (pages still exist).
    // {
    //   label: t.nav.groups.training,
    //   items: [
    //     { label: t.nav.sessionRequests, href: "/dashboard/session-requests", icon: BookOpenCheck },
    //     { label: t.nav.schedule, href: "/dashboard/schedule", icon: CalendarCheck2 },
    //   ],
    // },
    // Live floor moved to a card on the overview page (the /dashboard/live-floor route still exists).
    // {
    //   label: t.nav.groups.operations,
    //   items: [{ label: t.nav.liveFloor, href: "/dashboard/live-floor", icon: Gauge }],
    // },
    {
      label: t.nav.groups.hardware,
      items: [{ label: t.nav.attendance, href: "/dashboard/attendance", icon: LockKeyhole }],
    },
    {
      label: t.nav.groups.finance,
      items: [
        { label: t.nav.staffPay, href: "/dashboard/staff-pay", icon: WalletCards },
        { label: t.nav.membershipPlans, href: "/dashboard/membership", icon: CreditCard },
        { label: t.nav.plans, href: "/dashboard/plans", icon: Crown },
        { label: t.nav.payments, href: "/dashboard/payments", icon: Receipt },
      ],
    },
  ];
}

function sectionLabelFor(pathname: string, t: Dictionary): string {
  const labels: Record<string, string> = {
    "/dashboard": `${t.nav.groups.command} · ${t.nav.overview}`,
    "/dashboard/members": `${t.nav.groups.people} · ${t.nav.members}`,
    "/dashboard/trainers": `${t.nav.groups.people} · ${t.nav.trainers}`,
    "/dashboard/team-access": `${t.nav.groups.people} · ${t.nav.teamAccess}`,
    "/dashboard/session-requests": `${t.nav.groups.training} · ${t.nav.sessionRequests}`,
    "/dashboard/schedule": `${t.nav.groups.training} · ${t.nav.schedule}`,
    "/dashboard/classes": `${t.nav.groups.training} · ${t.nav.classes}`,
    "/dashboard/attendance": `${t.nav.groups.hardware} · ${t.nav.attendance}`,
    "/dashboard/live-floor": `${t.nav.groups.operations} · ${t.nav.liveFloor}`,
    "/dashboard/staff-pay": `${t.nav.groups.finance} · ${t.nav.staffPay}`,
    "/dashboard/membership": `${t.nav.groups.finance} · ${t.nav.membershipPlans}`,
    "/dashboard/plans": `${t.nav.groups.finance} · ${t.nav.plans}`,
    "/dashboard/payments": `${t.nav.groups.finance} · ${t.nav.payments}`,
    "/dashboard/settings": `${t.nav.groups.system} · ${t.nav.settings}`,
  };
  return labels[pathname] ?? t.nav.groups.operations;
}

function NavContent({
  pathname,
  onNavigate,
  gymName,
  gymPlan,
  gyms,
  activeGymId,
  onSwitchGym,
  roleLabel,
  displayName,
  initials,
  pendingRequests,
}: {
  pathname: string;
  onNavigate: () => void;
  gymName: string;
  gymPlan: "FREE" | "PREMIUM" | null;
  /** The owner's gyms (null for other roles, or while loading). */
  gyms: Gym[] | null;
  activeGymId: number | null;
  onSwitchGym: (gymId: number) => void;
  roleLabel: string;
  displayName: string;
  initials: string;
  pendingRequests: number;
}) {
  const { t } = useLanguage();
  const navGroups = buildNavGroups(t);
  // Only show the Premium lock once the plan is known — premium gyms must
  // never flash a lock while the gym is still loading.
  const planKnown = gymPlan !== null;
  const isPremium = gymPlan === "PREMIUM";
  const [switcherOpen, setSwitcherOpen] = useState(false);
  const totalGyms = gyms?.length ?? 1;
  const gymIndex = gyms ? Math.max(0, gyms.findIndex((gym) => gym.id === activeGymId)) + 1 : 1;
  const gymCountLabel =
    totalGyms <= 1
      ? t.nav.gymCountSingle
      : t.nav.gymCount.replace("{current}", String(gymIndex)).replace("{total}", String(totalGyms));
  return (
    <>
      <div className="p-4 pb-3">
        <Link href="/dashboard" onClick={onNavigate} className="flex items-center gap-3 rounded-2xl px-2 py-2 transition hover:bg-stone-100">
          <span className="relative grid size-10 shrink-0 place-items-center rounded-2xl bg-stone-100">
            <Image
              src="/GymSuit_logo_package/01-icon-brand.png"
              alt=""
              width={28}
              height={28}
              className="size-7 object-contain"
            />
            <SantaHat className="-right-3 -top-4 w-8 rotate-[18deg] drop-shadow-sm" />
          </span>
          <div>
            <p className="text-[15px] font-black tracking-tight text-stone-900">
              GymSuite <span aria-hidden="true">🎄</span>
            </p>
            <p className="mono mt-0.5 text-[9px] tracking-[0.14em] text-stone-400">{t.nav.operationsTag.toUpperCase()}</p>
          </div>
        </Link>
        {gyms ? (
          <div className="mt-4">
            <button
              type="button"
              onClick={() => setSwitcherOpen((open) => !open)}
              aria-expanded={switcherOpen}
              aria-label={t.nav.switchGym}
              className="flex w-full items-center justify-between gap-2 rounded-2xl bg-stone-100 px-4 py-3 text-left transition hover:bg-stone-200/70"
            >
              <span className="min-w-0">
                <span className="block truncate text-xs font-bold text-stone-900">{gymName}</span>
                <span className="mt-0.5 block text-[10px] font-medium text-stone-500">{gymCountLabel}</span>
              </span>
              <ChevronsUpDown className="size-4 shrink-0 text-stone-500" />
            </button>
            {switcherOpen && (
              <div className="mt-2 overflow-hidden rounded-2xl border border-stone-100 bg-white py-1.5 shadow-[0_8px_28px_rgba(20,20,16,0.10)]">
                {gyms.map((gym) => {
                  const active = gym.id === activeGymId;
                  return (
                    <button
                      key={gym.id}
                      type="button"
                      onClick={() => {
                        setSwitcherOpen(false);
                        if (!active) onSwitchGym(gym.id);
                      }}
                      aria-current={active ? "true" : undefined}
                      className="flex w-full items-center justify-between gap-2 px-4 py-2.5 text-left text-xs font-bold text-stone-700 transition hover:bg-stone-100"
                    >
                      <span className="truncate">{gym.name}</span>
                      {active && <Check className="size-3.5 shrink-0 text-stone-900" />}
                    </button>
                  );
                })}
                <div className="mx-3 my-1 h-px bg-stone-100" />
                <Link
                  href="/dashboard/settings#gyms"
                  onClick={() => {
                    setSwitcherOpen(false);
                    onNavigate();
                  }}
                  className="flex items-center gap-2 px-4 py-2.5 text-xs font-bold text-stone-700 transition hover:bg-stone-100"
                >
                  <Plus className="size-3.5" /> {t.nav.addGym}
                </Link>
              </div>
            )}
          </div>
        ) : (
          <div className="mt-4 flex w-full items-center justify-between rounded-2xl bg-stone-100 px-4 py-3 text-left">
            <span>
              <span className="block truncate text-xs font-bold text-stone-900">{gymName}</span>
              <span className="mt-0.5 block text-[10px] font-medium text-stone-500">{t.nav.gymCountSingle}</span>
            </span>
          </div>
        )}
      </div>
      <div className="mx-4 h-px bg-stone-100" />
      <div className="flex-1 overflow-y-auto px-3 py-3">
        {navGroups.map((group) => (
          <div key={group.label} className="pb-4">
            <p className="px-3 pb-2 text-[10px] font-bold uppercase tracking-[0.16em] text-stone-400">
              {group.label}
            </p>
            <div className="flex flex-col gap-1">
              {group.items.map((item) => {
                const active = pathname === item.href;
                const Icon = item.icon;
                // Live count for session requests; no badge when there is nothing pending.
                const badge =
                  item.href === "/dashboard/session-requests" ? pendingRequests : 0;
                // Premium-only entries on a free gym point at Plans instead of the page.
                if (item.premium === true && planKnown && !isPremium) {
                  return (
                    <Link
                      key={item.label}
                      href="/dashboard/plans"
                      onClick={onNavigate}
                      className="flex h-10 items-center gap-3 rounded-2xl px-3 text-[13px] font-bold text-stone-400 transition hover:bg-stone-100 hover:text-stone-900"
                    >
                      <Icon className="size-4 shrink-0" />
                      <span className="truncate">{item.label}</span>
                      <Lock className="ml-auto size-3.5 shrink-0" />
                      <span className="rounded-full bg-amber-100 px-2 py-0.5 text-[10px] font-black text-amber-800">
                        Premium
                      </span>
                    </Link>
                  );
                }
                return (
                  <Link
                    key={item.label}
                    href={item.href}
                    onClick={onNavigate}
                    className={`flex h-10 items-center gap-3 rounded-2xl px-3 text-[13px] font-bold transition ${
                      active
                        ? "bg-[#c7f36a] text-stone-900 shadow-[0_2px_12px_rgba(120,160,20,0.25)]"
                        : "text-stone-500 hover:bg-stone-100 hover:text-stone-900"
                    }`}
                  >
                    <Icon className="size-4 shrink-0" />
                    <span className="truncate">{item.label}</span>
                    {badge > 0 && (
                      <span className="ml-auto rounded-full bg-stone-900 px-2 py-0.5 text-[10px] font-black text-white">
                        {badge}
                      </span>
                    )}
                  </Link>
                );
              })}
            </div>
          </div>
        ))}
      </div>
      <div className="p-3">
        <Link
          href="/dashboard/settings"
          onClick={onNavigate}
          className={`flex h-10 items-center gap-3 rounded-2xl px-3 text-[13px] font-bold transition ${
            pathname === "/dashboard/settings"
              ? "bg-[#c7f36a] text-stone-900 shadow-[0_2px_12px_rgba(120,160,20,0.25)]"
              : "text-stone-500 hover:bg-stone-100 hover:text-stone-900"
          }`}
        >
          <Settings2 className="size-4 shrink-0" /> <span className="truncate">{t.nav.settings}</span>
        </Link>
        <div className="mx-1 my-3 h-px bg-stone-100" />
        <div className="flex items-center gap-3 rounded-2xl bg-stone-100 px-3 py-2.5">
          <div className="grid size-9 shrink-0 place-items-center rounded-2xl bg-[#c7f36a] text-[10px] font-black text-stone-900">
            {initials}
          </div>
          <div className="min-w-0">
            <p className="truncate text-xs font-bold text-stone-900">{displayName}</p>
            <p className="mt-0.5 truncate text-[10px] font-medium text-stone-500">
              {roleLabel} · {gymName}
            </p>
          </div>
        </div>
      </div>
    </>
  );
}

// /dashboard is the staff console — trainers and members have their own dashboards and don't belong here.
const STAFF_ROLES: LoginResponse["role"][] = ["ADMIN", "OWNER", "MANAGER"];

export function DashboardShell({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const session = useSession();
  const { t } = useLanguage();
  const [navOpen, setNavOpen] = useState(false);
  const [gymName, setGymName] = useState<string | null>(null);
  const [gymPlan, setGymPlan] = useState<"FREE" | "PREMIUM" | null>(null);
  const [myGyms, setMyGyms] = useState<Gym[] | null>(null);
  const [pendingRequests, setPendingRequests] = useState(0);
  const [userName, setUserName] = useState<string | null>(null);
  const [logoutConfirmOpen, setLogoutConfirmOpen] = useState(false);
  const [notificationsOpen, setNotificationsOpen] = useState(false);
  const closeNav = () => setNavOpen(false);
  const sectionLabel = sectionLabelFor(pathname, t);

  useEffect(() => {
    if (!session) return;
    if (!STAFF_ROLES.includes(session.role)) {
      router.replace(dashboardPathForRole(session.role));
    }
  }, [session, router]);

  useEffect(() => {
    if (!session?.gymId) return;
    getGym(session.gymId)
      .then((gym) => {
        setGymName(gym.name);
        setGymPlan(gym.plan);
      })
      .catch(() => {});
  }, [session?.gymId]);

  // Owners can run several gyms: load them for the switcher, and fall back to the
  // first gym if the remembered one is gone (e.g. deleted).
  useEffect(() => {
    if (session?.role !== "OWNER") return;
    listMyGyms()
      .then((gyms) => {
        setMyGyms(gyms);
        if (gyms.length > 0 && !gyms.some((gym) => gym.id === session.gymId)) {
          switchToGym(gyms[0].id);
        }
      })
      .catch(() => {});
  }, [session?.role, session?.gymId]);

  // Keep the Session requests badge honest: reflect the real pending count,
  // and refresh on navigation so it updates after approve/reject actions.
  useEffect(() => {
    if (!session?.gymId) return;
    listSessionRequests(session.gymId)
      .then((requests) =>
        setPendingRequests(requests.filter((r) => r.status === "PENDING").length)
      )
      .catch(() => {});
  }, [session?.gymId, pathname]);

  useEffect(() => {
    if (!session) return;
    getCurrentUser()
      .then((user) => setUserName(user.displayName))
      .catch(() => {});
  }, [session]);

  const displayGymName = gymName ?? t.settings.yourGym;
  const roleLabel = session ? (t.roles[session.role as keyof typeof t.roles] ?? session.role) : "";
  const displayName = userName ?? "";
  const initials =
    displayName
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((part) => part[0]?.toUpperCase())
      .join("") || "…";

  const handleLogout = () => {
    void logout().finally(() => router.push("/login"));
  };

  if (session && !STAFF_ROLES.includes(session.role)) {
    return null;
  }

  return (
    <div className="xmas flex min-h-screen bg-[#f6f6f0] text-[#24241f]">
      <Snowfall />
      <aside
        className={`fixed inset-y-0 left-0 z-40 flex w-64 shrink-0 flex-col border-r border-stone-200/70 bg-white transition-transform duration-200 lg:static lg:translate-x-0 ${
          navOpen ? "translate-x-0" : "-translate-x-full"
        }`}
      >
        <NavContent
          pathname={pathname}
          onNavigate={closeNav}
          gymName={displayGymName}
          gymPlan={gymPlan}
          gyms={myGyms}
          activeGymId={session?.gymId ?? null}
          onSwitchGym={switchToGym}
          roleLabel={roleLabel}
          displayName={displayName || "…"}
          initials={initials}
          pendingRequests={pendingRequests}
        />
      </aside>

      {navOpen && (
        <div
          className="fixed inset-0 z-30 bg-black/40 lg:hidden"
          onClick={closeNav}
          aria-hidden="true"
        />
      )}

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="relative flex h-16 shrink-0 items-center justify-between border-b border-[#e1e1da] bg-[#f6f6f0]/90 px-4 backdrop-blur-sm sm:px-7">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setNavOpen((open) => !open)}
              className="grid size-9 place-items-center border border-[#dddDd6] bg-white lg:hidden"
              aria-label={navOpen ? t.header.closeMenu : t.header.openMenu}
              aria-expanded={navOpen}
            >
              {navOpen ? <X className="size-4" /> : <Menu className="size-4" />}
            </button>
            <p className="hidden text-xs font-semibold text-[#777770] sm:block">
              {displayGymName} <span className="mx-1 text-[#b1b1aa]">/</span> {sectionLabel}
            </p>
          </div>
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setNotificationsOpen(true)}
              className="relative grid size-9 place-items-center border border-[#dddDd6] bg-white transition hover:border-[#24241f]"
              aria-label={t.header.openNotifications}
            >
              <Bell className="size-4" />
            </button>
            <button className="hidden items-center gap-2 bg-[#24241f] px-3 py-2 text-xs font-bold text-white transition hover:bg-[#42423a] sm:flex">
              <Landmark className="size-3.5 text-[#f4c542]" /> {t.header.gymAdministration}
            </button>
            <button
              type="button"
              onClick={() => setLogoutConfirmOpen(true)}
              className="grid size-9 place-items-center border border-[#dddDd6] bg-white transition hover:border-[#24241f]"
              aria-label={t.header.logOut}
              title={t.header.logOut}
            >
              <LogOut className="size-4" />
            </button>
          </div>
          <LightString />
        </header>
        <main className="min-w-0 flex-1 px-4 py-6 sm:px-7 lg:px-9 lg:py-8">{children}</main>
        <footer className="flex shrink-0 flex-wrap items-center justify-between gap-2 px-4 pb-5 sm:px-7 lg:px-9">
          <p className="text-[11px] text-[#a3a39a]">
            Version {BUILD_INFO.version} · Built {BUILD_INFO.builtAt}
          </p>
          <p className="text-[11px] text-[#a3a39a]">
            {t.header.support}:{" "}
            <a href="tel:+919746795137" className="font-semibold text-[#777770] hover:text-[#24241f]">
              +91 97467 95137
            </a>{" "}
            ·{" "}
            <a href="tel:+919526920286" className="font-semibold text-[#777770] hover:text-[#24241f]">
              +91 95269 20286
            </a>
          </p>
        </footer>
      </div>

      {logoutConfirmOpen && (
        <ConfirmDialog
          title={t.header.logOutTitle}
          description={t.header.logOutDescription}
          confirmLabel={t.header.logOut}
          onConfirm={handleLogout}
          onCancel={() => setLogoutConfirmOpen(false)}
        />
      )}
      {notificationsOpen && <NotificationSheet onClose={() => setNotificationsOpen(false)} />}
    </div>
  );
}

export function PageHeading({
  eyebrow,
  title,
  description,
  actions,
}: {
  eyebrow: string;
  title: ReactNode;
  description: string;
  actions?: ReactNode;
}) {
  return (
    <section className="relative flex flex-col gap-5 overflow-hidden border-b border-[#d8d8d1] pb-7 sm:flex-row sm:items-end sm:justify-between">
      <div>
        <p className="ledger-label">{eyebrow}</p>
        <h1 className="display-face mt-3 text-4xl leading-[0.88] tracking-[-0.045em] text-[#24241f] sm:text-5xl">
          {title}
        </h1>
        <p className="mt-3 max-w-md text-sm text-[#6e6e67]">{description}</p>
      </div>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </section>
  );
}
