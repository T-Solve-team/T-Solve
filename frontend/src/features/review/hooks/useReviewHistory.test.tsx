import { act, fireEvent, screen, waitFor } from '@testing-library/react';
import { renderWithProviders } from '@/test/render';
import { getGetReviewHistoryQueryOptions, getGetReviewHistoryQueryKey } from '@/shared/api';
import {
  useApproveSelectedTickets,
  useRejectSelectedTickets,
  useRequestChangesForTickets,
} from './useReviewDecisions';
import { useSendBackSelectedTickets } from './useExpiredTickets';
import { reviewStore } from '../mocks/state';
import { ticketUuid } from '../mocks/data';

const ACTIONS = ['APPROVE', 'REJECT', 'REQUEST_CHANGES', 'SEND_BACK'] as const;

function DecisionButtons() {
  const approve = useApproveSelectedTickets();
  const reject = useRejectSelectedTickets();
  const changes = useRequestChangesForTickets();
  const sendBack = useSendBackSelectedTickets();
  const run = {
    APPROVE: () => approve.mutate({ data: { ticketIds: [ticketUuid(1)] } }),
    REJECT: () =>
      reject.mutate({ data: { ticketIds: [ticketUuid(2)], reason: 'Reason snapshot' } }),
    REQUEST_CHANGES: () =>
      changes.mutate({ data: { ticketIds: [ticketUuid(3)], comment: 'Comment snapshot' } }),
    SEND_BACK: () => sendBack.mutate({ data: { ticketIds: [ticketUuid(300)] } }),
  };
  return (
    <>
      {ACTIONS.map((action) => (
        <button key={action} onClick={run[action]}>
          {action}
        </button>
      ))}
    </>
  );
}

describe('Review History cache invalidation', () => {
  it('AC-008.5 invalidates cached history after each real decision hook succeeds', async () => {
    const { queryClient } = renderWithProviders(<DecisionButtons />);
    for (const [index, action] of ACTIONS.entries()) {
      await act(async () => {
        await queryClient.fetchQuery(getGetReviewHistoryQueryOptions());
      });
      expect(queryClient.getQueryState(getGetReviewHistoryQueryKey())?.isInvalidated).toBe(false);
      fireEvent.click(screen.getByRole('button', { name: action }));
      await waitFor(() => expect(reviewStore.history).toHaveLength(index + 1));
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
      expect(reviewStore.history[index]?.action).toBe(action);
      expect(queryClient.getQueryState(getGetReviewHistoryQueryKey())?.isInvalidated).toBe(true);
    }
  });
});
