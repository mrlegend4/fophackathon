"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import {
  calendarDaysUntil,
  CATEGORIES,
  deriveCommitmentMetrics,
  type Commitment,
  type CommitmentCategory,
} from "../data/mock-commitments";
import {
  useCommitments,
  mapFrequency,
  bankOf,
  type DetectionView,
} from "../lib/use-commitments";
import { AppHeader, BottomNav } from "@/components/app-shell";
import { CommitmentSummary } from "./commitment-summary";
import {
  CommitmentList,
  CategoryFilter,
  EmptyCommitments,
} from "./commitment-list";
import { RepaymentSchedule } from "./repayment-schedule";
import { CommitmentDetailModal } from "./commitment-detail-modal";
import { IncomeSection } from "@/features/income/components/income-section";
import { SparklesIcon } from "@/components/icons";

type Tab = "pending" | "active" | "dismissed";

const TABS: { id: Tab; label: string }[] = [
  { id: "pending", label: "Pending" },
  { id: "active", label: "Active" },
  { id: "dismissed", label: "Dismissed" },
];

// Primary page views: recurring expenses (default — obligations users
// must manage) and income sources. Same manual tab pattern as Money.
type PageTab = "expenses" | "income";

const PAGE_TABS: { id: PageTab; label: string }[] = [
  { id: "expenses", label: "Expenses" },
  { id: "income", label: "Income" },
];

// A detection as the UI renders it, unified across backend and mock.
export function Commitments() {
  // Shared commitment state: confirmed commitments, pending detections
  // and dismissals live in one store so Today and Check see the same
  // records. Backend failures surface here as an honest error with Retry
  // — mock commitments are never substituted.
  const {
    commitments,
    detections,
    dismissed,
    loadState,
    error: loadError,
    confirm,
    dismiss,
    reload,
  } = useCommitments();
  const [tab, setTab] = useState<Tab>("pending");
  // Expenses is the default view; the redirected /income deep link
  // (?tab=income) preselects Income after mount. The URL is read in an
  // effect, never during the first client render: SSR prerender always
  // renders the Expenses default, so the server and client trees match
  // (no hydration mismatch), then the deep link switches the tab.
  const [pageTab, setPageTab] = useState<PageTab>("expenses");
  const [category, setCategory] = useState<"All" | CommitmentCategory>("All");
  const [selected, setSelected] = useState<Commitment | null>(null);
  const [scheduleExpanded, setScheduleExpanded] = useState(false);
  const [actionPending, setActionPending] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  // Success feedback for confirm/dismiss, announced politely to screen
  // readers via the aria-live region rendered near the tab list. Notices
  // auto-clear after 3 seconds; the timer is ref-held so a newer notice
  // or unmount always cancels the previous one.
  const [actionNotice, setActionNotice] = useState<string | null>(null);
  const noticeTimer = useRef<ReturnType<typeof setTimeout> | null>(null);

  // The ?tab=income deep link (from the /income redirect) selects the
  // Income view after mount — reading it post-mount keeps the first
  // client render identical to the server prerender. The mount flag
  // uses requestAnimationFrame (an external system subscription), so
  // the update is not a synchronous setState-in-effect.
  const [mounted, setMounted] = useState(false);
  useEffect(() => {
    const raf = requestAnimationFrame(() => setMounted(true));
    return () => cancelAnimationFrame(raf);
  }, []);
  const deepLinkedIncome =
    mounted && new URLSearchParams(window.location.search).get("tab") === "income";
  const [lastDeepLink, setLastDeepLink] = useState(deepLinkedIncome);
  if (lastDeepLink !== deepLinkedIncome) {
    setLastDeepLink(deepLinkedIncome);
    if (deepLinkedIncome) setPageTab("income");
  }

  // Clear any pending notice timer (and the notice) when unmounting.
  useEffect(() => {
    return () => {
      if (noticeTimer.current !== null) {
        clearTimeout(noticeTimer.current);
        noticeTimer.current = null;
      }
    };
  }, []);

  // Shows a notice and schedules its 3-second auto-clear. A new notice
  // always replaces the previous one, cancelling the old timer so no
  // stale timeout can clear a newer message.
  const showNotice = (message: string) => {
    if (noticeTimer.current !== null) {
      clearTimeout(noticeTimer.current);
    }
    setActionNotice(message);
    noticeTimer.current = setTimeout(() => {
      noticeTimer.current = null;
      setActionNotice(null);
    }, 3000);
  };

  // Called when a new Confirm/Dismiss action starts: immediately drop the
  // current notice (and its timer) so the action's own outcome replaces it.
  const clearNotice = () => {
    if (noticeTimer.current !== null) {
      clearTimeout(noticeTimer.current);
      noticeTimer.current = null;
    }
    setActionNotice(null);
  };

  // `new Date()` must not run during prerender; month boundaries are
  // resolved after mount.
  const [today, setToday] = useState<Date | null>(null);

  useEffect(() => {
    const timer = setTimeout(() => setToday(new Date()), 0);
    return () => clearTimeout(timer);
  }, []);

  // Display view: due-day counts derived from the backend's ISO
  // nextDueDate at render time (calendar semantics), falling back to the
  // stored count only for mock fixtures without a schedule. This is what
  // every child (summary metrics, list, schedule, detail modal) receives,
  // so nothing shows a stale load-time snapshot. Negative values clamp
  // to 0 (already due) for urgency display; the backend's engine blocks
  // genuinely overdue commitments from calculating at all.
  const viewCommitments = useMemo(
    () =>
      today === null
        ? commitments
        : commitments.map((c) =>
            c.nextDueDate !== null
              ? {
                  ...c,
                  dueInDays: Math.max(
                    0,
                    calendarDaysUntil(c.nextDueDate, today)
                  ),
                }
              : c
          ),
    [commitments, today]
  );

  const metrics = useMemo(
    () =>
      today
        ? deriveCommitmentMetrics(
            viewCommitments,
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
            activeCount: viewCommitments.length,
            upcomingThisMonth: 0,
            detectedCount: detections.length,
          },
    [viewCommitments, detections, today]
  );

  const filtered = useMemo(
    () =>
      category === "All"
        ? viewCommitments
        : viewCommitments.filter((c) => c.category === category),
    [viewCommitments, category]
  );

  const handleConfirm = async (detection: DetectionView) => {
    if (detection.backendId === null) return;
    setActionPending(detection.key);
    setActionError(null);
    clearNotice();
    try {
      // The shared store moves the record from pending to confirmed only
      // after the API succeeds; every subscribed screen updates with it.
      await confirm(detection);
      // Success only: switch to the tab that now contains the confirmed
      // record and announce it. On failure nothing here runs.
      setTab("active");
      showNotice(
        `${detection.merchant} confirmed. It now appears in your active commitments.`
      );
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
    clearNotice();
    try {
      // The shared store moves the record from pending to dismissed only
      // after the API succeeds.
      await dismiss(detection);
      showNotice(
        `${detection.merchant} dismissed. It will not be re-detected.`
      );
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
      <AppHeader />

      <main className="mx-auto max-w-5xl px-4 py-6 sm:px-8 sm:py-8">
        <h1 className="text-xl font-bold tracking-tight text-navy sm:text-2xl">
          Commitments
        </h1>
        <p className="mt-1 text-sm text-muted">
          Track all your financial obligations.
        </p>

        {/* Primary tabs: Expenses (default) | Income — the former
          standalone Income page lives in the Income tab. */}
        <div
          role="tablist"
          aria-label="Commitments views"
          className="mt-5 grid grid-cols-2 rounded-lg border border-line bg-white p-1"
        >
          {PAGE_TABS.map(({ id, label }) => {
          const isActive = pageTab === id;
          return (
            <button
              key={id}
              type="button"
              role="tab"
              id={`commitments-view-tab-${id}`}
              aria-selected={isActive}
              aria-controls={`commitments-view-panel-${id}`}
              onClick={() => setPageTab(id)}
              className={`inline-flex min-h-[36px] items-center justify-center rounded-md text-sm font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo ${
                isActive
                  ? "border border-indigo bg-indigo/10 text-indigo-pressed"
                  : "border border-transparent text-muted hover:bg-faint hover:text-navy"
              }`}
            >
              {label}
            </button>
          );
          })}
        </div>

        {pageTab === "expenses" ? (
          <section
          role="tabpanel"
          id="commitments-view-panel-expenses"
          aria-labelledby="commitments-view-tab-expenses"
          aria-label="Expenses"
          className="mt-6 flex flex-col gap-4"
          >
          <div>
            <h2
              id="expenses-heading"
              className="text-lg font-bold tracking-tight text-navy"
            >
              Expenses
            </h2>
            <p className="mt-0.5 text-sm text-muted">
              Manage your recurring payment commitments.
            </p>
          </div>

          {/* Monthly confirmed expense summary: obligations first. */}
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
                      ? "border border-indigo bg-indigo/10 text-indigo-pressed"
                      : "border border-transparent text-muted hover:bg-faint hover:text-navy"
                  }`}
                >
                  {label}
                  <span
                    className={`text-xs tabular-nums ${
                      isActive ? "text-indigo-pressed/70" : "text-muted"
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

          {/* Backend-unreachable state: an honest error and a Retry
              action — never silently-substituted demo commitments. */}
          {loadState === "error" && (
            <div
              role="alert"
              className="flex flex-col gap-3 rounded-lg border border-[#CD3D64]/30 bg-[#CD3D64]/5 px-4 py-3.5 sm:flex-row sm:items-center sm:justify-between"
            >
              <div>
                <p className="text-sm font-semibold text-[#CD3D64]">
                  Could not load your commitments
                </p>
                <p className="mt-0.5 text-xs text-[#425466]">
                  {loadError ?? "The CommitWise backend is unreachable."}
                </p>
              </div>
              <button
                type="button"
                onClick={() => void reload()}
                className="inline-flex min-h-[34px] shrink-0 items-center rounded-md border border-line-strong bg-white px-3.5 text-xs font-semibold text-navy transition-colors hover:border-indigo hover:text-indigo focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo"
              >
                Try again
              </button>
            </div>
          )}

          {/* Polite success announcement for confirm/dismiss; visible to
              sighted users as a quiet confirmation strip and to screen
              readers via aria-live. Never shown when the API call failed. */}
          <div aria-live="polite" role="status">
            {actionNotice && (
              <p className="rounded-lg border border-[#0E9F6E]/30 bg-[#0E9F6E]/5 px-4 py-3 text-sm text-[#0B7A57]">
                {actionNotice}
              </p>
            )}
          </div>

          {tab === "pending" && (
            <section
              role="tabpanel"
              id="commitments-panel-pending"
              aria-labelledby="commitments-tab-pending"
              className="rounded-xl border border-line bg-white"
            >
              <div className="border-b border-line px-4 py-4 sm:px-5">
                <h2 className="flex items-center gap-1.5 text-sm font-semibold text-navy">
                  <SparklesIcon
                    size={15}
                    className="text-indigo"
                  />
                  Pending Confirmation
                </h2>
                <p className="mt-0.5 text-xs text-muted">
                  AI-detected recurring payments from your transaction
                  history. Confirm to add them to your active commitments.
                </p>
              </div>

              {loadState === "loading" ? (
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
                    {loadState === "error"
                      ? "Your pending detections could not be loaded. Use Try again above."
                      : "New recurring payments appear here for review after the next detection run."}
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
            commitments={viewCommitments}
            expanded={scheduleExpanded}
            onToggleExpanded={() => setScheduleExpanded((v) => !v)}
          />
          </section>
        ) : (
          <div
            role="tabpanel"
            id="commitments-view-panel-income"
            aria-labelledby="commitments-view-tab-income"
            aria-label="Income"
            className="mt-6"
          >
            <IncomeSection />
          </div>
        )}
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

