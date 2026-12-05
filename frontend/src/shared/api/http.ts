import { BACKGROUND_HEADER, isBackground } from './background';
import { ApiError, apiErrorFromResponse } from './errors';
import { noteFailedResponse } from './site-state';

/**
 * The ONLY place that calls `fetch` (guideline 06 §2). orval's generated functions call it as
 * `http<T>(url, init)` — `url` is the path from the spec (e.g. `/api/v1/me`).
 * - sends the request to the page's own origin (a relative path: the Vite proxy in dev, Caddy in production), so
 *   the Host of the page decides the Workspace (AC-011.1); it adds no Workspace, site or domain header;
 * - sends the session cookie;
 * - sends the decoded `XSRF-TOKEN` cookie as `X-XSRF-TOKEN` on unsafe methods unless the caller set it
 *   (be-foundation AC-002.11);
 * - adds `X-TSolve-Background: 1` for a request marked as background (AC-012.6);
 * - returns parsed JSON, text, or a Blob by media type (undefined for 204 and for an empty body);
 * - rejects with ApiError for every non-2xx response and for network errors; MSG119 / MSG120 / 401 MSG123 are
 *   also noted in the site state (site-state.ts).
 */
export async function http<T>(url: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  if (!headers.has('Accept')) headers.set('Accept', 'application/json');
  if (isBackground(init.signal)) headers.set(BACKGROUND_HEADER, '1');
  if (
    !['GET', 'HEAD', 'OPTIONS', 'TRACE'].includes((init.method ?? 'GET').toUpperCase()) &&
    !headers.has('X-XSRF-TOKEN') &&
    typeof document !== 'undefined'
  ) {
    const token = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]*)/)?.[1];
    if (token !== undefined) headers.set('X-XSRF-TOKEN', decodeURIComponent(token));
  }

  let response: Response;
  try {
    response = await fetch(url, {
      ...init,
      headers,
      credentials: 'include',
    });
  } catch (error) {
    // Aborted by TanStack Query (unmount, new key): not an error the user should see.
    if (error instanceof DOMException && error.name === 'AbortError') throw error;
    throw new ApiError({ status: 0, code: 'MSG06', detail: 'Network error' });
  }

  const body = await readBody(response);
  if (!response.ok) {
    const error = apiErrorFromResponse(response.status, body);
    noteFailedResponse(error.status, error.code);
    throw error;
  }
  return body as T;
}

async function readBody(response: Response): Promise<unknown> {
  if (response.status === 204) return undefined;
  const type = response.headers.get('Content-Type')?.split(';', 1)[0]?.trim().toLowerCase();
  if (type === 'application/json' || type?.endsWith('+json')) {
    try {
      const body: unknown = await response.json();
      return body;
    } catch (error) {
      if (error instanceof SyntaxError) return undefined;
      throw error;
    }
  }
  if (type?.startsWith('text/')) return (await response.text()) || undefined;
  const blob = await response.blob();
  // A body-less 200/201 (no Content-Type) stays undefined for Promise<void> endpoints.
  return type === undefined && blob.size === 0 ? undefined : blob;
}

/** Read by orval: the error type of every generated hook is ApiError (whatever the spec declares). */
export type ErrorType<_Error> = ApiError;
