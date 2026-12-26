export function withMockActivation(originalFetch: typeof fetch): typeof fetch {
  return async (...args) => {
    const [input, init] = args;
    const serviceWorker = navigator.serviceWorker;
    const controller = serviceWorker?.controller;
    const signal = init?.signal;
    if (!controller || signal?.aborted) return originalFetch(...args);

    const url = new URL(input instanceof Request ? input.url : input, document.baseURI);
    if (url.pathname.includes('/api/')) {
      await new Promise<void>((resolve) => {
        function finish() {
          serviceWorker.removeEventListener('message', onMessage);
          signal?.removeEventListener('abort', finish);
          resolve();
        }
        function onMessage(event: MessageEvent<{ type?: string }>) {
          if (event.source && event.source !== controller) return;
          if (event.data?.type === 'MOCKING_ENABLED') finish();
        }
        serviceWorker.addEventListener('message', onMessage);
        signal?.addEventListener('abort', finish);
        controller.postMessage('MOCK_ACTIVATE');
      });
    }
    return originalFetch(...args);
  };
}
