import type { ApiError } from '@/shared/api';

/** Texts of the sign-up that the spec quotes (STORY-001, STORY-002) and labels approved on 16/12 (KAN-536). */
export const TEXTS = {
  title: 'Sign up for T-Solve',
  freeMail: 'Please use your company email address.',
  notGoogle:
    "T-Solve can only sign people in with Google Workspace for now. Your company's email does not seem to run on Google, so your people may not be able to sign in.",
  codeSent: (masked: string) => `We sent a 6-digit code to ${masked}.`,
  tooMany: (seconds: number) => `Too many codes asked for. Try again in ${seconds} s.`,
  existing: (site: string) => `Your company already has a T-Solve Workspace at ${site}.`,
  timeLeft: 'You have 30 minutes to finish your sign-up.',
  siteFixed: 'The site name cannot be changed after the Workspace is created.',
  companyTooLong: 'The company name must be at most 200 characters.',
  verifyAgain: 'Please verify your email again.',
  provisioning: 'Your workspace is being created. Check your email in a few minutes.',
  done: (email: string) =>
    `Thanks! Your sign-up is waiting for approval. We will email ${email} when it is done.`,
  checking: 'Checking…',
  linkInvalid: 'This link is not valid.',
};

/** Why a code or a link is refused (AC-001.7, AC-001.8, AC-001.10). */
export const REASONS: Record<string, string> = {
  WRONG_CODE: 'The code is not correct.',
  LOCKED: 'Too many wrong codes. Request a new code.',
  EXPIRED: 'This code has expired.',
  USED: 'This code was already used.',
  REPLACED: 'A newer code was sent. Use the latest email.',
};

/** The `params.reason` of a refusal that has no SRS code (see the API's signup tag). */
export function reasonOf(error: ApiError): string {
  return String(error.params.reason);
}

/** Seconds to wait after a 429 (`params.retryAfterSeconds`). */
export function retryAfter(error: ApiError): number {
  return Number(error.params.retryAfterSeconds);
}
