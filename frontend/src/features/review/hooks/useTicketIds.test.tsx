import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { afterEach, vi } from 'vitest';
import { renderWithProviders } from '@/test/render';
import { useExpiredTicketIds } from './useExpiredTicketIds';
import { useQueueTicketIds } from './useQueueTicketIds';

function ProbeResult({ isFresh, onRefresh }: { isFresh: boolean; onRefresh: () => void }) {
  return (
    <>
      <p>{isFresh ? 'fresh' : 'not fresh'}</p>
      <button type="button" onClick={onRefresh}>
        refresh
      </button>
    </>
  );
}

function QueueProbe({ initialVersion = 0 }: { initialVersion?: number }) {
  const [version, setVersion] = useState(initialVersion);
  const ids = useQueueTicketIds(undefined, true, version);
  return <ProbeResult isFresh={ids.isFresh} onRefresh={() => setVersion(version + 1)} />;
}

function ExpiredProbe({ initialVersion = 0 }: { initialVersion?: number }) {
  const [version, setVersion] = useState(initialVersion);
  const ids = useExpiredTicketIds(undefined, true, version);
  return <ProbeResult isFresh={ids.isFresh} onRefresh={() => setVersion(version + 1)} />;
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

  it('AC-001.6 AC-007.5 accept the ids again after the list was refreshed while the first request still ran (BUG-491)', async () => {
    for (const Probe of [QueueProbe, ExpiredProbe]) {
      const user = userEvent.setup();
      const answers: ((response: Response) => void)[] = [];
      const fetchSpy = vi.spyOn(globalThis, 'fetch').mockImplementation(
        () =>
          new Promise<Response>((resolve) => {
            answers.push(resolve);
          }),
      );
      const { unmount } = renderWithProviders(<Probe initialVersion={1} />);
      try {
        await waitFor(() => expect(fetchSpy).toHaveBeenCalledTimes(1));
        await user.click(screen.getByRole('button', { name: 'refresh' }));
        expect(fetchSpy).toHaveBeenCalledTimes(1);

        await act(async () => {
          answers[0]?.(Response.json({ ticketIds: [] }));
          await Promise.resolve();
        });
        await waitFor(() => expect(fetchSpy).toHaveBeenCalledTimes(2));
        await act(async () => {
          answers[1]?.(Response.json({ ticketIds: [] }));
          await Promise.resolve();
        });
        expect(await screen.findByText('fresh')).toBeInTheDocument();
      } finally {
        unmount();
        fetchSpy.mockRestore();
      }
    }
  });
});
