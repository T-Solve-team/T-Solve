// Runs before every test file (vite.config.ts → test.setupFiles).
import '@testing-library/jest-dom/vitest';
import { act, cleanup, configure } from '@testing-library/react';
import type { SetupServer } from 'msw/node';

// BUG-202, BUG-239, BUG-262, BUG-310, BUG-375 – BUG-381, BUG-385: under full-suite load (or with mvn verify running)
// a findBy / waitFor misses its 1 s default although the screen is right a moment later. 5 s waits only on a real
// failure; testTimeout in vite.config.ts is raised with it.
configure({ asyncUtilTimeout: 5_000 });

// The app modules are imported inside beforeAll, never at the top of this file. Vitest caches what a setup file
// imports, and a test file's vi.mock() does not reach modules that are already cached: a test that mocks
// '@/shared/lib/navigate' would otherwise never see its mock used by shared/auth. The references are kept, so a
// test that calls vi.resetModules() still resets the instances this file started.
type AppModules = {
  resetMockData: () => void;
  resetSiteState: () => void;
  dismissAcknowledgement: (code: 'MSG07' | 'MSG10') => void;
  server: {
    listen: (options: { onUnhandledFrame: 'error' }) => void;
    resetHandlers: () => void;
    close: () => void;
  };
};
let app: AppModules | undefined;

// jsdom lacks these browser APIs; antd uses them for responsive layout and measuring.
if (!window.matchMedia) {
  window.matchMedia = (query: string): MediaQueryList => ({
    matches: false,
    media: query,
    onchange: null,
    addListener: () => undefined,
    removeListener: () => undefined,
    addEventListener: () => undefined,
    removeEventListener: () => undefined,
    dispatchEvent: () => false,
  });
}

if (!window.ResizeObserver) {
  window.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
}

// BUG-116: Node 24's fetch (undici 7) builds and parses forms with the global File, which jsdom replaces, so an
// upload is rejected (UND_ERR_REQ_CONTENT_LENGTH_MISMATCH → MSG06) and request.formData() throws. Node 22 only loses
// the file name. Tests use Node's File and FormData, like the fetch they call. An empty urlencoded body gives a
// FormData of Node's: no Node module exports that class.
globalThis.File = (await vi.importActual<{ File: typeof File }>('node:buffer')).File;
globalThis.FormData = (
  await new Response('', {
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
  }).formData()
).constructor as typeof FormData;

// BUG-112: antd leaves timers running after a component unmounts (Upload's list item waits 300 ms, rc-util's
// useDelayState has no cleanup). One that fires after jsdom is torn down sets React state, and React's "window is not
// defined" fails the whole run although every test passed. So the last afterAll below cancels what a file left.
const nativeSetTimeout = globalThis.setTimeout;
const nativeClearTimeout = globalThis.clearTimeout;
const runningTimers = new Set<ReturnType<typeof setTimeout>>();
globalThis.setTimeout = ((
  callback: (...args: unknown[]) => void,
  delay?: number,
  ...args: unknown[]
) => {
  const timer = nativeSetTimeout(() => {
    runningTimers.delete(timer);
    callback(...args);
  }, delay);
  runningTimers.add(timer);
  return timer;
}) as typeof setTimeout;

const FETCH_ID = 'x-test-fetch-id';

/**
 * BUG-080: MSW 3 mocks Node's fetch at the socket level. Aborting a fetch while its handler runs (a page unmounted
 * at the end of a test) tears down the mocked socket; the new sockets undici then opens are sometimes passed
 * through to the real localhost:3000 under load, so a later request fails with ECONNREFUSED → MSG06. Once MSW has
 * started a request, an abort only rejects the caller (with the same AbortError) and the mocked exchange finishes,
 * so the socket stays in the keep-alive pool. A request MSW has not seen yet is still cancelled as fetch would.
 */
function keepStartedExchangesMocked(
  mockedFetch: typeof fetch,
  events: SetupServer['events'],
): typeof fetch {
  const started = new Set<string>();
  const onStart = ({ request }: { request: Request }) => {
    const id = request.headers.get(FETCH_ID);
    if (id) started.add(id);
  };
  let lastId = 0;
  return (input, init) => {
    const signal = init?.signal;
    // shortcut: http.ts passes a URL string; a Request input (with its own headers and signal) is left as it is.
    if (!signal || input instanceof Request) return mockedFetch(input, init);
    // The reason is the DOMException AbortError that fetch itself throws (http.ts tells it apart).
    const abortError = () => signal.reason as Error;
    if (signal.aborted) return Promise.reject(abortError());
    // Subscribe again on every call: a test file may call server.events.removeAllListeners().
    events.removeListener('request:start', onStart);
    events.on('request:start', onStart);
    lastId += 1;
    const id = String(lastId);
    const headers = new Headers(init.headers);
    headers.set(FETCH_ID, id);
    const inner = new AbortController();
    return new Promise((resolve, reject) => {
      const onAbort = () => {
        reject(abortError());
        if (!started.has(id)) inner.abort(signal.reason);
      };
      const settle = () => {
        signal.removeEventListener('abort', onAbort);
        started.delete(id);
      };
      signal.addEventListener('abort', onAbort, { once: true });
      mockedFetch(input, { ...init, headers, signal: inner.signal }).then(
        (response) => {
          settle();
          if (signal.aborted) void response.arrayBuffer().catch(() => undefined);
          else resolve(response);
        },
        (error: Error) => {
          settle();
          reject(error);
        },
      );
    });
  };
}

// Every request is answered by the same MSW handlers as mock mode (guideline 10). A request with no handler
// fails the test, so a missing mock is found at once.
beforeAll(async () => {
  const [{ resetMockData }, { server }, { resetSiteState }, { dismissAcknowledgement }] =
    await Promise.all([
      import('@/mocks/handlers'),
      import('@/mocks/server'),
      import('@/shared/api'),
      // A test's message mock may omit the dialog API.
      vi.importActual<Pick<AppModules, 'dismissAcknowledgement'>>('@/shared/messages'),
    ]);
  app = { resetMockData, resetSiteState, dismissAcknowledgement, server };
  server.listen({ onUnhandledFrame: 'error' });
  globalThis.fetch = keepStartedExchangesMocked(globalThis.fetch, server.events);
});
afterEach(async () => {
  // BUG-009: dismiss while mounted, then unmount before handleUnauthorized resumes so guards cannot redirect.
  act(() => {
    app?.dismissAcknowledgement('MSG07');
    app?.dismissAcknowledgement('MSG10');
  });
  cleanup();
  // Let resetSession finish cancelling queries on the old client even when the test uses fake timers.
  await new Promise<void>((resolve) => nativeSetTimeout(resolve, 0));
  app?.server.resetHandlers();
  app?.resetMockData();
  // The site state is module state: MSG119 / MSG120 / MSG123 of one test must not reach the next (AC-011.6).
  app?.resetSiteState();
});
afterAll(() => {
  app?.server.close();
  runningTimers.forEach((timer) => nativeClearTimeout(timer));
});

beforeEach(() => {
  window.localStorage.clear();
});
