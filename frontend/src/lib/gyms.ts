import { authFetch } from "@/lib/auth";

export type Gym = {
  id: number;
  name: string;
  addressLine: string | null;
  city: string | null;
  state: string | null;
  postalCode: string | null;
  country: string | null;
  phone: string | null;
  email: string | null;
  logoUrl: string | null;
  upiId: string | null;
  joiningFee: number | null;
  joiningFeeCurrency: string | null;
  /** The gym's GymSuit plan: FREE or PREMIUM. Bulk add and the registration QR are Premium-only. */
  plan: "FREE" | "PREMIUM";
};

export function getGym(gymId: number) {
  return authFetch<Gym>(`/api/gyms/${gymId}`);
}

export type GymInput = {
  name: string;
  addressLine?: string;
  city?: string;
  state?: string;
  postalCode?: string;
  country?: string;
  phone?: string;
  email?: string;
  logoUrl?: string;
  upiId?: string;
  joiningFee?: number;
  joiningFeeCurrency?: string;
};

/** Builds a full GymInput from an existing Gym, so a PUT never wipes out fields it isn't changing. */
export function gymToInput(gym: Gym): GymInput {
  return {
    name: gym.name,
    addressLine: gym.addressLine ?? undefined,
    city: gym.city ?? undefined,
    state: gym.state ?? undefined,
    postalCode: gym.postalCode ?? undefined,
    country: gym.country ?? undefined,
    phone: gym.phone ?? undefined,
    email: gym.email ?? undefined,
    logoUrl: gym.logoUrl ?? undefined,
    upiId: gym.upiId ?? undefined,
    joiningFee: gym.joiningFee ?? undefined,
    joiningFeeCurrency: gym.joiningFeeCurrency ?? undefined,
  };
}

export function updateGym(gymId: number, input: GymInput) {
  return authFetch<Gym>(`/api/gyms/${gymId}`, {
    method: "PUT",
    body: JSON.stringify(input),
  });
}

/** Every gym the signed-in owner runs, their first gym first. Owner only. */
export function listMyGyms() {
  return authFetch<Gym[]>(`/api/gyms/mine`);
}

/** Adds another gym for the signed-in owner. Owner only. */
export function createMyGym(input: GymInput) {
  return authFetch<Gym>(`/api/gyms/mine`, {
    method: "POST",
    body: JSON.stringify(input),
  });
}
