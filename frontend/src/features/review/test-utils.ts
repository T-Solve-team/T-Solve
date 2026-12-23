import { reviewStore } from './mocks/state';

const QUEUE_TICKETS = 58;
const FIRST_EXPIRED = 300;
const LAST_EXPIRED = 323;

const numberOf = (ticketId: string) => Number(ticketId.slice(-12));

/**
 * Keeps the first `pending` tickets of the Review Queue and the last `expired` Expired tickets, so a screen
 * renders a few rows instead of a full page. Tests that need paging or the full data set do not call it.
 */
export function trimReviewStore({
  pending = 3,
  expired = 3,
}: { pending?: number; expired?: number } = {}) {
  reviewStore.tickets = reviewStore.tickets.filter((ticket) => {
    const n = numberOf(ticket.ticketId);
    if (ticket.status === 'PENDING_REVIEW' && n <= QUEUE_TICKETS) return n <= pending;
    if (ticket.status === 'EXPIRED' && n >= FIRST_EXPIRED && n <= LAST_EXPIRED) {
      return n > LAST_EXPIRED - expired;
    }
    return true;
  });
}
