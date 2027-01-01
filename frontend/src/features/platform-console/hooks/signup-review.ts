import type { ApiError, SignupAttempt, SignupReview } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';
import { isMsgCode, msg } from '@/shared/messages';

/** Step names of platform AC-013.32, by step number. */
export const STEP_NAMES = [
  'Checks',
  'Database',
  'Tables',
  'Workspace identity',
  'Catalog record',
  'Sign-in setup',
  'First Admin account',
  'Invitation email',
];

/** The step a failure names (AC-004.5, AC-004.12): a number, "timeout" or "unknown" as the backend sends it. */
export function failedStepName(step: string): string {
  return step === '0' ? 'checks before creation' : (STEP_NAMES[Number(step)] ?? step);
}

/** AC-004.6: the message of a refused field, by its code or else its sentence. */
export function refusalText(code: unknown, rule: string | number | null | undefined): string {
  return typeof code === 'string' && isMsgCode(code) ? msg(code) : String(rule ?? msg('MSG06'));
}

/** STORY-013: the sentence and next action of a failed attempt, by reason. */
const FAILURES = {
  DATABASE_CREATE: {
    sentence: 'The database could not be created.',
    next: 'Ask the operations team to check the database server, then approve again.',
  },
  DATABASE_WRITE: {
    sentence: 'The database could not be written.',
    next: 'Ask the operations team to check the database server, then approve again.',
  },
  KEYCLOAK_NO_ANSWER: {
    sentence: 'Keycloak did not answer.',
    next: 'Check that Keycloak is running, then approve again.',
  },
  TIMEOUT: { sentence: 'Creation did not finish in time.', next: 'Approve again.' },
  UNEXPECTED: {
    sentence: 'Unexpected error.',
    next: 'Approve again. If it fails again, send the reference id to the operations team.',
  },
};

/** What a failed attempt says and what to do next (AC-013.7, AC-013.8). */
export function failureOf(attempt: SignupAttempt): { sentence: string; next: string } {
  const failure =
    attempt.reasonCode === 'REFUSED'
      ? {
          sentence: refusalText(attempt.refusedCode, attempt.refusedRule),
          next: 'Reject the Sign-up with the reason.',
        }
      : FAILURES[attempt.reasonCode ?? 'UNEXPECTED'];
  return attempt.cleanupNeeded
    ? { sentence: failure.sentence, next: 'Ask the operations team to clean up.' }
    : failure;
}

/** Texts of the Sign-up review that the spec quotes (STORY-004, STORY-005). */
export const REVIEW_TEXTS = {
  notGoogle:
    "This company's email does not seem to run on Google Workspace; its people may not be able to sign in.",
  notGoogleReason:
    "T-Solve can only sign people in with Google Workspace for now, and your company's email does not run on Google. We will contact you when other sign-in options are available.",
  creationStuck: (time: string) => `Creation stuck since ${time}`,
  approvalFailed: (step: string) => `Last approval failed (${step})`,
  reasonTooLong: 'The reason must be at most 500 characters.',
  failed: (step: string) =>
    `The workspace could not be created (${step}). Nothing was kept. Try again.`,
  partsLeft: 'Some parts could not be removed.',
  cleanUp: (step: string) =>
    `The workspace could not be created (${step}). Some parts could not be removed. Ask the operations team to clean up.`,
  siteTaken: (name: string) =>
    `The site name ${name} is no longer available. Please sign up again with another site name.`,
  domainTaken: (domain: string) =>
    `The Google domain ${domain} is no longer available. Please sign up again with another email.`,
};

const DONE: Record<string, string> = {
  APPROVED: 'approved',
  REJECTED: 'rejected',
  PROVISIONING: 'being approved',
};

/** A Sign-up that moved on without a decision to name (AC-004.4). */
const MOVED_ON: Record<string, string> = {
  REPLACED: 'This Sign-up was replaced by a newer one.',
  PENDING_APPROVAL: 'This Sign-up is pending again. Review it once more.',
};

/** AC-004.4: what happened to the Sign-up, from the 409's params (status, operator, at). */
export function conflictText(error: ApiError): string {
  const { status, operator, at } = error.params;
  const movedOn = MOVED_ON[String(status)];
  if (movedOn) return movedOn;
  return `This sign-up was already ${DONE[String(status)]} by ${String(operator)} at ${formatDateTime(String(at))}.`;
}

/** The Reject reason prefilled for a Sign-up (AC-004.9) or after a taken site name or domain (AC-004.6). */
export function prefilledReason(signup: SignupReview, taken?: string): string {
  if (taken === 'SITE_NAME') return REVIEW_TEXTS.siteTaken(signup.siteName);
  if (taken === 'GOOGLE_DOMAIN') return REVIEW_TEXTS.domainTaken(signup.googleDomain);
  return signup.mxNotGoogle ? REVIEW_TEXTS.notGoogleReason : '';
}
