import type {
  IssueAssistClassification,
  IssueAssistOutcome,
  IssueAssistSummaryComplexReason,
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

export const TIMELINE_LABELS: ReadonlyMap<string, string> = new Map([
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

export const BEFORE_ISSUE_ASSIST = 'Recorded before Issue Assist';

export function percentage(value: number | null) {
  return value === null ? '—' : `${Math.round(value * 100)}%`;
}
