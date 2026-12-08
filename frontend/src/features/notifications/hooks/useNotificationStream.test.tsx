import { QueryClientProvider, type QueryClient } from '@tanstack/react-query';
import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import { delay, http, HttpResponse } from 'msw';
import type { ReactNode } from 'react';
import { afterEach, vi } from 'vitest';
import { server } from '@/mocks/server';
import {
  createQueryClient,
  getGetUnreadNotificationCountQueryKey,
  useGetUnreadNotificationCount,
} from '@/shared/api';
import { renderApp } from '@/test/render';
import { setNotifications } from '../mocks/state';
import { useNotificationStream } from './useNotificationStream';

const STREAM_URL = '/api/v1/notifications/stream';
const COUNT_KEY = getGetUnreadNotificationCountQueryKey();
const encoder = new TextEncoder();

/** A stream response the test writes to by hand. */
function openStream() {
  let controller!: ReadableStreamDefaultController<Uint8Array>;
  const body = new ReadableStream<Uint8Array>({
    start(c) {
      controller = c;
    },
  });
  return {
    response: new Response(body, {
      status: 200,
      headers: { 'Content-Type': 'text/event-stream' },
    }),
    send: (text: string) => controller.enqueue(encoder.encode(text)),
    count: (count: number) =>
      controller.enqueue(encoder.encode(`event: unread-count\ndata: {"count":${count}}\n\n`)),
    close: () => controller.close(),
  };
}

type Step = Response | Error;
const problemResponse = (status: number, code: string) =>
  new Response(JSON.stringify({ status, code }), {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  });

type Call = { at: number; init: RequestInit | undefined };

/** Replaces fetch for the stream URL only: each call takes the next step; other requests reach MSW. */
function stubStream(steps: Step[]) {
  const calls: Call[] = [];
  const realFetch = globalThis.fetch;
  vi.stubGlobal(
    'fetch',
    vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === 'string' ? input : input instanceof URL ? input.href : input.url;
      if (url !== STREAM_URL) return realFetch(input, init);
      calls.push({ at: Date.now(), init });
      const step = steps.shift();
      if (!step) return new Promise<Response>(() => undefined);
      return step instanceof Error ? Promise.reject(step) : Promise.resolve(step);
    }),
  );
  return calls;
}

function Probe() {
  useNotificationStream();
  const count = useGetUnreadNotificationCount().data?.count;
  return <p>{count === undefined ? 'no count' : `count ${count}`}</p>;
}

function mount(client: QueryClient, ui: ReactNode = <Probe />) {
  return render(<QueryClientProvider client={client}>{ui}</QueryClientProvider>);
}

function testClient(handlers: Parameters<typeof createQueryClient>[0] = {}) {
  const client = createQueryClient(handlers);
  client.setDefaultOptions({ queries: { retry: false }, mutations: { retry: false } });
  return client;
}

const countData = (client: QueryClient) => client.getQueryData<{ count: number }>(COUNT_KEY);

afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe('useNotificationStream', () => {
  it('AC-002.3 accepts counts and refreshes open queries without reload', async () => {
    setNotifications([]);
    const stream = openStream();
    stubStream([stream.response]);
    const client = testClient();
    const invalidate = vi.spyOn(client, 'invalidateQueries');
    mount(client);
    expect(await screen.findByText('count 0')).toBeInTheDocument();

    act(() => stream.count(4));
    expect(await screen.findByText('count 4')).toBeInTheDocument();
    expect(JSON.stringify(invalidate.mock.calls)).toContain('/api/v1/notifications"');

    act(() => stream.count(9));
    expect(await screen.findByText('count 9')).toBeInTheDocument();

    // Not an event of ours, or not a count: ignored.
    act(() => stream.send('event: other\ndata: {"count":1}\n\n'));
    act(() => stream.send('event: unread-count\ndata: nope\n\n'));
    act(() => stream.send(': keep-alive\n\n'));
    act(() => stream.count(2));
    expect(await screen.findByText('count 2')).toBeInTheDocument();
  });

  it('AC-002.3 lets the stream win over an older REST answer that arrives late', async () => {
    let release: () => void = () => undefined;
    let started = false;
    server.use(
      http.get('*/api/v1/notifications/unread-count', async () => {
        started = true;
        await new Promise<void>((resolve) => {
          release = resolve;
        });
        return HttpResponse.json({ count: 3 });
      }),
    );
    const stream = openStream();
    stubStream([stream.response]);
    mount(testClient());
    await waitFor(() => expect(started).toBe(true));
    act(() => stream.count(9));
    expect(await screen.findByText('count 9')).toBeInTheDocument();
    await act(async () => {
      release();
      await delay(20);
    });
    expect(screen.getByText('count 9')).toBeInTheDocument();
  });

  it('AC-002.5 retains count and retries failed REST on connect', async () => {
    let calls = 0;
    server.use(
      http.get('*/api/v1/notifications/unread-count', () => {
        calls += 1;
        return calls === 1
          ? new HttpResponse(null, { status: 500 })
          : HttpResponse.json({ count: 6 });
      }),
    );
    const stream = openStream();
    stubStream([stream.response]);
    const client = testClient();
    const tree = (connected: boolean) => (
      <QueryClientProvider client={client}>
        <CountOnly />
        {connected && <Streamer />}
      </QueryClientProvider>
    );
    const view = render(tree(false));
    await waitFor(() => expect(client.getQueryState(COUNT_KEY)?.status).toBe('error'));
    expect(screen.getByText('no count')).toBeInTheDocument();
    expect(calls).toBe(1);

    // The stream connects: the failed count is asked for again, with no error shown.
    view.rerender(tree(true));
    expect(await screen.findByText('count 6')).toBeInTheDocument();
    expect(calls).toBe(2);
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();

    // A later failed REST read keeps the count shown.
    server.use(
      http.get(
        '*/api/v1/notifications/unread-count',
        () => new HttpResponse(null, { status: 500 }),
      ),
    );
    await act(async () => {
      await client.invalidateQueries({ queryKey: COUNT_KEY });
    });
    expect(screen.getByText('count 6')).toBeInTheDocument();
  });

  it('AC-002.9 retries with capped backoff and applies fresh snapshot', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] });
    const fresh = openStream();
    const closing = openStream();
    const steps: Step[] = [
      new TypeError('network down'),
      problemResponse(503, 'MSG06'),
      new TypeError('network down'),
      new TypeError('network down'),
      new TypeError('network down'),
      new TypeError('network down'),
      new TypeError('network down'),
      fresh.response,
      closing.response,
    ];
    const calls = stubStream(steps);
    const client = testClient();
    mount(client, <Streamer />);

    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });
    expect(calls).toHaveLength(1);
    await act(async () => {
      await vi.advanceTimersByTimeAsync(2_999);
    });
    expect(calls).toHaveLength(1);

    // 3 s, then doubling, capped at 60 s.
    for (const wait of [3_000, 6_000, 12_000, 24_000, 48_000, 60_000, 60_000]) {
      await act(async () => {
        await vi.advanceTimersByTimeAsync(wait);
      });
    }
    expect(calls).toHaveLength(8);
    expect(calls.slice(1).map((call, n) => call.at - (calls[n]?.at ?? 0))).toEqual([
      3_000, 6_000, 12_000, 24_000, 48_000, 60_000, 60_000,
    ]);

    // The fresh stream's first count is the one shown, and a good connection resets the wait to 3 s.
    await act(async () => {
      fresh.count(5);
      await vi.advanceTimersByTimeAsync(0);
    });
    expect(countData(client)).toEqual({ count: 5 });
    await act(async () => {
      fresh.close();
      await vi.advanceTimersByTimeAsync(2_999);
    });
    expect(calls).toHaveLength(8);
    await act(async () => {
      await vi.advanceTimersByTimeAsync(1);
    });
    expect(calls).toHaveLength(9);
    closing.close();
  });

  it('AC-002.10 sends the background header on initial and retry handshakes', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] });
    const calls = stubStream([new TypeError('network down'), openStream().response]);
    mount(testClient(), <Streamer />);
    await act(async () => {
      await vi.advanceTimersByTimeAsync(3_000);
    });
    expect(calls).toHaveLength(2);
    for (const call of calls) {
      const headers = new Headers(call.init?.headers);
      expect(headers.get('X-TSolve-Background')).toBe('1');
      expect(headers.get('Accept')).toBe('text/event-stream');
      expect(call.init?.credentials).toBe('include');
    }
  });

  it('AC-002.10 stops reconnecting immediately on a stream-only 401 and uses signed-out handling', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] });
    const onUnauthorized = vi.fn();
    const calls = stubStream([problemResponse(401, 'MSG07'), openStream().response]);
    mount(testClient({ onUnauthorized }), <Streamer />);
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });
    expect(calls).toHaveLength(1);
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
    await act(async () => {
      await vi.advanceTimersByTimeAsync(10 * 60_000);
    });
    expect(calls).toHaveLength(1);
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
  });

  it('AC-002.10 shows the session-expired message of the app when only the stream answers 401', async () => {
    server.use(
      http.get(
        '*/api/v1/notifications/stream',
        () =>
          new HttpResponse(JSON.stringify({ status: 401, code: 'MSG07' }), {
            status: 401,
            headers: { 'Content-Type': 'application/problem+json' },
          }),
      ),
    );
    renderApp('/profile', { role: 'EMPLOYEE' });
    expect(
      (await screen.findAllByText('Your session has expired. Please log in again.')).length,
    ).toBeGreaterThan(0);
  });
});

function CountOnly() {
  const count = useGetUnreadNotificationCount().data?.count;
  return <p>{count === undefined ? 'no count' : `count ${count}`}</p>;
}

function Streamer() {
  useNotificationStream();
  return null;
}
