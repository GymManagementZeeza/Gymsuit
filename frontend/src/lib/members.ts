import { authFetch, authFetchBlob, authFetchForm, type Gender } from "@/lib/auth";
import type { PaymentMethod } from "@/lib/memberPayments";

export type Member = {
  id: number;
  gymId: number;
  firstName: string;
  lastName: string;
  email: string | null;
  phone: string;
  dateOfBirth: string | null;
  gender: Gender | null;
  heightCm: number | null;
  weightKg: number | null;
  goalWeightKg: number | null;
  goalTargetDate: string | null;
  bloodGroup: string | null;
  medicalNotes: string | null;
  emergencyContactName: string | null;
  emergencyContactPhone: string | null;
  emergencyContactRelationship: string | null;
  waiverAccepted: boolean;
  joinDate: string;
  joiningFeePaid: boolean;
  joiningFeePaidAt: string | null;
  trainerId: number | null;
  trainerFirstName: string | null;
  trainerLastName: string | null;
};

export type MemberInput = {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  dateOfBirth?: string;
  gender?: Gender;
  heightCm?: number;
  weightKg?: number;
  bloodGroup?: string;
  medicalNotes?: string;
  emergencyContactName?: string;
  emergencyContactPhone?: string;
  emergencyContactRelationship?: string;
  waiverAccepted: boolean;
  joinDate: string;
};

export function listMembers(gymId: number) {
  return authFetch<Member[]>(`/api/gyms/${gymId}/members`);
}

export function getMember(gymId: number, id: number) {
  return authFetch<Member>(`/api/gyms/${gymId}/members/${id}`);
}

export function createMember(gymId: number, input: MemberInput) {
  return authFetch<Member>(`/api/gyms/${gymId}/members`, {
    method: "POST",
    body: JSON.stringify(input),
  });
}

export function updateMember(gymId: number, id: number, input: MemberInput) {
  return authFetch<Member>(`/api/gyms/${gymId}/members/${id}`, {
    method: "PUT",
    body: JSON.stringify(input),
  });
}

/**
 * The member list's "Delete member": hides the member from the gym and stops their
 * sign-in and door access by disabling their login. Nothing is deleted; the GymSuit
 * super admin can restore them.
 */
export function removeMember(gymId: number, id: number) {
  return authFetch<void>(`/api/gyms/${gymId}/members/${id}/remove`, {
    method: "POST",
  });
}

export function deleteMember(gymId: number, id: number) {
  return authFetch<void>(`/api/gyms/${gymId}/members/${id}`, {
    method: "DELETE",
  });
}

export function updateMemberWeight(gymId: number, id: number, weightKg: number) {
  return authFetch<Member>(`/api/gyms/${gymId}/members/${id}/weight`, {
    method: "PUT",
    body: JSON.stringify({ weightKg }),
  });
}

export function updateMemberGoal(gymId: number, id: number, goalWeightKg: number, goalTargetDate: string) {
  return authFetch<Member>(`/api/gyms/${gymId}/members/${id}/goal`, {
    method: "PUT",
    body: JSON.stringify({ goalWeightKg, goalTargetDate }),
  });
}

export function assignMemberTrainer(gymId: number, id: number, trainerId: number | null) {
  return authFetch<Member>(`/api/gyms/${gymId}/members/${id}/trainer`, {
    method: "PUT",
    body: JSON.stringify({ trainerId }),
  });
}

export function payJoiningFee(gymId: number, memberId: number, paymentMethod: PaymentMethod, notes?: string) {
  return authFetch<{ id: number }>(`/api/gyms/${gymId}/members/${memberId}/payments/joining-fee`, {
    method: "POST",
    body: JSON.stringify({ paymentMethod, notes }),
  });
}

export type BulkImportRowError = {
  row: number;
  email: string;
  message: string;
};

export type BulkImportResult = {
  totalRows: number;
  imported: number;
  failed: number;
  errors: BulkImportRowError[];
};

/** The columns a bulk-import file must have — shown in the in-app help and the template. */
export const BULK_IMPORT_COLUMNS: { name: string; required: boolean; format: string }[] = [
  { name: "First name", required: true, format: "Text" },
  { name: "Last name", required: true, format: "Text" },
  { name: "Email", required: true, format: "Must be unique — it becomes their login" },
  { name: "Phone", required: true, format: "Text" },
  { name: "Plan name", required: true, format: "Must match an active plan in this gym exactly" },
  { name: "Expiry date", required: true, format: "YYYY-MM-DD, today or later" },
  { name: "Join date", required: false, format: "YYYY-MM-DD, defaults to today" },
  { name: "Date of birth", required: false, format: "YYYY-MM-DD" },
  { name: "Gender", required: false, format: "Male, Female or Other" },
  { name: "Blood group", required: false, format: "e.g. O+" },
  { name: "Emergency contact name", required: false, format: "Text" },
  { name: "Emergency contact phone", required: false, format: "Text" },
];

/** Uploads an Excel file of existing members — one row per member, each with their own expiry date. */
export function bulkImportMembers(gymId: number, file: File) {
  const formData = new FormData();
  formData.append("file", file);
  return authFetchForm<BulkImportResult>(`/api/gyms/${gymId}/members/bulk-import`, formData);
}

/** Downloads the blank import file: the documented columns plus two example rows. */
export async function downloadBulkImportTemplate(gymId: number) {
  const blob = await authFetchBlob(`/api/gyms/${gymId}/members/bulk-import/template`);
  if (!blob) {
    throw new Error("Could not download the template.");
  }
  return blob;
}
