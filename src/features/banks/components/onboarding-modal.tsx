"use client";

import { useRouter } from "next/navigation";
import { Modal } from "@/components/modal";
import { Button } from "@/components/button";

interface OnboardingModalProps {
  open: boolean;
  onSkip: () => void;
}

// First-run welcome. Copy is fixed by the product spec; Connect leads to
// the Accounts page, Skip lets the user explore with an honest empty state.
export function OnboardingModal({ open, onSkip }: OnboardingModalProps) {
  const router = useRouter();

  return (
    <Modal open={open} onClose={onSkip} title="Connect your accounts to get started">
      <div className="p-5 sm:p-6">
        <h2 className="text-lg font-semibold text-navy">
          Connect your accounts to get started
        </h2>
        <p className="mt-2 text-sm leading-6 text-[#425466]">
          Bring your financial transactions together in one place. CommitWise
          will help identify recurring payments, understand your financial
          commitments and calculate how much you can safely spend.
        </p>
        <div className="mt-5 flex flex-col gap-2 sm:flex-row sm:justify-end">
          <Button variant="secondary" onClick={onSkip}>
            Skip for now
          </Button>
          <Button
            variant="primary"
            onClick={() => {
              onSkip();
              router.push("/accounts");
            }}
          >
            Connect Financial Account
          </Button>
        </div>
      </div>
    </Modal>
  );
}
