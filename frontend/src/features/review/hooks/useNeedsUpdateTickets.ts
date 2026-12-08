import { keepPreviousData } from '@tanstack/react-query';
import { useListNeedsUpdateTickets, type ListNeedsUpdateTicketsParams } from '@/shared/api';

/** Server-paged Needs update list (STORY-018, AC-018.1 / AC-018.8). */
export function useNeedsUpdateTickets(params: ListNeedsUpdateTicketsParams) {
  return useListNeedsUpdateTickets(params, { query: { placeholderData: keepPreviousData } });
}
