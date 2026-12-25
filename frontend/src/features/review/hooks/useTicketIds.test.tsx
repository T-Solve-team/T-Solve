import { act, screen, waitFor } from '@testing-library/react';
import { afterEach, vi } from 'vitest';
import { renderWithProviders } from '@/test/render';
import { useExpiredTicketIds } from './useExpiredTicketIds';
import { useQueueTicketIds } from './useQueueTicketIds';

function QueueProbe() {
  const ids = useQueueTicketIds(undefined, true, 0);
  return <p>{ids.isFresh ? 'fresh' : 'not fresh'}</p>;
}

function ExpiredProbe() {
  const ids = useExpiredTicketIds(undefined, true, 0);
  return <p>{ids.isFresh ? 'fresh' : 'not fresh'}</p>;
}

describe('ticket id eligibility hooks', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('AC-001.6 AC-007.5 do not accept the ids of a Review Queue or Expired request that was cancelled before it answered', async () => {
    for (const [Probe, path] of [
      [QueueProbe, '/api/v1/review-queue/ticket-ids'],
      [ExpiredProbe, '/api/v1/expired-tickets/ticket-ids'],
    ] as const) {
      let answer: ((response: Response) => void) | undefined;
      const fetchSpy = vi.spyOn(globalThis, 'fetch').mockImplementation(
        () =>
          new Promise<Response>((resolve) => {
            answer = resolve;
          }),
      );
      const { queryClient, unmount } = renderWithProviders(<Probe />);
      await waitFor(() => expect(fetchSpy).toHaveBeenCalledTimes(1));
      expect(fetchSpy).toHaveBeenCalledWith(expect.stringContaining(path), expect.anything());

      await act(async () => {
        await queryClient.cancelQueries();
      });
      // a late answer of the cancelled request, which ignores its abort signal, is not accepted
      await act(async () => {
        answer?.(
          new Response(JSON.stringify({ ticketIds: [] }), {
            headers: { 'Content-Type': 'application/json' },
          }),
        );
        await Promise.resolve();
      });
      expect(screen.getByText('not fresh')).toBeInTheDocument();
      unmount();
      fetchSpy.mockRestore();
    }
  });
});
