import { useListNeedsUpdateAssignees } from '@/shared/api';

/** Eligible accounts for Assign update on one Needs update ticket (STORY-018, D-R6). */
export function useNeedsUpdateAssignees(ticketId: string | null, isOpen: boolean) {
  return useListNeedsUpdateAssignees(ticketId ?? '', {
    query: { enabled: isOpen && ticketId !== null },
  });
}
