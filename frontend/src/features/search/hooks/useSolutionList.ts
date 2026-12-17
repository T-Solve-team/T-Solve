import { useGetTickets, type GetTicketsParams } from '@/shared/api';

/**
 * One page of the Solutions table without a query (STORY-001). Disabled while a search query is active.
 * No placeholder data: every new filter, sort or page shows the loading state (AC-001.11).
 */
export function useSolutionList(params: GetTicketsParams, enabled: boolean) {
  return useGetTickets(params, { query: { enabled } });
}
