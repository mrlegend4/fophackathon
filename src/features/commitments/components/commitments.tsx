"use client";

import { useEffect, useMemo, useState } from "react";
import type {
  Commitment,
  CommitmentCategory,
} from "../data/mock-commitments";
import {
  CATEGORIES,
  INITIAL_COMMITMENTS,
  deriveCommitmentMetrics,
} from "../data/mock-commitments";
import {
  fetchCommitments,
  confirmDetection,
  dismissDetection,
  type BackendDetection,
  type CommitmentsSource,
} from "../lib/api";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { CommitmentSummary } from "./commitment-summary";
import {
  CommitmentList,
  CategoryFilter,
  EmptyCommitments,
} from "./commitment-list";
import { RepaymentSchedule } from "./repayment-schedule";
import { CommitmentDetailModal } from "./commitment-detail-modal";
import { Sparkles } from "lucide-react";

type Tab = "pending" | "active" | "dismissed";

const TABS: { id: Tab; label: string }[] = [
  { id: "pending", label: "Pending" },
  { id: "active", label: "Active" },
  { id: "dismissed", label: "Dismissed" },
];

// A detection as the UI renders it, unified across backend and mock.
interface DetectionView {
  key: string;
  backendId: number | null;
  merchant: string;
  amount: number;
  frequency: string;
  category: string;
  bank: string;
  confidence: number;
  explanation: string;
  evidenceIds: number[];
}

function backendToView(d: BackendDetection): DetectionView {
  return {
    key: `be-${d.id}`,
    backendId: d.id,
    merchant: d.merchant,
    amount: d.estimatedAmount,
    frequency: d.estimatedFrequency,
    category: d.category,
    bank: d.bankName,
    confidence: d.confidence,
    explanation: d.explanation,
    evidenceIds: d.supportingTransactionIds,
  };
}

export function Commitments() {
  const [source, setSource] = useState<CommitmentsSource>("mock");
  const [loading, setLoading] = useState(true);
  const [detections, setDetections] = useState<DetectionView[]>([]);
  const [dismissed, setDismissed] = useState<DetectionView[]>([]);
  const [commitments, setCommitments] = useState<Commitment[]>(
    INITIAL_COMMITMENTS
  );
  const [tab, setTab] = useState<Tab>("pending");
  const [category, setCategory] = useState<"All" | CommitmentCategory>("All");
  const [selected, setSelected] = useState<Commitment | null>(null);
  const [scheduleExpanded, setScheduleExpanded] = useState(false);
  const [actionPending, setActionPending] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  // `new Date()` must not run during prerender; month boundaries are
  // resolved after mount.
  const [today, setToday] = useState<Date | null>(null);

  useEffect(() => {
    const timer = setTimeout(() => setToday(new Date()), 0);
    return () => clearTimeout(timer);
  }, []);

  // Load from the real backend first; when unreachable, keep the existing
  // mock commitments with an honest source note. All setState calls run in
  // the promise continuation, never synchronously in the effect body.
  useEffect(() => {
    let cancelled = false;
    fetchCommitments().then((result) => {
      if (cancelled) return;
      setSource(result.source);
      if (result.source === "live") {
        setDetections(result.detections.map(backendToView));
        setCommitments(
          result.commitments.map((c) => ({
            id: `be-${c.id}`,
            name: c.merchant,
            category: categoryForMerchant(c.merchant),
            amount: c.amount,
            frequency: mapFrequency(c.frequency),
            bank: bankOf(c.bankName),
            dueInDays: dueInDaysFrom(c.nextDueDate),
            origin: "detected" as const,
          }))
        );
      }
      setLoading(false);
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const metrics = useMemo(
    () =>
      today
        ? deriveCommitmentMetrics(
            commitments,
            // The metric function only reads detected.length; the views are
            // adapted to its DetectedPayment shape.
            detections.map((d) => ({
              id: d.key,
              merchant: d.merchant,
              amount: d.amount,
              frequency: mapFrequency(d.frequency),
              confidence: d.confidence,
              bank: bankOf(d.bank),
            })),
            today
          )
        : {
            monthlyTotal: 0,
            activeCount: commitments.length,
            upcomingThisMonth: 0,
            detectedCount: detections.length,
          },
    [commitments, detections, today]
  );

  const filtered = useMemo(
    () =>
      category === "All"
        ? commitments
        : commitments.filter((c) => c.category === category),
    [commitments, category]
  );

  const handleConfirm = async (detection: DetectionView) => {
    if (detection.backendId === null) return;
    setActionPending(detection.key);
    setActionError(null);
    try {
      const created = await confirmDetection(detection.backendId);
      setDetections((prev) => prev.filter((d) => d.key !== detection.key));
      setCommitments((prev) => [
        ...prev,
        {
          id: `be-${created.id}`,
          name: created.merchant,
          category: categoryForMerchant(created.merchant),
          amount: created.amount,
          frequency: mapFrequency(created.frequency),
          bank: bankOf(created.bankName),
          dueInDays: dueInDaysFrom(created.nextDueDate),
          origin: "detected",
        },
      ]);
    } catch (err) {
      setActionError(
        err instanceof Error ? err.message : "Confirm failed. Try again."
      );
    } finally {
      setActionPending(null);
    }
  };

  const handleDismiss = async (detection: DetectionView) => {
    if (detection.backendId === null) return;
    setActionPending(detection.key);
    setActionError(null);
    try {
      await dismissDetection(detection.backendId);
      setDetections((prev) => prev.filter((d) => d.key !== detection.key));
      setDismissed((prev) => [...prev, detection]);
    } catch (err) {
      setActionError(
        err instanceof Error ? err.message : "Dismiss failed. Try again."
      );
    } finally {
      setActionPending(null);
    }
  };

  return (
    <div className="min-h-dvh bg-canvas pb-24 md:pb-8">
      <AppHeader onNotifications={() => {}} />

      <main className="mx-auto max-w-5xl px-4 py-6 sm:px-8 sm:py-8">
        <h1 className="text-xl font-bold tracking-tight text-navy sm:text-2xl">
          Commitments
        </h1>
        <p className="mt-1 text-sm text-muted">
          Track all your financial obligations.
        </p>

        <div className="mt-6 flex flex-col gap-4">
          <CommitmentSummary
            monthlyTotal={metrics.monthlyTotal}
            activeCount={metrics.activeCount}
            upcomingThisMonth={metrics.upcomingThisMonth}
            detectedCount={detections.length}
          />

          {/* Three states: pending first, then active, then dismissed. */}
          <div
            role="tablist"
            aria-label="Commitment states"
            className="grid grid-cols-3 rounded-lg border border-line bg-white p-1"
          >
            {TABS.map(({ id, label }) => {
              const isActive = tab === id;
              const count =
                id === "pending"
                  ? detections.length
                  : id === "active"
                    ? commitments.length
                    : dismissed.length;
              return (
                <button
                  key={id}
                  type="button"
                  role="tab"
                  id={`commitments-tab-${id}`}
                  aria-selected={isActive}
                  aria-controls={`commitments-panel-${id}`}
                  onClick={() => setTab(id)}
                  className={`inline-flex min-h-[36px] items-center justify-center gap-1.5 rounded-md text-sm font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo ${
                    isActive
                      ? "bg-indigo text-white"
                      : "text-muted hover:bg-faint hover:text-navy"
                  }`}
                >
                  {label}
                  <span
                    className={`text-xs tabular-nums ${
                      isActive ? "text-white/80" : "text-muted"
                    }`}
                  >
                    {count}
                  </span>
                </button>
              );
            })}
          </div>

          {actionError && (
            <p
              role="alert"
              className="rounded-lg border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3 text-sm text-[#CD3D64]"
            >
              {actionError}
            </p>
          )}

          {tab === "pending" && (
            <section
              role="tabpanel"
              id="commitments-panel-pending"
              aria-labelledby="commitments-tab-pending"
              className="rounded-xl border border-line bg-white"
            >
              <div className="border-b border-line px-4 py-4 sm:px-5">
                <h2 className="flex items-center gap-1.5 text-sm font-semibold text-navy">
                  <Sparkles
                    size={15}
                    strokeWidth={1.8}
                    className="text-indigo"
                  />
                  Pending Confirmation
                </h2>
                <p className="mt-0.5 text-xs text-muted">
                  AI-detected recurring payments from your transaction
                  history. Confirm to add them to your active commitments.
                </p>
              </div>

              {loading ? (
                <p className="px-4 py-8 text-center text-sm text-muted">
                  Loading detections from the CommitWise backend...
                </p>
              ) : detections.length > 0 ? (
                <ul className="divide-y divide-line">
                  {detections.map((detection) => (
                    <DetectionRow
                      key={detection.key}
                      detection={detection}
                      pending={actionPending === detection.key}
                      onConfirm={handleConfirm}
                      onDismiss={handleDismiss}
                    />
                  ))}
                </ul>
              ) : (
                <div className="px-4 py-8 text-center sm:px-5">
                  <p className="text-sm font-medium text-navy">
                    No pending detections
                  </p>
                  <p className="mt-1 text-xs leading-5 text-muted">
                    {source === "live"
                      ? "New recurring payments appear here for review after the next detection run."
                      : "Start the CommitWise backend and run detection to see AI-detected commitments here."}
                  </p>
                </div>
              )}
            </section>
          )}

          {tab === "active" && (
            <section
              role="tabpanel"
              id="commitments-panel-active"
              aria-labelledby="commitments-tab-active"
              className="rounded-xl border border-line bg-white"
            >
              <div className="border-b border-line px-4 py-4 sm:px-5">
                <h2 className="text-sm font-semibold text-navy">
                  Active Commitments
                </h2>
                <p className="mt-0.5 text-xs text-muted">
                  Confirmed commitments that reduce your Safe to Spend.
                </p>
              </div>
              <CategoryFilter
                categories={CATEGORIES}
                active={category}
                onChange={setCategory}
              />
              {filtered.length > 0 ? (
                <CommitmentList
                  commitments={filtered}
                  onSelect={setSelected}
                />
              ) : (
                <EmptyCommitments
                  activeCategory={category}
                  onClear={() => setCategory("All")}
                />
              )}
            </section>
          )}

          {tab === "dismissed" && (
            <section
              role="tabpanel"
              id="commitments-panel-dismissed"
              aria-labelledby="commitments-tab-dismissed"
              className="rounded-xl border border-line bg-white"
            >
              <div className="border-b border-line px-4 py-4 sm:px-5">
                <h2 className="text-sm font-semibold text-navy">Dismissed</h2>
                <p className="mt-0.5 text-xs text-muted">
                  Detections you dismissed. They are not counted as
                  commitments and will not be re-detected.
                </p>
              </div>
              {dismissed.length > 0 ? (
                <ul className="divide-y divide-line">
                  {dismissed.map((d) => (
                    <li
                      key={d.key}
                      className="flex items-center gap-3.5 px-4 py-3.5 opacity-75 sm:px-5"
                    >
                      <div className="min-w-0 flex-1">
                        <p className="truncate text-sm font-medium text-navy">
                          {d.merchant}
                        </p>
                        <p className="mt-0.5 text-xs text-muted">
                          {d.category} · {d.frequency} ·{" "}
                          {formatBank(d.bank)}
                        </p>
                      </div>
                      <p className="shrink-0 text-sm font-medium tabular-nums text-muted">
                        RM {d.amount.toFixed(2)}
                      </p>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="px-4 py-8 text-center text-sm text-muted sm:px-5">
                  Nothing dismissed in this session. Detections you dismiss
                  are listed here.
                </p>
              )}
            </section>
          )}

          <RepaymentSchedule
            commitments={commitments}
            expanded={scheduleExpanded}
            onToggleExpanded={() => setScheduleExpanded((v) => !v)}
          />
        </div>
      </main>

      <BottomNav active="commitments" />

      <CommitmentDetailModal
        commitment={selected}
        onClose={() => setSelected(null)}
      />
    </div>
  );
}

// One pending detection: all spec fields plus confirm/dismiss.
function DetectionRow({
  detection,
  pending,
  onConfirm,
  onDismiss,
}: {
  detection: DetectionView;
  pending: boolean;
  onConfirm: (d: DetectionView) => void;
  onDismiss: (d: DetectionView) => void;
}) {
  return (
    <li className="px-4 py-4 sm:px-5">
      <div className="flex items-center gap-3.5">
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-semibold text-navy">
            {detection.merchant}
          </p>
          <p className="mt-0.5 truncate text-xs text-muted">
            {detection.category} · {detection.frequency} ·{" "}
            {formatBank(detection.bank)}
          </p>
        </div>
        <div className="shrink-0 text-right">
          <p className="text-sm font-semibold tabular-nums text-navy">
            RM {detection.amount.toFixed(2)}
          </p>
          <p className="mt-0.5 text-xs text-muted">
            {detection.confidence}% confidence
          </p>
        </div>
      </div>

      {/* Detection evidence and explanation from the validated backend
          response. */}
      {detection.explanation && (
        <p className="mt-2 text-xs leading-5 text-[#425466]">
          {detection.explanation}
        </p>
      )}
      {detection.evidenceIds.length > 0 && (
        <p className="mt-1.5 text-xs text-muted">
          Based on {detection.evidenceIds.length} matching transactions
          {detection.evidenceIds.length <= 6 &&
            ` (IDs ${detection.evidenceIds.join(", ")})`}
          .
        </p>
      )}

      <div className="mt-3 flex items-center justify-end gap-2">
        <button
          type="button"
          disabled={pending}
          onClick={() => onConfirm(detection)}
          className="inline-flex min-h-[34px] items-center rounded-md border border-transparent bg-indigo px-3.5 text-xs font-semibold text-white transition-colors hover:bg-indigo-hover active:bg-indigo-pressed focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:bg-indigo/50"
        >
          Confirm
        </button>
        <button
          type="button"
          disabled={pending}
          onClick={() => onDismiss(detection)}
          className="inline-flex min-h-[34px] items-center rounded-md border border-indigo/40 bg-white px-3.5 text-xs font-semibold text-indigo-pressed transition-colors hover:bg-indigo/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo disabled:pointer-events-none disabled:opacity-50"
        >
          Dismiss
        </button>
      </div>
    </li>
  );
}

function formatBank(bank: string): string {
  const known: Record<string, string> = {
    Maybank: "Maybank",
    CIMB: "CIMB",
    GXBank: "GXBank",
  };
  return known[bank] ?? bank;
}

function mapFrequency(
  freq: string
): "Monthly" | "Weekly" | "Quarterly" | "Annual" {
  const map: Record<string, "Monthly" | "Weekly" | "Quarterly" | "Annual"> = {
    MONTHLY: "Monthly",
    WEEKLY: "Weekly",
    QUARTERLY: "Quarterly",
    YEARLY: "Annual",
  };
  return map[freq] ?? "Monthly";
}

function bankOf(bankName: string): "Maybank" | "CIMB" | "GXBank" {
  const lower = bankName.toLowerCase();
  if (lower.includes("cimb")) return "CIMB";
  if (lower.includes("gx")) return "GXBank";
  return "Maybank";
}

function dueInDaysFrom(iso: string): number {
  const due = new Date(iso);
  const now = new Date();
  return Math.max(
    0,
    Math.round((due.getTime() - now.getTime()) / (1000 * 60 * 60 * 24))
  );
}

function categoryForMerchant(merchant: string): CommitmentCategory {
  const known: Record<string, CommitmentCategory> = {
    Netflix: "Subscriptions",
    Spotify: "Subscriptions",
    "Gym Membership": "Subscriptions",
    "Mobile Plan": "Subscriptions",
    "TNB Electricity": "Utilities",
    SPayLater: "BNPL",
    "Car Loan Repayment": "Loans",
  };
  return known[merchant] ?? "Others";
}
