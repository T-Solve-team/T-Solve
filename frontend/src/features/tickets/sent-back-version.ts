import type { ReviewTicketDetail } from '@/shared/api';
import { msg } from '@/shared/messages';

/** True for a new version (source Update) a Project Manager sent back by Request Changes (spec D58). */
export function isSentBackVersion(ticket: ReviewTicketDetail): boolean {
  return (
    ticket.source === 'UPDATE' &&
    Boolean(ticket.replacesTicketId) &&
    ticket.status === 'CHANGES_REQUESTED'
  );
}

/** MSG64 with the Project Manager's name and comment, or null while either is missing (AC-013.18). */
export function changesRequestedText(ticket: ReviewTicketDetail): string | null {
  return ticket.lastReviewerName && ticket.lastReviewComment
    ? msg('MSG64', { manager_name: ticket.lastReviewerName, comment: ticket.lastReviewComment })
    : null;
}
