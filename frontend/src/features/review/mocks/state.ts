import type { ReviewHistoryDecision } from '@/shared/api';
import { seedReviewTickets, type MockTicketStatus } from './data';

export type ReviewHistoryEntry = {
  decisionId: string;
  ticketId: string;
  actorId: string;
  actorName: string;
  action: ReviewHistoryDecision;
  timestamp: string;
  beforeStatus: MockTicketStatus;
  afterStatus: MockTicketStatus;
  reason: string | null;
  comment: string | null;
};

/** Session-only fixture state; this is not durable audit history or Jira delivery. */
export const reviewStore = {
  tickets: seedReviewTickets(),
  history: [] as ReviewHistoryEntry[],
};

export function resetReviewState(): void {
  reviewStore.tickets = seedReviewTickets();
  reviewStore.history.length = 0;
}
