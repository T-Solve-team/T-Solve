import type { AnswerKind } from '@/shared/api';

/** Texts of the answer page (tracker design "Web answer page", user decision 14/12 for AC-017.3). */
export const TEXTS = {
  solved: 'Thank you. Your issue is closed.',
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
