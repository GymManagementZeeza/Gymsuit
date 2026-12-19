"use client";

import { useEffect, useState, useSyncExternalStore } from "react";
import { useRouter } from "next/navigation";
import { ArrowRight, Mail, ShieldCheck } from "lucide-react";
import ErrorBanner from "@/components/ErrorBanner";
import { logout, requestOtp, saveSession, verifyOtp } from "@/lib/auth";
import {
  getAdminStats,
  getSuperAdminEmail,
  saveSuperAdminEmail,
  subscribeSuperAdminEmail,
} from "@/lib/superAdmin";

const RESEND_COOLDOWN_SECONDS = 30;

/**
 * Super admin sign-in (gymsuit.app/superadmin/login): email → 6-digit code.
 * After the code verifies, the session is only kept if the account can actually
 * reach the super admin API; anyone else is signed straight back out.
 */
export default function SuperAdminLoginCard() {
  const router = useRouter();
  const [step, setStep] = useState<"email" | "code">("email");
  // Prefill with the email used last time (read after hydration; null on the server).
  const savedEmail = useSyncExternalStore(subscribeSuperAdminEmail, getSuperAdminEmail, () => null);
  const [typedEmail, setEmail] = useState<string | null>(null);
  const email = typedEmail ?? savedEmail ?? "";
  const [otp, setOtp] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [cooldown, setCooldown] = useState(0);

  useEffect(() => {
    if (cooldown <= 0) return;
    const timer = setInterval(() => setCooldown((s) => s - 1), 1000);
    return () => clearInterval(timer);
  }, [cooldown]);

  const sendCode = async () => {
    setError(null);
    setLoading(true);
    try {
      await requestOtp(email.trim());
      setStep("code");
      setOtp("");
      setCooldown(RESEND_COOLDOWN_SECONDS);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not send the code.");
    } finally {
      setLoading(false);
    }
  };

  const handleEmail = (event: React.FormEvent) => {
    event.preventDefault();
    void sendCode();
  };

  const handleVerify = async (event: React.FormEvent) => {
    event.preventDefault();
    setError(null);
    setLoading(true);
    const trimmed = email.trim();
    try {
      const session = await verifyOtp(trimmed, otp);
      saveSession(session);
      try {
        await getAdminStats();
      } catch {
        await logout();
        setError("This account doesn't have super admin access.");
        setStep("email");
        setLoading(false);
        return;
      }
      saveSuperAdminEmail(trimmed);
      router.replace("/superadmin");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not verify that code.");
      setLoading(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-stone-950 px-6 py-16 text-white">
      <div className="w-full max-w-[400px]">
        <div className="mb-8 flex items-center gap-3">
          <span className="grid size-11 place-items-center rounded-2xl bg-[#c7f36a] text-stone-900">
            <ShieldCheck className="size-5" />
          </span>
          <div>
            <p className="text-lg font-black tracking-tight">GymSuit</p>
            <p className="text-[11px] font-bold uppercase tracking-[0.14em] text-white/50">Super admin</p>
          </div>
        </div>

        <h1 className="text-3xl font-black tracking-tight">
          {step === "email" ? "Platform sign-in" : "Enter your code"}
        </h1>
        <p className="mt-3 text-sm leading-6 text-white/60">
          {step === "email"
            ? "Restricted area. We'll email a one-time code to the super admin address."
            : `We sent a 6-digit code to ${email.trim()}. It expires in 5 minutes.`}
        </p>

        {step === "email" ? (
          <form className="mt-8 flex flex-col gap-4" onSubmit={handleEmail}>
            <label className="flex flex-col gap-2">
              <span className="text-[11px] font-bold uppercase tracking-[0.13em] text-white/50">Email</span>
              <span className="flex items-center gap-2.5 rounded-xl border border-white/15 bg-white/5 px-4 py-3.5 focus-within:border-[#c7f36a]">
                <Mail className="size-4 shrink-0 text-white/40" />
                <input
                  type="email"
                  autoComplete="email"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="you@example.com"
                  className="w-full bg-transparent text-white outline-none placeholder:text-white/25"
                />
              </span>
            </label>
            {error && <ErrorBanner message={error} />}
            <button
              type="submit"
              disabled={loading || !email.trim()}
              className="mt-1 inline-flex w-full items-center justify-center gap-2 rounded-full bg-[#c7f36a] py-3.5 font-bold text-stone-900 transition hover:bg-[#d8ff8a] disabled:opacity-60"
            >
              {loading ? "Sending…" : "Send code"} <ArrowRight className="size-4" />
            </button>
          </form>
        ) : (
          <>
            <form className="mt-8 flex flex-col gap-4" onSubmit={handleVerify}>
              <label className="flex flex-col gap-2">
                <span className="text-[11px] font-bold uppercase tracking-[0.13em] text-white/50">6-digit code</span>
                <span className="flex items-center gap-2.5 rounded-xl border border-white/15 bg-white/5 px-4 py-3.5 focus-within:border-[#c7f36a]">
                  <ShieldCheck className="size-4 shrink-0 text-white/40" />
                  <input
                    type="text"
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    maxLength={6}
                    required
                    autoFocus
                    value={otp}
                    onChange={(e) => setOtp(e.target.value.replace(/\D/g, ""))}
                    placeholder="123456"
                    className="w-full bg-transparent text-lg font-semibold tracking-[0.3em] text-white outline-none placeholder:text-white/25"
                  />
                </span>
              </label>
              {error && <ErrorBanner message={error} />}
              <button
                type="submit"
                disabled={loading || otp.length !== 6}
                className="mt-1 inline-flex w-full items-center justify-center gap-2 rounded-full bg-[#c7f36a] py-3.5 font-bold text-stone-900 transition hover:bg-[#d8ff8a] disabled:opacity-60"
              >
                {loading ? "Verifying…" : "Verify & sign in"} <ArrowRight className="size-4" />
              </button>
            </form>
            <div className="mt-6 flex items-center justify-between text-sm">
              <button
                type="button"
                onClick={() => void sendCode()}
                disabled={cooldown > 0 || loading}
                className="font-semibold text-white/60 hover:text-white disabled:cursor-not-allowed disabled:text-white/30"
              >
                {cooldown > 0 ? `Resend code in ${cooldown}s` : "Resend code"}
              </button>
              <button
                type="button"
                onClick={() => {
                  setStep("email");
                  setError(null);
                }}
                className="font-semibold text-white/60 hover:text-white"
              >
                Change email
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  );
}
