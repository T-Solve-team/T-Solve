import { useGetExpiredTickets, useGetReviewQueue, useListNeedsUpdateTickets } from '@/shared/api';

/** The counts only guide the eye; the open tab keeps its own faster refresh. */
const COUNT_REFETCH_MS = 60_000;
const ONE_ROW = { page: 0, size: 1 };
const query = { refetchInterval: COUNT_REFETCH_MS };

/**
 * How much work waits behind each Review tab, over all Departments (AC-019.4). A count that is loading or failed is
 * undefined: the tab then shows its name only. Every decision refreshes them, as they share the lists' query keys.
 */
export function useReviewTabCounts() {
  const queue = useGetReviewQueue(ONE_ROW, { query });
  const expired = useGetExpiredTickets(ONE_ROW, { query });
  const needsUpdate = useListNeedsUpdateTickets(ONE_ROW, { query });
  return {
    queue: queue.data?.page.totalElements,
    expired: expired.data?.page.totalElements,
    needsUpdate: needsUpdate.data?.page.totalElements,
  };
}
