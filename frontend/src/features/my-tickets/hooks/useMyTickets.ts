import { useListMyTickets } from '@/shared/api';

export function useMyTickets(includeDone: boolean) {
  return useListMyTickets({ includeDone }, { query: { refetchInterval: 60_000 } });
}
