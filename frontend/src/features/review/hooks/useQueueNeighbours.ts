import { useGetReviewQueueTicketIds } from '@/shared/api';

export type QueueNeighbours = {
  /** Counts from 1, in the order of the Review Queue (earliest review due date first). */
  position: number;
  total: number;
  previousId: string | undefined;
  nextId: string | undefined;
};

/** Where a ticket stands in the user's Review Queue; undefined while unknown or when it is not in it (AC-006.7). */
export function useQueueNeighbours(
  ticketId: string,
  enabled: boolean,
): QueueNeighbours | undefined {
  const queue = useGetReviewQueueTicketIds(undefined, { query: { enabled } });
  const ids = queue.data?.ticketIds ?? [];
  const index = enabled ? ids.indexOf(ticketId) : -1;
  if (index < 0) return undefined;
  return {
    position: index + 1,
    total: ids.length,
    previousId: ids[index - 1],
    nextId: ids[index + 1],
  };
}
