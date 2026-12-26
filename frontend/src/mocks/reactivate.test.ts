import workerScript from 'msw/mockServiceWorker.js?raw';
import { withMockActivation } from './reactivate';

const { runInNewContext } = await vi.importActual<{
  runInNewContext: (code: string, context: object) => void;
}>('node:vm');

afterEach(() => {
  vi.unstubAllGlobals();
});

it('intercepts API requests after the browser restarts the worker (BUG-071)', async () => {
  const page = new EventTarget();
  const client = {
    id: 'page',
    postMessage(data: { type: string }, [port]: [MessagePort]) {
      page.dispatchEvent(new MessageEvent('message', { data }));
      const response = { type: 'MOCK_RESPONSE', data: { status: 204 } };
      port.postMessage(data.type === 'REQUEST' ? response : undefined);
      port.close();
    },
  };

  function startWorker() {
    const scope = new EventTarget();
    runInNewContext(workerScript, {
      addEventListener: scope.addEventListener.bind(scope),
      self: { clients: { get: () => client, matchAll: () => [client] } },
      crypto,
      MessageChannel,
      Response,
      Headers,
      fetch: () => Promise.resolve(new Response()),
    });
    return scope;
  }

  let worker = startWorker();
  const waitUntil = vi.fn<(task: Promise<void>) => void>();
  const controller = {
    postMessage(data: string) {
      worker.dispatchEvent(
        Object.assign(new Event('message'), { source: client, data, waitUntil }),
      );
    },
  };
  vi.stubGlobal('navigator', { serviceWorker: Object.assign(page, { controller }) });

  const respondWith = vi.fn<(response: Promise<Response>) => void>();
  const plainFetch: typeof fetch = (input, init) => {
    respondWith.mockClear();
    const request = new Request(input, init);
    worker.dispatchEvent(
      Object.assign(new Event('fetch'), { clientId: client.id, request, respondWith }),
    );
    return respondWith.mock.lastCall?.[0] ?? Promise.resolve(new Response());
  };
  const wrappedFetch = withMockActivation(plainFetch);
  const url = 'http://localhost/api/v1/users';

  controller.postMessage('MOCK_ACTIVATE');
  await waitUntil.mock.lastCall?.[0];
  await plainFetch(url);
  expect(respondWith).toHaveBeenCalledOnce();

  worker = startWorker();
  await plainFetch(url);
  expect(respondWith).not.toHaveBeenCalled();

  await wrappedFetch(url);
  expect(respondWith).toHaveBeenCalledOnce();
});
