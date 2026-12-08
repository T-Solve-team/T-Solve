import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { isApiError } from './errors';
import { readEventStream, type StreamEvent } from './event-stream';
import { getSiteStatus } from './site-state';

const encoder = new TextEncoder();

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

async function read(chunks: string[]): Promise<StreamEvent[]> {
  serve(chunks);
  const events: StreamEvent[] = [];
  await readEventStream('/api/v1/test-stream', {
    signal: new AbortController().signal,
    onEvent: (event) => events.push(event),
  });
  return events;
}

describe('readEventStream', () => {
  it('AC-002.10 sends the background header and asks for an event stream', async () => {
    await read([]);
    expect(seen[0]?.get('X-TSolve-Background')).toBe('1');
    expect(seen[0]?.get('Accept')).toBe('text/event-stream');
  });

  it('AC-002.7 reads named events, joins data lines and skips comment lines', async () => {
    expect(
      await read([
        ': hello\n\nevent: unread-count\ndata: {"count":3}\n\n',
        'data: a\ndata: b\n\n',
        ': 25 s\n\n',
      ]),
    ).toEqual([
      { event: 'unread-count', data: '{"count":3}' },
      { event: 'message', data: 'a\nb' },
    ]);
  });

  it('AC-002.7 reads an event cut into pieces and CRLF line ends', async () => {
    expect(await read(['event: unread-co', 'unt\r\nda', 'ta: {"count":1}\r', '\n\r\n'])).toEqual([
      { event: 'unread-count', data: '{"count":1}' },
    ]);
  });

  it('AC-002.10 rejects with the ApiError of a non-2xx answer', async () => {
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
    const error = await readEventStream('/api/v1/test-stream', {
      signal: new AbortController().signal,
      onEvent: () => undefined,
    }).catch((caught: unknown) => caught);
    expect(isApiError(error) && [error.status, error.code]).toEqual([401, 'MSG123']);
    expect(getSiteStatus().foreignSession).toBe(true);
  });

  it('AC-002.9 rejects with a network ApiError when the request fails', async () => {
    server.use(http.get('*/api/v1/test-stream', () => HttpResponse.error()));
    const error = await readEventStream('/api/v1/test-stream', {
      signal: new AbortController().signal,
      onEvent: () => undefined,
    }).catch((caught: unknown) => caught);
    expect(isApiError(error) && error.status).toBe(0);
  });
});
