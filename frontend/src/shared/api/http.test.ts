import { http as mock, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  downloadWikiDocumentFile,
  getDownloadWikiDocumentFileUrl,
  markBackground,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { env } from '@/shared/config/env';
import { ApiError } from './errors';
import { http, httpStream } from './http';

const URL = '/api/v1/test-endpoint';
const BACKGROUND = 'X-TSolve-Background';

/** Answers `URL` (any method) with an empty JSON body and keeps every request it received. */
function captureRequests(): Request[] {
  const requests: Request[] = [];
  server.use(
    mock.all(`*${URL}`, ({ request }) => {
      requests.push(request.clone());
      return HttpResponse.json({});
    }),
  );
  return requests;
}

async function failureOf(promise: Promise<unknown>): Promise<ApiError> {
  try {
    await promise;
  } catch (error) {
    if (error instanceof ApiError) return error;
    throw error;
  }
  throw new Error('Expected the request to fail');
}

describe('http (fetch wrapper)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('returns JSON, text, undefined for empty/invalid/204/201 responses, and preserves a caller Accept header (BUG-275)', async () => {
    server.use(mock.get(`*${URL}`, () => HttpResponse.json({ count: 3 })));
    await expect(http<{ count: number }>(URL)).resolves.toEqual({ count: 3 });

    server.use(mock.get(`*${URL}`, () => HttpResponse.text('hello')));
    await expect(http<string>(URL)).resolves.toBe('hello');

    server.use(mock.get(`*${URL}`, () => HttpResponse.text('')));
    await expect(http<string | undefined>(URL)).resolves.toBeUndefined();

    server.use(
      mock.get(
        `*${URL}`,
        () =>
          new HttpResponse('not-json', {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          }),
      ),
    );
    await expect(http(URL)).resolves.toBeUndefined();

    server.use(mock.post(`*${URL}`, () => new HttpResponse(null, { status: 201 })));
    await expect(http(URL, { method: 'POST' })).resolves.toBeUndefined();

    server.use(mock.post(`*${URL}`, () => new HttpResponse(null, { status: 204 })));
    await expect(http<void>(URL, { method: 'POST' })).resolves.toBeUndefined();

    const requests = captureRequests();
    await http(URL, { headers: { Accept: 'text/plain' } });
    expect(requests[0]?.headers.get('Accept')).toBe('text/plain');
  });

  it('AC-002.19 returns intact PDF bytes as a Blob for plain, parameterized and missing Content-Type (BUG-275)', async () => {
    const documentId = 'test-document';
    const bytes = new Uint8Array([0x25, 0x50, 0x44, 0x46, 0xff, 0x00, 0x80]);

    for (const contentType of [
      'application/pdf',
      'application/pdf; name="report.json.pdf"',
      undefined,
    ]) {
      const headers = contentType === undefined ? undefined : { 'Content-Type': contentType };
      server.use(
        mock.get(
          `*${getDownloadWikiDocumentFileUrl(documentId)}`,
          () => new HttpResponse(bytes, { headers }),
        ),
      );

      const body = await downloadWikiDocumentFile(documentId);

      expect(Object.prototype.toString.call(body), String(contentType)).toBe('[object Blob]');
      expect(new Uint8Array(await body.arrayBuffer()), String(contentType)).toEqual(bytes);
    }
  });

  it('maps Problem Details, status fallbacks, unknown codes and network failures to ApiError', async () => {
    server.use(
      mock.post(`*${URL}`, () =>
        problem(409, 'MSG49', {
          params: { department_name: 'IT' },
          fieldErrors: [{ field: 'jiraProjectKey', code: 'MSG49' }],
        }),
      ),
    );
    const coded = await failureOf(http(URL, { method: 'POST' }));
    expect(coded).toMatchObject({
      status: 409,
      code: 'MSG49',
      params: { department_name: 'IT' },
      fieldErrors: [{ field: 'jiraProjectKey', code: 'MSG49', params: {} }],
    });

    for (const [status, code] of [
      [401, 'MSG07'],
      [403, 'MSG08'],
      [500, 'MSG06'],
    ] as const) {
      server.use(mock.get(`*${URL}`, () => HttpResponse.text('Internal error', { status })));
      expect((await failureOf(http(URL))).code, String(status)).toBe(code);
    }

    server.use(
      mock.get(`*${URL}`, () =>
        HttpResponse.json({ status: 400, code: 'MSG999' }, { status: 400 }),
      ),
    );
    expect((await failureOf(http(URL))).code).toBe('MSG06');

    server.use(mock.get(`*${URL}`, () => HttpResponse.error()));
    const networkError = await failureOf(http(URL));
    expect(networkError).toMatchObject({ status: 0, code: 'MSG06' });
  });

  it('reports unreadable 503 and 200 responses as ApiError with MSG06 (BUG-395)', async () => {
    server.use(mock.get(`*${URL}`, () => HttpResponse.json({}, { status: 503 })));
    vi.spyOn(Response.prototype, 'json').mockRejectedValueOnce(
      new TypeError('Response body could not be read'),
    );
    expect(await failureOf(http(URL))).toMatchObject({
      status: 503,
      code: 'MSG06',
      fieldErrors: [],
    });

    server.use(mock.get(`*${URL}`, () => HttpResponse.json({})));
    vi.spyOn(Response.prototype, 'json').mockRejectedValueOnce(
      new TypeError('Response body could not be read'),
    );
    expect(await failureOf(http(URL))).toMatchObject({
      status: 0,
      code: 'MSG06',
      message: 'Network error',
    });
  });

  it('rethrows AbortError from fetch, body reading and httpStream, and allows httpStream with default options', async () => {
    const abortReason = new DOMException('Aborted', 'AbortError');
    const aborted = new AbortController();
    aborted.abort(abortReason);

    await expect(http(URL, { signal: aborted.signal })).rejects.toBe(abortReason);
    await expect(httpStream(URL, { signal: aborted.signal })).rejects.toBe(abortReason);

    server.use(mock.get(`*${URL}`, () => HttpResponse.json({})));
    vi.spyOn(Response.prototype, 'json').mockRejectedValueOnce(abortReason);
    await expect(http(URL)).rejects.toBe(abortReason);

    const requests = captureRequests();
    const response = await httpStream(URL);
    expect(response.ok).toBe(true);
    expect(requests[0]?.headers.get('Accept')).toBe('text/event-stream');
    expect(requests[0]?.headers.get(BACKGROUND)).toBe('1');
  });
});

describe('http and CSRF', () => {
  afterEach(() => {
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
  });

  it('sends X-XSRF-TOKEN from cookie on unsafe methods, skips safe methods and missing cookies, and keeps caller override (BUG-211)', async () => {
    document.cookie = 'XSRF-TOKEN=token%2Bwith%2Fencoding%3D; path=/';
    const unsafeRequests = captureRequests();
    const unsafeMethods = ['POST', 'PUT', 'PATCH', 'DELETE', 'post'];
    for (const method of unsafeMethods) await http(URL, { method });
    expect(unsafeRequests).toHaveLength(unsafeMethods.length);
    for (const request of unsafeRequests) {
      expect(request.headers.get('X-XSRF-TOKEN')).toBe('token+with/encoding=');
    }

    const safeRequests = captureRequests();
    await http(URL);
    await http(URL, { method: 'GET' });
    await http(URL, { method: 'get' });
    expect(safeRequests).toHaveLength(3);
    for (const request of safeRequests) expect(request.headers.has('X-XSRF-TOKEN')).toBe(false);

    const overrideRequests = captureRequests();
    await http(URL, { method: 'POST', headers: { 'x-xsrf-token': 'caller-token' } });
    expect(overrideRequests[0]?.headers.get('X-XSRF-TOKEN')).toBe('caller-token');

    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
    const noCookieRequests = captureRequests();
    await http(URL, { method: 'POST' });
    expect(noCookieRequests[0]?.headers.has('X-XSRF-TOKEN')).toBe(false);
  });
});

describe('http and the Workspace site', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
    vi.resetModules();
  });

  it('AC-011.1 AC-011.2 sends relative own-origin requests without apiBaseUrl or tenant headers and reads env flags', async () => {
    expect(Object.keys(env)).not.toContain('apiBaseUrl');
    expect(env.isDev).toBe(true);
    expect(env.baseDomain).toBe('tsolve.io.vn');

    // Even a build that still sets the removed variable must not send requests elsewhere.
    vi.stubEnv('VITE_API_BASE_URL', 'https://api.other.example');
    vi.resetModules();
    const { http: freshHttp } = await import('./http');
    const requests = captureRequests();

    await freshHttp(URL);
    await freshHttp(URL, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ ok: true }),
    });

    expect(requests).toHaveLength(2);
    const sent = new window.URL(requests[0]?.url ?? '');
    expect(sent.origin).toBe(window.location.origin);
    expect(sent.pathname).toBe(URL);
    for (const request of requests) {
      // `host` is the page's own host, set by the browser: it is what decides the Workspace (AC-011.1).
      const names = [...request.headers.keys()];
      expect(names.filter((name) => /workspace|site|domain|tenant/i.test(name))).toEqual([]);
    }
  });

  it('AC-012.6 AC-012.7 adds X-TSolve-Background: 1 only when the signal is marked background', async () => {
    const requests = captureRequests();
    const controller = new AbortController();

    markBackground(controller.signal);
    await http(URL, { signal: controller.signal });
    await http(URL, { signal: new AbortController().signal });
    await http(URL);

    expect(requests).toHaveLength(3);
    expect(requests[0]?.headers.get(BACKGROUND)).toBe('1');
    expect(requests[1]?.headers.has(BACKGROUND)).toBe(false);
    expect(requests[2]?.headers.has(BACKGROUND)).toBe(false);
  });
});
