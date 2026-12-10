"use client";

export type DateRangeId = "7d" | "30d" | "3m" | "6m" | "1y" | "all";

// Re-export: the compact FilterSelect component renders the date-range
// control now; this module keeps the DateRangeId type at its original
// import path.
export { DateRangeSelect } from "./filter-select";
