import { APP_TIME_ZONE } from '@/shared/lib';

/**
 * Actions of the action filter: the Console's own actions (AC-010.1) and the `workspace.sh` commands the ops script
 * records as given (AC-010.11, platform AC-013.30). An unknown recorded action is shown as stored.
 */
export const ACTION_LABELS: Record<string, string> = {
  SIGNUP_APPROVED: 'Sign-up approved',
  SIGNUP_APPROVE_FAILED: 'Approval failed',
  SIGNUP_REJECTED: 'Sign-up rejected',
  WORKSPACE_SUSPENDED: 'Workspace suspended',
  WORKSPACE_REACTIVATED: 'Workspace reactivated',
  INVITATION_RESENT: 'Invitation resent',
  create: 'Script: create',
  suspend: 'Script: suspend',
  reactivate: 'Script: reactivate',
  'resend-invitation': 'Script: resend invitation',
  restore: 'Script: restore',
};

/** The preset reasons of AC-008.1, in the order the spec gives them. */
export const REASONS = [
  { value: 'LOAD', label: 'Load affecting other Workspaces' },
  { value: 'SECURITY', label: 'Security incident' },
  { value: 'COMPANY_REQUEST', label: 'Requested by the company' },
  { value: 'TERMS', label: 'Terms violation' },
  { value: 'OTHER', label: 'Other' },
];

export function reasonLabel(code: string): string {
  return REASONS.find(({ value }) => value === code)?.label ?? code;
}

const LABELS = new Map(Object.entries(ACTION_LABELS));

export function actionLabel(action: string): string {
  return LABELS.get(action) ?? action;
}

export function isKnownAction(value: string | null): value is string {
  return value !== null && LABELS.has(value);
}

/** Today in Vietnam as YYYY-MM-DD (`en-CA` formats dates that way). */
export function vietnamToday(now = new Date()): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: APP_TIME_ZONE,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(now);
}

function calendarDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(`${value}T00:00:00Z`);
  return Number.isFinite(date.getTime()) && date.toISOString().slice(0, 10) === value;
}

const DAY_MS = 24 * 60 * 60 * 1000;

export type AuditRange = { valid: boolean; from?: string; to?: string };

/**
 * Calendar days of the URL (`from`, `to`, both included) → the API's instants: `from` the first included, `to` the
 * first excluded (start of the next Vietnam day). Vietnam is fixed UTC+07:00. A half, reversed, future or broken
 * range is invalid (AC-010.7, MSG39).
 */
export function auditRange(
  from: string | null,
  to: string | null,
  today = vietnamToday(),
): AuditRange {
  if (from === null && to === null) return { valid: true };
  if (!from || !to || !calendarDate(from) || !calendarDate(to) || from > to || to > today) {
    return { valid: false };
  }
  const start = Date.parse(`${from}T00:00:00+07:00`);
  const end = Date.parse(`${to}T00:00:00+07:00`) + DAY_MS;
  return { valid: true, from: new Date(start).toISOString(), to: new Date(end).toISOString() };
}
