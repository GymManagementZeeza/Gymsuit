import { authFetch } from "@/lib/auth";
import type { PaymentMethod } from "@/lib/memberPayments";

export type TransactionDirection = "INCOME" | "EXPENSE";

export type GymTransactionRecord = {
  id: number;
  gymId: number;
  memberId: number | null;
  trainerId: number | null;
  managerId: number | null;
  direction: TransactionDirection;
  description: string;
  amount: number;
  currency: string;
  paymentMethod: PaymentMethod;
  occurredOn: string;
  notes: string | null;
  createdAt: string;
};

export type TransactionInput = {
  direction: TransactionDirection;
  description: string;
  amount: number;
  currency: string;
  paymentMethod: PaymentMethod;
  memberId?: number;
  trainerId?: number;
  managerId?: number;
  occurredOn: string;
  notes?: string;
};

export function listTransactions(gymId: number) {
  return authFetch<GymTransactionRecord[]>(`/api/gyms/${gymId}/transactions`);
}

/** Replaces every field of an entry. Send trainerId / managerId / memberId back to keep those links. */
export function updateTransaction(gymId: number, id: number, input: TransactionInput) {
  return authFetch<GymTransactionRecord>(`/api/gyms/${gymId}/transactions/${id}`, {
    method: "PUT",
    body: JSON.stringify(input),
  });
}

export function deleteTransaction(gymId: number, id: number) {
  return authFetch<void>(`/api/gyms/${gymId}/transactions/${id}`, { method: "DELETE" });
}

export function recordTransaction(gymId: number, input: TransactionInput) {
  return authFetch<GymTransactionRecord>(`/api/gyms/${gymId}/transactions`, {
    method: "POST",
    body: JSON.stringify(input),
  });
}
