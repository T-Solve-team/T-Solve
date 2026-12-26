import type { ApiError, SignupReview } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';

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
