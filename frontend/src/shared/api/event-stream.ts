import { httpStream } from './http';

export type StreamEvent = { event: string; data: string };

export type EventStreamOptions = {
  /** Aborting it closes the stream; `readEventStream` then resolves. */
  signal: AbortSignal;
  /** Called once the server has answered 2xx, before the first event. */
  onOpen?: () => void;
  onEvent: (event: StreamEvent) => void;
};

/** The next complete line of `buffer` and the rest, or null. A "\r" at the very end may be half a "\r\n". */
function takeLine(buffer: string): [line: string, rest: string] | null {
  const end = /\r\n|\n|\r/.exec(buffer);
  if (!end) return null;
  if (end[0] === '\r' && end.index + 1 === buffer.length) return null;
  return [buffer.slice(0, end.index), buffer.slice(end.index + end[0].length)];
}

/**
 * Reads a `text/event-stream` over fetch (`httpStream`) and calls `onEvent` for every event; comment lines are
 * skipped. Resolves when the stream ends or is aborted; rejects with ApiError when the request fails.
 */
export async function readEventStream(url: string, options: EventStreamOptions): Promise<void> {
  const { signal, onOpen, onEvent } = options;
  const response = await httpStream(url, { signal });
  const reader = response.body?.getReader();
  if (signal.aborted) return;
  onOpen?.();
  if (!reader) return;
  // Aborting the fetch signal is what closes the connection; here it only ends the loop, so a body that is read
  // late (a mocked exchange that keeps running, see src/test/setup.ts) is never cancelled half way.
  let stop: () => void = () => undefined;
  const aborted = new Promise<{ done: true; value: undefined }>((resolve) => {
    stop = () => resolve({ done: true, value: undefined });
    signal.addEventListener('abort', stop, { once: true });
  });

  const decoder = new TextDecoder();
  let buffer = '';
  let name = '';
  let data: string[] = [];
  const handle = (line: string) => {
    if (line === '') {
      if (data.length > 0) onEvent({ event: name || 'message', data: data.join('\n') });
      name = '';
      data = [];
      return;
    }
    if (line.startsWith(':')) return;
    const colon = line.indexOf(':');
    const field = colon < 0 ? line : line.slice(0, colon);
    const raw = colon < 0 ? '' : line.slice(colon + 1);
    const value = raw.startsWith(' ') ? raw.slice(1) : raw;
    if (field === 'event') name = value;
    else if (field === 'data') data.push(value);
  };

  try {
    for (;;) {
      let chunk: ReadableStreamReadResult<Uint8Array>;
      try {
        chunk = await Promise.race([reader.read(), aborted]);
      } catch (error) {
        if (signal.aborted) return;
        throw error;
      }
      if (chunk.done) return;
      buffer += decoder.decode(chunk.value, { stream: true });
      for (let next = takeLine(buffer); next; next = takeLine(buffer)) {
        buffer = next[1];
        handle(next[0]);
      }
    }
  } finally {
    signal.removeEventListener('abort', stop);
  }
}
