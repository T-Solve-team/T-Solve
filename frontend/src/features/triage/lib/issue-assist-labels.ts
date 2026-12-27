import type {
  IssueAssistClassification,
  IssueAssistOutcome,
  IssueAssistSummaryComplexReason,
  IssueAssistTimelineEntry,
  IssueAssistWrongMarkReason,
} from '@/shared/api';

export const CLASSIFICATION_LABELS: Record<IssueAssistClassification, string> = {
  SIMPLE: 'Simple',
  COMPLEX: 'Complex',
};

export const OUTCOME_LABELS: Record<IssueAssistOutcome, string> = {
  WAITING_FOR_REPORTER: 'Waiting for reporter',
  SOLVED_AUTOMATICALLY: 'Solved',
  CLOSED_NO_RESPONSE: 'Closed, no response',
  HANDED_TO_PERSON: 'Handed to a Resolver',
  REOPENED: 'Reopened',
  NO_SUGGESTION: 'No suggestion',
};

export const COMPLEX_REASON_LABELS: Record<NonNullable<IssueAssistSummaryComplexReason>, string> = {
  ASSIST_OFF: 'Issue Assist is off for this Project',
  ASKED_BEFORE: 'The reporter already asked T-Solve',
  BELOW_THRESHOLD: 'Below the confidence threshold',
  RESTRICTED_SOURCE: 'A source is restricted',
  POSSIBLE_DUPLICATE: 'A possible duplicate was found',
};

export const WRONG_MARK_LABELS: Record<IssueAssistWrongMarkReason, string> = {
  NOT_RELEVANT: 'Not relevant',
  OUTDATED: 'Outdated',
  INCORRECT: 'Incorrect',
  OTHER: 'Other',
};

const TIMELINE_LABELS: ReadonlyMap<string, string> = new Map([
  ['COMMENTED', 'Suggestion posted'],
  ['ANSWERED', 'Reporter answered'],
  ['CLOSED', 'Issue closed'],
  ['CLOSED_NO_RESPONSE', 'Closed, no response'],
  ['REMINDED', 'Reporter reminded'],
  ['AUTO_ASSIGNED', 'Auto-assigned by similar tickets'],
  ['HANDED_OVER', 'Handed to a Resolver'],
  ['REASSIGNED', 'Reassigned'],
  ['COUNTDOWN_STOPPED', 'Countdown stopped'],
  ['DUPLICATE_LINKED', 'Duplicate linked'],
  ['DUPLICATE_DISMISSED', 'Duplicate dismissed'],
  ['ACTION_FAILED', 'Action failed'],
  ['REOPENED', 'Reopened'],
]);

/** The way in an AUTO_ASSIGNED reason such as `LEAST_WORK:5:SLA`; older events hold a score there. */
const AUTO_ASSIGN_LABELS: ReadonlyMap<string, string> = new Map([
  ['SIMILAR_TICKETS', 'Auto-assigned: solved similar tickets'],
  ['LEAST_WORK', 'Auto-assigned: least work'],
]);

/** What a timeline entry says; the reason is null when the label already says it. */
export function timelineText(entry: IssueAssistTimelineEntry) {
  const { type, reason } = entry;
  const autoAssigned =
    type === 'AUTO_ASSIGNED' && AUTO_ASSIGN_LABELS.get(reason?.split(':')[0] ?? '');
  if (autoAssigned) return { label: autoAssigned, reason: null };

  let label = TIMELINE_LABELS.get(type) ?? type;
  if (type === 'REASSIGNED') {
    const previous = entry.previousResolverName?.trim();
    const next = entry.resolverName?.trim();
    if (previous) label += ` from ${previous}`;
    if (next) label += ` to ${next}`;
  }
  return { label, reason };
}

export const BEFORE_ISSUE_ASSIST = 'Recorded before Issue Assist';

export function percentage(value: number | null) {
  return value === null ? '—' : `${Math.round(value * 100)}%`;
}
