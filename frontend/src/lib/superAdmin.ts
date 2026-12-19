import { authFetch } from "@/lib/auth";

/*
 * Super admin (platform owner) APIs — gymsuit.app/superadmin.
 * Every /api/admin endpoint answers 403 to anyone who isn't the super admin,
 * so a successful getAdminStats() call is also the access check.
 */

export type AdminStats = {
  totalGyms: number;
  premiumGyms: number;
  freeGyms: number;
  gymOwners: number;
  totalMembers: number;
  totalTrainers: number;
  totalUsers: number;
  usersByRole: Record<string, number>;
};

export type AdminGym = {
  id: number;
  name: string;
  plan: "FREE" | "PREMIUM" | string;
  owner: { id: number; firstName: string; lastName: string; email: string | null; phone: string | null } | null;
  memberCount: number;
  trainerCount: number;
};

export type AdminUser = {
  id: number;
  email: string;
  role: string;
  gymId: number | null;
  trainerId: number | null;
  memberId: number | null;
  managerId: number | null;
  enabled: boolean;
};

export type DeleteResult = {
  gymId: number;
  gymName: string;
  deleted: string[];
  failed: string[];
};

export function getAdminStats() {
  return authFetch<AdminStats>("/api/admin/stats");
}

export function listAdminGyms() {
  return authFetch<AdminGym[]>("/api/admin/gyms");
}

export function listAdminUsers(role?: string) {
  const query = role ? `?role=${encodeURIComponent(role)}` : "";
  return authFetch<AdminUser[]>(`/api/admin/users${query}`);
}

export function setUserEnabled(userId: number, enabled: boolean) {
  return authFetch<AdminUser>(`/api/admin/users/${userId}/${enabled ? "enable" : "disable"}`, { method: "POST" });
}

/** Deletes only the login (plus its tokens). The person's gym records stay. */
export function deleteUserLogin(userId: number) {
  return authFetch<void>(`/api/admin/users/${userId}`, { method: "DELETE" });
}

export function setGymPlan(gymId: number, plan: "FREE" | "PREMIUM") {
  return authFetch<unknown>(`/api/gyms/${gymId}/plan`, {
    method: "POST",
    body: JSON.stringify({ plan }),
  });
}

/** Permanently deletes a gym and everything in it. Needs a fresh OTP sent to the super admin's email. */
export function deleteGym(gymId: number, otp: string) {
  return authFetch<DeleteResult>(`/api/admin/gyms/${gymId}/delete`, {
    method: "POST",
    body: JSON.stringify({ otp }),
  });
}

export type AdminOtp = {
  email: string;
  code: string;
  status: "ACTIVE" | "USED" | "EXPIRED";
  expiresAt: string;
  userId: number | null;
  role: string | null;
  name: string | null;
  phone: string | null;
  gymName: string | null;
};

/**
 * Newest login code per email from the last ~30 minutes, so the super admin can
 * read a code out over the phone when the email didn't arrive. Never includes the
 * super admin's own codes.
 */
export function listRecentOtps() {
  return authFetch<AdminOtp[]>("/api/admin/otps");
}

export type PurgeResult = {
  email: string;
  deleted: string[];
  failed: string[];
};

/**
 * Permanently deletes ONE person and everything tied to them: login, member /
 * trainer / manager records in every gym, payments, health, food, workouts,
 * challenges and points. Runs in one transaction (all or nothing). Needs a fresh
 * OTP sent to the super admin's email.
 */
export function purgeUser(email: string, userId: number, otp: string) {
  return authFetch<PurgeResult>("/api/admin/purge", {
    method: "POST",
    body: JSON.stringify({ email, userId, otp }),
  });
}

/*
 * The email the super admin signed in with — needed to send fresh OTPs for
 * permanent deletes (the session token itself doesn't carry the email).
 */
const EMAIL_KEY = "gymsuite_superadmin_email";

export function saveSuperAdminEmail(email: string) {
  localStorage.setItem(EMAIL_KEY, email);
}

export function getSuperAdminEmail(): string | null {
  return typeof window === "undefined" ? null : localStorage.getItem(EMAIL_KEY);
}

/** For useSyncExternalStore: the saved email never changes while a page is open. */
export function subscribeSuperAdminEmail() {
  return () => {};
}

export function clearSuperAdminEmail() {
  localStorage.removeItem(EMAIL_KEY);
}
