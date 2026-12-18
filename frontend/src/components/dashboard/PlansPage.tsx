"use client";

/* GymSuit plans: Free and Premium. Premium unlocks bulk add and the member
 * registration QR code. There is no payment flow in the app yet — a gym
 * upgrades by paying GymSuit, and Premium is then enabled for the gym. */
import { useEffect, useState } from "react";
import { Check, Crown, Mail } from "lucide-react";
import { FlexButton, FlexCard, FlexPageHeader, FlexPill } from "@/components/dashboard/ui";
import { useSession } from "@/hooks/useSession";
import { getGym, type Gym } from "@/lib/gyms";

const FREE_FEATURES = [
  "Add members one by one",
  "Member profiles, payments & subscriptions",
  "Trainers, schedules & attendance",
  "Workout & nutrition tracking",
];

const PREMIUM_FEATURES = [
  "Everything in Free",
  "Bulk add members from Excel",
  "Member registration QR code",
  "Trainers & team access",
];

export default function PlansPage() {
  const session = useSession();
  const [gym, setGym] = useState<Gym | null>(null);
  const [showUpgradeHelp, setShowUpgradeHelp] = useState(false);

  useEffect(() => {
    if (!session?.gymId) return;
    getGym(session.gymId)
      .then(setGym)
      .catch(() => {});
  }, [session?.gymId]);

  const isPremium = gym?.plan === "PREMIUM";

  return (
    <div className="page-enter mx-auto w-full max-w-5xl space-y-4 pb-4">
      <FlexPageHeader
        title="My subscription plan"
        subtitle="One plan for your gym — upgrade when you're ready."
      />

      <div className="grid gap-4 sm:grid-cols-2">
        <FlexCard>
          <div className="flex items-start justify-between gap-3">
            <div>
              <h2 className="text-lg font-black tracking-tight text-stone-900">Free</h2>
              <p className="mt-1 text-sm font-medium text-stone-500">For getting started</p>
            </div>
            {!isPremium && <FlexPill tone="lime">Current plan</FlexPill>}
          </div>
          <p className="mt-5 text-4xl font-black tracking-tight text-stone-900">
            ₹0<span className="ml-1 text-base font-bold text-stone-500">/ forever</span>
          </p>
          <ul className="mt-5 space-y-2.5">
            {FREE_FEATURES.map((feature) => (
              <li key={feature} className="flex items-start gap-2 text-sm font-medium text-stone-700">
                <Check className="mt-0.5 size-4 shrink-0 text-stone-900" />
                {feature}
              </li>
            ))}
          </ul>
        </FlexCard>

        <FlexCard className="border-2 border-[#c7f36a]">
          <div className="flex items-start justify-between gap-3">
            <div>
              <h2 className="flex items-center gap-2 text-lg font-black tracking-tight text-stone-900">
                <Crown className="size-5" /> Premium
              </h2>
              <p className="mt-1 text-sm font-medium text-stone-500">For gyms growing fast</p>
            </div>
            {isPremium ? (
              <FlexPill tone="lime">Current plan</FlexPill>
            ) : (
              <FlexPill tone="amber">Recommended</FlexPill>
            )}
          </div>
          <p className="mt-5 text-4xl font-black tracking-tight text-stone-900">
            ₹1,000<span className="ml-1 text-base font-bold text-stone-500">/ month</span>
          </p>
          <p className="mt-1 text-sm font-bold text-stone-500">
            or ₹9,000 / year if paid yearly
          </p>
          <ul className="mt-5 space-y-2.5">
            {PREMIUM_FEATURES.map((feature) => (
              <li key={feature} className="flex items-start gap-2 text-sm font-medium text-stone-700">
                <Check className="mt-0.5 size-4 shrink-0 text-stone-900" />
                {feature}
              </li>
            ))}
          </ul>
          {!isPremium && (
            <div className="mt-6">
              <FlexButton variant="lime" onClick={() => setShowUpgradeHelp(true)} className="w-full justify-center">
                <Crown className="size-4" /> Upgrade to Premium
              </FlexButton>
              {showUpgradeHelp && (
                <div className="mt-4 rounded-2xl bg-stone-100 p-4">
                  <p className="text-sm leading-relaxed text-stone-700">
                    Premium is ₹1,000/month, or ₹9,000 if paid yearly. To upgrade, write to
                    GymSuit and we&apos;ll enable Premium for your gym once payment is confirmed.
                  </p>
                  <a
                    href="mailto:support@zeezaglobal.ca?subject=GymSuit%20Premium%20upgrade"
                    className="mt-3 inline-flex items-center gap-2 rounded-full bg-stone-900 px-4 py-2.5 text-sm font-bold text-white transition hover:bg-stone-700 active:scale-[0.97]"
                  >
                    <Mail className="size-4" /> Email GymSuit to upgrade
                  </a>
                </div>
              )}
            </div>
          )}
        </FlexCard>
      </div>

      <p className="text-xs font-medium text-stone-500">
        Prices in INR. Premium is billed monthly, or yearly at ₹9,000. Upgrades are enabled by
        GymSuit after payment — there is no payment flow in the app yet.
      </p>
    </div>
  );
}
