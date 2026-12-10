import { useSearchTickets, type SearchTicketsParams } from '@/shared/api';

/**
 * One page of Solutions matching a query (STORY-002), enabled only with a non-blank query (AC-002.2).
 * No placeholder data: every new query, filter or page shows the loading state (AC-002.11).
 */
export function useTicketSearch(params: SearchTicketsParams) {
  return useSearchTickets(params, { query: { enabled: params.q !== '' } });
}
