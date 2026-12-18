import { useQueryClient, type QueryClient } from '@tanstack/react-query';
import {
  getGetReviewHistoryQueryKey,
  getGetTicketsQueryKey,
  getListNeedsUpdateTicketsQueryKey,
  useAssignUpdate,
  useMarkStillRight,
  useUnpublishTickets,
} from '@/shared/api';
import { showMessage } from '@/shared/messages';

/** Refreshes the Needs update tab and affected ticket/history queries on settlement (AC-018.9 / AC-018.10). */
function refreshNeedsUpdate(queryClient: QueryClient) {
  const ticketRoot = getGetTicketsQueryKey()[0];
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: getListNeedsUpdateTicketsQueryKey() }),
    queryClient.invalidateQueries({ queryKey: getGetReviewHistoryQueryKey() }),
    queryClient.invalidateQueries({
      predicate: ({ queryKey }) =>
        typeof queryKey[0] === 'string' &&
        (queryKey[0] === ticketRoot || queryKey[0].startsWith(`${ticketRoot}/`)),
    }),
  ]);
}

/** Assign update (STORY-018, AC-018.2 / AC-018.9): the modal shows MSG_NEW_REVIEW_3 and handles errors. */
export function useAssignUpdateAction() {
  const queryClient = useQueryClient();
  return useAssignUpdate({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSettled: () => {
        void refreshNeedsUpdate(queryClient);
      },
    },
  });
}

/** Still right (STORY-018, AC-018.4 / AC-018.9): confirms Solutions and shows MSG_NEW_REVIEW_4. */
export function useStillRightAction() {
  const queryClient = useQueryClient();
  return useMarkStillRight({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSuccess: (result) => {
        showMessage('MSG_NEW_REVIEW_4', { count: result.count });
      },
      onSettled: () => {
        void refreshNeedsUpdate(queryClient);
      },
    },
  });
}

/** Withdraw (STORY-018, AC-018.9): unpublishes selected tickets after MSG21 and shows MSG22. Errors: global toast. */
export function useWithdrawNeedsUpdateAction() {
  const queryClient = useQueryClient();
  return useUnpublishTickets({
    mutation: {
      onSuccess: () => {
        showMessage('MSG22');
      },
      onSettled: () => {
        void refreshNeedsUpdate(queryClient);
      },
    },
  });
}
