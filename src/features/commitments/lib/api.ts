"use client";

// Backend integration for commitments. Calls the real Spring Boot API on
// :8080 (same endpoints the earlier phases verified); falls back to the
// existing mock data when the backend is unreachable, with the source
// labelled so the UI never claims a live connection it does not have.
//
// X-User-Id is resolved at REQUEST time from the shared user context
// (demo default; simulator user while Simulator Mode is active).

import { currentUserId } from "@/lib/user-context";

const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL ??
  "http://localhost:8080/api";

export interface BackendDetection {
  id: number;
  merchant: string;
  category: string;
  estimatedAmount: number;
  estimatedFrequency: string;
  lastDetectedPaymentDate: string | null;
  nextEstimatedPaymentDate: string | null;
  bankName: string;
  confidence: number;
  supportingTransactionIds: number[];
  explanation: string;
  status: string;
}

export interface BackendCommitment {
  id: number;
  detectionId: number;
  merchant: string;
  bankName: string;
  amount: number;
  frequency: string;
  nextDueDate: string;
}

export type CommitmentsSource = "live" | "mock";

interface FetchResult {
  detections: BackendDetection[];
  commitments: BackendCommitment[];
  source: CommitmentsSource;
  error: string | null;
}

async function apiFetch<T>(path: string): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, {
    headers: { "X-User-Id": currentUserId() },
    signal: AbortSignal.timeout(8000),
  });
  if (!response.ok) {
    throw new Error(`API ${path} returned ${response.status}`);
  }
  return response.json() as Promise<T>;
}

export async function fetchCommitments(): Promise<FetchResult> {
  try {
    const [detections, commitments] = await Promise.all([
      apiFetch<BackendDetection[]>("/commitment-detections/pending"),
      apiFetch<BackendCommitment[]>("/commitments"),
    ]);
    return { detections, commitments, source: "live", error: null };
  } catch (err) {
    return {
      detections: [],
      commitments: [],
      source: "mock",
      error: err instanceof Error ? err.message : "Backend unreachable",
    };
  }
}

export async function runDetection(): Promise<
  { ok: true; created: number } | { ok: false; error: string }
> {
  try {
    const result = await apiFetch<{
      candidatesAnalysed: number;
      newDetections: number;
    }>("/commitment-detections/run");
    return { ok: true, created: result.newDetections };
  } catch (err) {
    return {
      ok: false,
      error: err instanceof Error ? err.message : "Detection failed",
    };
  }
}

export async function confirmDetection(
  detectionId: number
): Promise<BackendCommitment> {
  const response = await fetch(
    `${API_BASE}/commitments/${detectionId}/confirm`,
    {
      method: "POST",
      headers: { "X-User-Id": currentUserId() },
      signal: AbortSignal.timeout(8000),
    }
  );
  if (!response.ok) {
    throw new Error(`Confirm returned ${response.status}`);
  }
  return response.json() as Promise<BackendCommitment>;
}

export async function dismissDetection(detectionId: number): Promise<void> {
  const response = await fetch(
    `${API_BASE}/commitments/${detectionId}/dismiss`,
    {
      method: "POST",
      headers: { "X-User-Id": currentUserId() },
      signal: AbortSignal.timeout(8000),
    }
  );
  if (!response.ok) {
    throw new Error(`Dismiss returned ${response.status}`);
  }
}
