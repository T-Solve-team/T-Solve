import { focusManager, onlineManager, useMutation } from '@tanstack/react-query';
import { act, renderHook, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { AppProviders } from '@/app/providers/AppProviders';
import { REVIEW_QUEUE_POLL_MS, useReviewQueue } from '@/features/review/hooks/useReviewQueue';
import { server } from '@/mocks/server';
import { approveTickets, useGetReviewQueue } from '@/shared/api';
import { useSignOut } from '@/shared/auth';
import { restoreLocation, stubLocationAssign } from '@/test/location';
import { createTestQueryClient } from '@/test/render';
import { withBackgroundMarking } from './query-options';

/**
 * AC-012.6 / AC-012.7: a refetch of a query that already holds data carries `X-TSolve-Background: 1`; a first
 * load, a mutation, sign-in and logout never do. The requests are recorded as MSW receives them.
 */
const BACKGROUND = 'X-TSolve-Background';
const QUEUE_PATH = '/api/v1/review-queue';

type Sent = { method: string; path: string; page: string | null; background: string | null };
let sent: Sent[] = [];

function record({ request }: { request: Request }) {
  const url = new URL(request.url);
  sent.push({
    method: request.method,
    path: url.pathname,
    page: url.searchParams.get('page'),
    background: request.headers.get(BACKGROUND),
  });
}

const queueRequests = () => sent.filter((r) => r.method === 'GET' && r.path === QUEUE_PATH);
const backgroundOf = (requests: Sent[]) => requests.map((r) => r.background);

function setup() {
  const queryClient = createTestQueryClient();
  const wrapper = ({ children }: { children: ReactNode }) => (
    <AppProviders queryClient={queryClient}>{children}</AppProviders>
  );
  return { queryClient, wrapper };
}

beforeEach(() => {
  sent = [];
  server.events.on('request:start', record);
});

afterEach(() => {
  server.events.removeListener('request:start', record);
  focusManager.setFocused(undefined);
  onlineManager.setOnline(true);
  vi.useRealTimers();
});

describe('the background-request header', () => {
  it('AC-012.6 AC-012.7 edge 28 marks refetches on focus, reconnect, invalidation and cached-key return, but never first loads, new keys, mutations or logout', async () => {
    // The logout answer carries a logoutUrl: the hook loads it as a new page, which jsdom cannot do.
    stubLocationAssign();
    onTestFinished(restoreLocation);
    const { queryClient, wrapper } = setup();
    const { result, rerender } = renderHook(
      ({ page }) => ({
        queue: useGetReviewQueue({ page }, { query: { staleTime: 0 } }),
        approve: useMutation({
          mutationFn: (ticketIds: string[]) => approveTickets({ ticketIds }),
          meta: { handlesOwnErrors: true },
        }),
        signOut: useSignOut(),
      }),
      { wrapper, initialProps: { page: 0 } },
    );

    await waitFor(() => expect(result.current.queue.isSuccess).toBe(true));
    await waitFor(() => expect(result.current.queue.isFetching).toBe(false));

    act(() => {
      focusManager.setFocused(false);
      focusManager.setFocused(true);
    });
    await waitFor(() => expect(queueRequests()).toHaveLength(2));
    await waitFor(() => expect(result.current.queue.isFetching).toBe(false));

    act(() => {
      onlineManager.setOnline(false);
      onlineManager.setOnline(true);
    });
    await waitFor(() => expect(queueRequests()).toHaveLength(3));
    await waitFor(() => expect(result.current.queue.isFetching).toBe(false));

    await act(() => queryClient.invalidateQueries({ queryKey: [QUEUE_PATH] }));
    await waitFor(() => expect(queueRequests()).toHaveLength(4));
    await waitFor(() => expect(result.current.queue.isFetching).toBe(false));

    rerender({ page: 1 }); // a new key: first load
    await waitFor(() => expect(queueRequests()).toHaveLength(5));
    await waitFor(() => expect(result.current.queue.isFetching).toBe(false));

    rerender({ page: 0 }); // back to a page whose data is still cached
    await waitFor(() => expect(queueRequests()).toHaveLength(6));
    await waitFor(() => expect(result.current.queue.isFetching).toBe(false));

    expect(queueRequests().map((r) => [r.page, r.background])).toEqual([
      ['0', null],
      ['0', '1'],
      ['0', '1'],
      ['0', '1'],
      ['1', null],
      ['0', '1'],
    ]);

    const ticketId =
      result.current.queue.data?.content[0]?.ticketId ?? '20000000-0000-4000-8000-000000000001';
    await act(() => result.current.approve.mutateAsync([ticketId]).catch(() => undefined));
    const posts = sent.filter((r) => r.method === 'POST' && r.path === '/api/v1/reviews/approve');
    expect(backgroundOf(posts)).toEqual([null]);

    await act(() => result.current.signOut());
    const logouts = sent.filter((r) => r.method === 'POST' && r.path === '/api/v1/auth/logout');
    expect(backgroundOf(logouts)).toEqual([null]);
  });

  it('AC-012.6 edge 27 marks every refetchInterval and Review Queue poll with the header', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const { wrapper } = setup();
    renderHook(() => useReviewQueue({}), { wrapper });
    await waitFor(() => expect(queueRequests()).toHaveLength(1));

    for (const polls of [2, 3, 4]) {
      await act(() => vi.advanceTimersByTimeAsync(REVIEW_QUEUE_POLL_MS));
      await waitFor(() => expect(queueRequests()).toHaveLength(polls));
    }

    expect(backgroundOf(queueRequests())).toEqual([null, '1', '1', '1']);
  });

  it('leaves query options unchanged when queryFn is absent', () => {
    const options: { queryKey: string[]; queryFn?: unknown } = { queryKey: ['no-fn'] };
    expect(withBackgroundMarking(options)).toBe(options);
  });
});
