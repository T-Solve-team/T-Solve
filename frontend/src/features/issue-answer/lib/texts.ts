import type { AnswerKind } from '@/shared/api';

/** Texts of the answer page (tracker design "Web answer page", user decisions 14/12 and 24/12 for AC-017.3). */
export const TEXTS = {
  confirmSolved: 'Is your issue solved? Confirm to have it closed.',
  confirmNotSolved:
    'Still need help? T-Solve sends your issue to a person on the team when you confirm.',
  solvedButton: 'Yes, close my issue',
  notSolvedButton: 'Send it to a person',
  invalidLink: 'This link is not valid. Open the link in the T-Solve comment on your issue again.',
  expiredLink:
    'This link has expired. If you still need help, contact your support team to reopen the issue.',
  solved: 'Thank you. Your issue is closed.',
  solvedNotClosed: 'Thank you. Your support team will close this issue.',
  reopen: 'If the problem comes back, contact your support team to reopen the issue.',
  notSolved: 'Your issue goes to a person on the team.',
  reasonLabel: 'Reason (optional)',
  reasonSent: 'Thanks, your reason was added.',
  tryLater: 'Try the link again later.',
  already: (answer: AnswerKind | null | undefined) =>
    `You already answered: ${answer === 'NOT_SOLVED' ? 'Not solved' : 'Solved'}.`,
} as const;

/** AC-017.3: one line, at most 500 characters. */
export const REASON_MAX = 500;
