import { QueryClientProvider, type QueryClient } from '@tanstack/react-query';
import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import type { ReactNode } from 'react';
import { afterEach, vi } from 'vitest';
import { server } from '@/mocks/server';
import {
  createQueryClient,
  getGetUnreadNotificationCountQueryKey,
  useGetUnreadNotificationCount,
} from '@/shared/api';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { setNotifications } from '../mocks/state';
import { useNotificationStream } from './useNotificationStream';

const STREAM_URL = '/api/v1/notifications/stream';
const COUNT_KEY = getGetUnreadNotificationCountQueryKey();
const encoder = new TextEncoder();

const countEvent = (count: number) => `event: unread-count\ndata: {"count":${count}}\n\n`;

/** A stream response the test writes to by hand. */
function openStream() {
  let controller!: ReadableStreamDefaultController<Uint8Array>;
  const body = new ReadableStream<Uint8Array>({
    start(c) {
      controller = c;
    },
  });
  const send = (text: string) => controller.enqueue(encoder.encode(text));
  return {
    response: new Response(body, {
      status: 200,
      headers: { 'Content-Type': 'text/event-stream' },
    }),
    send,
    count: (count: number) => send(countEvent(count)),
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

function CountOnly() {
  const count = useGetUnreadNotificationCount().data?.count;
  return <p>{count === undefined ? 'no count' : `count ${count}`}</p>;
}

function Streamer() {
  useNotificationStream();
  return null;
}

function mount(client: QueryClient, ui: ReactNode) {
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
  it('AC-002.3 accepts counts, refreshes open queries without reload and wins over an older REST answer that arrives late', async () => {
    setNotifications([]);
    const stream = openStream();
    stubStream([stream.response]);
    const client = testClient();
    const invalidate = vi.spyOn(client, 'invalidateQueries');
    const setData = vi.spyOn(client, 'setQueryData');
    mount(
      client,
      <>
        <CountOnly />
        <Streamer />
      </>,
    );
    expect(await screen.findByText('count 0')).toBeInTheDocument();

    act(() => stream.count(4));
    expect(await screen.findByText('count 4')).toBeInTheDocument();
    expect(JSON.stringify(invalidate.mock.calls)).toContain('/api/v1/notifications"');

    act(() => stream.count(9));
    expect(await screen.findByText('count 9')).toBeInTheDocument();

    // One chunk: of two counts only the newer is applied. What follows is not an event of ours, or not a count:
    // had one been taken as a count, it would have replaced the 2.
    const ignored = [
      'event: other\ndata: {"count":1}',
      'event: unread-count\ndata: nope',
      'event: unread-count\ndata: null',
      'event: unread-count\ndata: {}',
      'event: unread-count\ndata: {"count":"1"}',
      'event: unread-count\ndata: {"count":1.5}',
      'event: unread-count\ndata: {"count":-1}',
      ': keep-alive',
    ];
    act(() => stream.send(`${countEvent(1)}${countEvent(2)}${ignored.join('\n\n')}\n\n`));
    expect(await screen.findByText('count 2')).toBeInTheDocument();
    expect(setData.mock.calls.map((call) => call[1])).toEqual([
      { count: 4 },
      { count: 9 },
      { count: 2 },
    ]);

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
    let older: Promise<void> = Promise.resolve();
    act(() => {
      older = client.invalidateQueries({ queryKey: COUNT_KEY });
    });
    await waitFor(() => expect(started).toBe(true));
    act(() => stream.count(6));
    expect(await screen.findByText('count 6')).toBeInTheDocument();
    // The older request is over for the app before the count is read again.
    await act(async () => {
      release();
      await older;
    });
    expect(screen.getByText('count 6')).toBeInTheDocument();
  });

  it('AC-002.3 keeps a stream count that arrives before the first REST answer', async () => {
    const stream = openStream();
    stubStream([stream.response]);
    let release: () => void = () => undefined;
    let asked = false;
    let answered = false;
    server.use(
      http.get('*/api/v1/notifications/unread-count', async () => {
        asked = true;
        await new Promise<void>((resolve) => {
          release = resolve;
        });
        answered = true;
        return HttpResponse.json({ count: 3 });
      }),
    );
    const client = testClient();
    mount(
      client,
      <>
        <CountOnly />
        <Streamer />
      </>,
    );
    await waitFor(() => expect(asked).toBe(true));
    expect(screen.getByText('no count')).toBeInTheDocument();

    act(() => stream.count(6));
    expect(await screen.findByText('count 6')).toBeInTheDocument();

    release();
    await waitFor(() => expect(answered).toBe(true));
    await waitFor(() => expect(client.isFetching({ queryKey: COUNT_KEY })).toBe(0));
    expect(screen.getByText('count 6')).toBeInTheDocument();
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

  it('AC-002.9 AC-002.10 retries with capped backoff, sends the background header on every handshake, applies a fresh snapshot and stops on unmount', async () => {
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
    const view = mount(client, <Streamer />);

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
    for (const call of calls) {
      const headers = new Headers(call.init?.headers);
      expect(headers.get('X-TSolve-Background')).toBe('1');
      expect(headers.get('Accept')).toBe('text/event-stream');
      expect(call.init?.credentials).toBe('include');
    }

    // A reconnect that is waiting when the shell goes away never happens.
    await act(async () => {
      closing.close();
      await vi.advanceTimersByTimeAsync(0);
    });
    view.unmount();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(60_000);
    });
    expect(calls).toHaveLength(9);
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
    expect((await screen.findAllByText(msg('MSG07'))).length).toBeGreaterThan(0);
  });
});
