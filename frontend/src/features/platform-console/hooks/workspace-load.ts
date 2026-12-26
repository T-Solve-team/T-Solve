import type { WorkspaceFlagReason, WorkspaceLoadRow } from '@/shared/api';

/** Shown in a load cell with no figure (AC-007.8) and in the Failing count without Prometheus (AC-006.2). */
export const NO_FIGURE = '—';

/** The filter groups of the Workspaces table (AC-007.6): several values each, kept in the URL by these names. */
export const STATUS_OPTIONS = [
  { value: 'ACTIVE', label: 'Active' },
  { value: 'SUSPENDED', label: 'Suspended' },
] as const;

export const HEALTH_OPTIONS = [
  { value: 'FAILING', label: 'Failing' },
  { value: 'HEAVY', label: 'Heavy' },
  { value: 'UNKNOWN', label: 'Unknown' },
  { value: 'JIRA_NOT_CONNECTED', label: 'Jira not connected' },
  { value: 'NONE', label: 'No problem' },
] as const;

/** The values of `options` found in `values`, in the options' order; unknown values are dropped. */
export function pickValues<T extends string>(
  values: readonly string[],
  options: readonly { value: T }[],
): T[] {
  return options.map((option) => option.value).filter((value) => values.includes(value));
}

/** A share 0–1 as "8.2 %". */
export function percent(share: number): string {
  return `${Number((share * 100).toFixed(1))} %`;
}

/** Requests per minute with at most one decimal: a mean of 5 minutes is rarely a whole number. */
export function perMinute(requests: number): string {
  return String(Number(requests.toFixed(1)));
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

/** The setup steps in the order they are done, with the words of AC-007.13. */
export const SETUP_STAGES: Record<NonNullable<WorkspaceLoadRow['setupStage']>, string> = {
  APPROVED: 'Approved',
  ADMIN_SIGNED_IN: 'Admin signed in',
  JIRA_CONNECTED: 'Jira connected',
  SET_UP: 'Set up',
};

const DAY_MS = 24 * 60 * 60 * 1000;

/** "Approved · 2 days" (whole days from the creation to `now`), "Set up" alone, "Unknown" (AC-007.13, AC-007.14). */
export function setupText(
  { setupStage, createdAt }: Pick<WorkspaceLoadRow, 'setupStage' | 'createdAt'>,
  now: string,
): string {
  if (setupStage === null) return 'Unknown';
  const label = SETUP_STAGES[setupStage];
  if (setupStage === 'SET_UP' || createdAt === null) return label;
  const days = Math.max(0, Math.floor((Date.parse(now) - Date.parse(createdAt)) / DAY_MS));
  return `${label} · ${days} ${days === 1 ? 'day' : 'days'}`;
}

/** Successful AI calls, with the failed ones only when there are any: "120, 3 failed". */
export function aiCalls({
  aiCallsToday,
  aiCallsFailedToday,
}: Pick<WorkspaceLoadRow, 'aiCallsToday' | 'aiCallsFailedToday'>): string {
  return figure(aiCallsToday, (done) =>
    aiCallsFailedToday ? `${done}, ${aiCallsFailedToday} failed` : String(done),
  );
}

/** One reason of a flag with its value and limit (AC-007.4), e.g. "Error rate 8.2 % (limit 5 %)". */
export function reasonText({ code, value: v, limit: l }: WorkspaceFlagReason): string {
  switch (code) {
    case 'ERROR_RATE':
      return `Error rate ${percent(v)} (limit ${percent(l)})`;
    case 'JOB_FAILED':
      return `${v} job(s) failed in 24 hours`;
    case 'SYNC_FAILED':
      return 'Last tracker sync failed';
    case 'SYNC_STALE':
      return `Last tracker sync ${v} hours ago (limit ${l} hours)`;
    case 'REQUESTS_PER_MINUTE':
      return `${perMinute(v)} requests per minute (limit ${l})`;
    case 'JOBS_WAITING':
      return `${v} jobs waiting (limit ${l})`;
    case 'LOAD_UNAVAILABLE':
      return 'Load figures are unavailable';
    case 'FIGURES_MISSING':
      return 'Some figures of this company are missing';
    case 'JIRA_NOT_CONNECTED':
      return 'This company has not connected Jira';
  }
}
