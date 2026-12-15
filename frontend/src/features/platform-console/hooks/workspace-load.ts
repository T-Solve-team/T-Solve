import type { WorkspaceFlagReason } from '@/shared/api';

/** Shown in a load cell with no figure (AC-007.8) and in the Failing count without Prometheus (AC-006.2). */
export const NO_FIGURE = '—';

/** Filters of the Workspaces table (AC-007.6), as the API takes them. */
export const LOAD_FILTERS = [
  { value: 'ALL', label: 'All' },
  { value: 'PROBLEM', label: 'Has a problem' },
  { value: 'ACTIVE', label: 'Active' },
  { value: 'SUSPENDED', label: 'Suspended' },
] as const;

export type LoadFilter = (typeof LOAD_FILTERS)[number]['value'];

export function loadFilter(value: string | null): LoadFilter {
  return LOAD_FILTERS.find((filter) => filter.value === value)?.value ?? 'ALL';
}

/** A share 0–1 as "8.2 %". */
export function percent(share: number): string {
  return `${Number((share * 100).toFixed(1))} %`;
}

const UNITS = ['B', 'KB', 'MB', 'GB', 'TB'];

/** Bytes as "1.5 GB" (1024 steps, one decimal). */
export function storage(bytes: number): string {
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < UNITS.length - 1) {
    value /= 1024;
    unit += 1;
  }
  return `${Number(value.toFixed(1))} ${UNITS[unit]}`;
}

/** A load figure, or "—" when there is none. */
export function figure<T>(value: T | null, format: (value: T) => string = String): string {
  return value === null ? NO_FIGURE : format(value);
}

/** One reason of a flag with its value and limit (AC-007.4), e.g. "Error rate 8.2 % (limit 5 %)". */
export function reasonText({ code, value: v, limit: l }: WorkspaceFlagReason): string {
  switch (code) {
    case 'ERROR_RATE':
      return `Error rate ${percent(v)} (limit ${percent(l)})`;
    case 'JOB_FAILED':
      return `${v} job(s) failed in 24 hours`;
    case 'SYNC_FAILED':
      return 'Last Jira sync failed';
    case 'SYNC_STALE':
      return `Last Jira sync ${v} hours ago (limit ${l} hours)`;
    case 'REQUESTS_PER_MINUTE':
      return `${v} requests per minute (limit ${l})`;
    case 'JOBS_WAITING':
      return `${v} jobs waiting (limit ${l})`;
  }
}
