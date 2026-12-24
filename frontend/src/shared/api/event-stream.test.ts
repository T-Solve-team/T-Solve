import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { isApiError } from './errors';
import { readEventStream, type StreamEvent } from './event-stream';
import { getSiteStatus } from './site-state';

const encoder = new TextEncoder();
const STREAM_INIT = { status: 200, headers: { 'Content-Type': 'text/event-stream' } };

function serve(chunks: string[], status = 200) {
  server.use(
    http.get('*/api/v1/test-stream', ({ request }) => {
      seen.push(request.headers);
      const body = new ReadableStream<Uint8Array>({
        start(controller) {
          for (const chunk of chunks) controller.enqueue(encoder.encode(chunk));
          controller.close();
        },
      });
      return new HttpResponse(body, { status, headers: { 'Content-Type': 'text/event-stream' } });
    }),
  );
}

let seen: Headers[] = [];
beforeEach(() => {
  seen = [];
});

describe('readEventStream', () => {
  it('AC-002.7 AC-002.10 sends stream headers, calls onOpen once, parses named, unnamed, chunked, CRLF, no-colon and compact events and skips comments and unknown fields', async () => {
    serve([
      ': hello\n\nid: 7\nretry: 1000\nevent: unread-count\ndata: {"count":3}\n\n',
      'data: a\ndata:b\ndata\n\n',
      'event: unread-co',
      'unt\r\nda',
      'ta: {"count":1}\r',
      '\n\r\n',
      ': 25 s\n\n',
    ]);
    const order: string[] = [];
    const events: StreamEvent[] = [];

    await readEventStream('/api/v1/test-stream', {
      signal: new AbortController().signal,
      onOpen: () => order.push('open'),
      onEvent: (event) => {
        order.push(event.event);
        events.push(event);
      },
    });

    expect(seen[0]?.get('X-TSolve-Background')).toBe('1');
    expect(seen[0]?.get('Accept')).toBe('text/event-stream');
    expect(order[0]).toBe('open');
    expect(order.filter((item) => item === 'open')).toHaveLength(1);
    expect(events).toEqual([
      { event: 'unread-count', data: '{"count":3}' },
      { event: 'message', data: 'a\nb\n' },
      { event: 'unread-count', data: '{"count":1}' },
    ]);
  });

  it('AC-002.7 resolves cleanly on an empty body or when aborted while streaming', async () => {
    const onOpenEmpty = vi.fn();
    server.use(http.get('*/api/v1/test-stream', () => new HttpResponse(null, STREAM_INIT)));
    await expect(
      readEventStream('/api/v1/test-stream', {
        signal: new AbortController().signal,
        onOpen: onOpenEmpty,
        onEvent: () => undefined,
      }),
    ).resolves.toBeUndefined();
    expect(onOpenEmpty).toHaveBeenCalledOnce();

    const controller = new AbortController();
    const received: StreamEvent[] = [];
    server.use(
      http.get('*/api/v1/test-stream', () => {
        const body = new ReadableStream<Uint8Array>({
          start(stream) {
            stream.enqueue(encoder.encode('data: first\n\n'));
          },
        });
        return new HttpResponse(body, STREAM_INIT);
      }),
    );
    await expect(
      readEventStream('/api/v1/test-stream', {
        signal: controller.signal,
        onEvent: (event) => {
          received.push(event);
          controller.abort();
        },
      }),
    ).resolves.toBeUndefined();
    expect(received).toEqual([{ event: 'message', data: 'first' }]);
  });

  it('AC-002.9 AC-002.10 rejects with ApiError on a non-2xx answer or a network failure', async () => {
    server.use(
      http.get(
        '*/api/v1/test-stream',
        () =>
          new HttpResponse(JSON.stringify({ status: 401, code: 'MSG123' }), {
            status: 401,
            headers: { 'Content-Type': 'application/problem+json' },
          }),
      ),
    );
    const httpError = await readEventStream('/api/v1/test-stream', {
      signal: new AbortController().signal,
      onEvent: () => undefined,
    }).catch((caught: unknown) => caught);
    expect(isApiError(httpError) && [httpError.status, httpError.code]).toEqual([401, 'MSG123']);
    expect(getSiteStatus().foreignSession).toBe(true);

    server.use(http.get('*/api/v1/test-stream', () => HttpResponse.error()));
    const networkError = await readEventStream('/api/v1/test-stream', {
      signal: new AbortController().signal,
      onEvent: () => undefined,
    }).catch((caught: unknown) => caught);
    expect(isApiError(networkError) && networkError.status).toBe(0);
  });
});
