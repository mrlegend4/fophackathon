"use client";

import { useState, type FormEvent } from "react";
import { formatRm } from "@/lib/format";
import {
  SAFE_TO_SPEND_TODAY,
  assessPurchase,
  type PurchaseCheckResult,
} from "../data/demo-safe-to-spend";

const VERDICT_STYLES = {
  "can-buy": {
    label: "Can buy",
    className: "bg-[#0E9F6E]/10 text-[#0B7A57]",
  },
  "consider-waiting": {
    label: "Consider waiting",
    className: "bg-[#D97706]/10 text-[#92400E]",
  },
  "not-recommended": {
    label: "Not recommended",
    className: "bg-[#CD3D64]/10 text-[#CD3D64]",
  },
} as const;

// Structured affordability check: two inputs, one button, a defined result
// layout. Deliberately not a chat interface.
export function PurchaseCheck() {
  const [product, setProduct] = useState("");
  const [amount, setAmount] = useState("");
  const [result, setResult] = useState<PurchaseCheckResult | null>(null);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    const parsed = Number(amount);
    if (!product.trim()) {
      setError("Describe what you plan to buy.");
      setResult(null);
      return;
    }
    if (!Number.isFinite(parsed) || parsed <= 0) {
      setError("Enter a valid amount in RM.");
      setResult(null);
      return;
    }
    setError(null);
    setResult(assessPurchase({ product: product.trim(), amount: parsed }, SAFE_TO_SPEND_TODAY));
  };

  return (
    <section
      aria-labelledby="purchase-check-heading"
      className="rounded-xl border border-line bg-white p-5 sm:p-6"
    >
      <h2 id="purchase-check-heading" className="text-base font-semibold text-navy">
        Planning to buy something?
      </h2>
      <p className="mt-1 text-sm leading-5 text-[#425466]">
        Check how a purchase could affect your available spending money.
      </p>

      <form onSubmit={handleSubmit} className="mt-4">
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-[1fr_auto]">
          <div>
            <label
              htmlFor="purchase-product"
              className="block text-xs font-medium text-[#425466]"
            >
              Product or purchase
            </label>
            <input
              id="purchase-product"
              type="text"
              value={product}
              onChange={(event) => setProduct(event.target.value)}
              placeholder="e.g. New headphones"
              className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo"
            />
          </div>
          <div>
            <label
              htmlFor="purchase-amount"
              className="block text-xs font-medium text-[#425466]"
            >
              Amount (RM)
            </label>
            <input
              id="purchase-amount"
              type="number"
              inputMode="decimal"
              min="0"
              step="0.01"
              value={amount}
              onChange={(event) => setAmount(event.target.value)}
              placeholder="300"
              className="mt-1.5 min-h-[40px] w-full rounded-lg border border-line-strong bg-white px-3.5 text-sm tabular-nums text-navy placeholder:text-muted focus:border-indigo focus:outline-2 focus:outline-offset-1 focus:outline-indigo sm:w-32"
            />
          </div>
        </div>
        {error && (
          <p role="alert" className="mt-2 text-xs font-medium text-[#CD3D64]">
            {error}
          </p>
        )}
        <button
          type="submit"
          className="mt-4 inline-flex min-h-[40px] w-full items-center justify-center rounded-lg border border-transparent bg-indigo px-4 text-sm font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo sm:w-auto"
        >
          Check purchase
        </button>
      </form>

      {result && (
        <div
          role="status"
          aria-label="Purchase assessment"
          className="mt-5 rounded-lg border border-line bg-faint p-4"
        >
          <div className="flex items-center justify-between gap-3">
            <span
              className={`inline-flex items-center rounded-full px-3 py-1 text-xs font-semibold ${VERDICT_STYLES[result.verdict].className}`}
            >
              {VERDICT_STYLES[result.verdict].label}
            </span>
            <span className="text-xs text-muted">Demo assessment</span>
          </div>
          <dl className="mt-3 grid grid-cols-2 gap-3">
            <div>
              <dt className="text-[11px] text-muted">Safe to spend before</dt>
              <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
                {formatRm(result.safeBefore)}
              </dd>
            </div>
            <div>
              <dt className="text-[11px] text-muted">Safe to spend after</dt>
              <dd className="mt-0.5 text-sm font-semibold tabular-nums text-navy">
                {formatRm(result.safeAfter)}
              </dd>
            </div>
          </dl>
          <p className="mt-3 text-sm leading-5 text-[#425466]">
            {result.explanation}
          </p>
          <p className="mt-2 text-sm leading-5 text-[#425466]">
            {result.suggestion}
          </p>
        </div>
      )}
    </section>
  );
}
