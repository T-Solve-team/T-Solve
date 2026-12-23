import { act, cleanup, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, vi, type MockInstance } from 'vitest';
import type { QueryClient } from '@tanstack/react-query';
import { getGetReviewQueueQueryKey, getGetReviewQueueTicketIdsQueryKey } from '@/shared/api';
import { renderWithProviders } from '@/test/render';
import { FakeEventSource } from '../mocks/fake-event-source';
import {
  REVIEW_QUEUE_POLL_MS,
  REVIEW_QUEUE_SAFETY_REFETCH_MS,
  useReviewQueue,
} from './useReviewQueue';
import { useReviewQueueEvents } from './useReviewQueueEvents';

function Probe() {
  const { connected } = useReviewQueueEvents();
  useReviewQueue({ page: 0, size: 20 }, { live: connected });
  return <p>{connected ? 'live' : 'polling'}</p>;
}

function refetchInterval(client: ReturnType<typeof renderWithProviders>['queryClient']) {
  const query = client
    .getQueryCache()
    .find({ queryKey: getGetReviewQueueQueryKey(), exact: false });
  return query?.observers[0]?.options.refetchInterval;
}

async function mount() {
  const view = renderWithProviders(<Probe />);
  await waitFor(() => expect(FakeEventSource.instances).toHaveLength(1));
  const source = FakeEventSource.last;
  const spy = vi.spyOn(view.queryClient, 'invalidateQueries');
  return { ...view, source, spy };
}

const invalidatedKeys = (spy: MockInstance<QueryClient['invalidateQueries']>) =>
  spy.mock.calls.map(([filters]) => JSON.stringify(filters?.queryKey));

describe('useReviewQueueEvents', () => {
  beforeEach(() => {
    vi.stubEnv('VITE_API_MOCKING', 'false');
    FakeEventSource.install();
  });
  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    vi.unstubAllEnvs();
  });

  it('AC-012.5 AC-012.6 opens the credentialed stream, ignores unrelated events, refreshes on queue-changed and every (re)open, polls 5 s until open, keeps a 60 s safety refetch while connected (BUG-176) and polls again after an error', async () => {
    const { source, spy, queryClient } = await mount();
    expect(source.url).toBe('/api/v1/review-queue/events');
    expect(source.init).toEqual({ withCredentials: true });
    expect(refetchInterval(queryClient)).toBe(REVIEW_QUEUE_POLL_MS);

    act(() => source.emit('something-else')); // edge 1
    expect(spy).not.toHaveBeenCalled();

    act(() => source.emit('queue-changed'));
    const keys = invalidatedKeys(spy);
    expect(keys).toContain(JSON.stringify(getGetReviewQueueQueryKey()));
    expect(keys).toContain(JSON.stringify(getGetReviewQueueTicketIdsQueryKey()));

    const queueKey = JSON.stringify(getGetReviewQueueQueryKey());
    const queueRefreshes = () => invalidatedKeys(spy).filter((key) => key === queueKey).length;
    const before = queueRefreshes();
    act(() => source.emit('open'));
    await screen.findByText('live');
    expect(queueRefreshes()).toBe(before + 1);
    expect(refetchInterval(queryClient)).toBe(REVIEW_QUEUE_SAFETY_REFETCH_MS);
    expect(refetchInterval(queryClient)).toBe(60_000);

    act(() => source.emit('error'));
    await screen.findByText('polling');
    expect(refetchInterval(queryClient)).toBe(REVIEW_QUEUE_POLL_MS);
    expect(source.closed).toBe(false); // EventSource retries by itself
    act(() => source.emit('open'));
    expect(queueRefreshes()).toBe(before + 2);
  });

  it('AC-012.7 closes the stream when the screen unmounts, and a remounted screen opens a fresh one (edge 2)', async () => {
    const first = await mount();
    expect(first.source.closed).toBe(false);
    first.unmount();
    expect(first.source.closed).toBe(true);
    renderWithProviders(<Probe />);
    await waitFor(() => expect(FakeEventSource.instances).toHaveLength(2));
    expect(first.source.closed).toBe(true);
    expect(FakeEventSource.last.closed).toBe(false);
  });

  it('AC-012.6 edge BUG-175 stays on polling without a stream in mock mode', async () => {
    vi.stubEnv('DEV', true);
    vi.stubEnv('VITE_API_MOCKING', 'true');
    const { queryClient } = renderWithProviders(<Probe />);
    await screen.findByText('polling');
    expect(FakeEventSource.instances).toHaveLength(0);
    expect(() => FakeEventSource.last).toThrow('no EventSource was opened');
    expect(refetchInterval(queryClient)).toBe(REVIEW_QUEUE_POLL_MS);
  });
});
