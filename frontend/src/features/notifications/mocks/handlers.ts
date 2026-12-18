import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type { NotificationPage } from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { notificationStore, resetNotificationState, unreadCount } from './state';

export const resetMockData = resetNotificationState;

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function wholeNumber(value: string | null, fallback: number, min: number, max: number) {
  if (value === null) return fallback;
  if (!/^\d+$/.test(value)) return null;
  const number = Number(value);
  return number >= min && number <= max ? number : null;
}

/**
 * MSW mock handlers of the "notifications" feature (guideline 10 §5): the signed-in Account's list, unread count and
 * the two read endpoints, over the in-memory store of state.ts. Malformed paging is MSG06 (AC-003.8).
 */
export const handlers: HttpHandler[] = [
  http.get('*/api/v1/notifications/unread-count', async () => {
    await delay(MOCK_DELAY_MS);
    return HttpResponse.json({ count: unreadCount() });
  }),

  // The unread-count stream (AC-002.7): the current count at once, then silence until the client closes it.
  http.get('*/api/v1/notifications/stream', ({ request }) => {
    const body = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(
          new TextEncoder().encode(`event: unread-count\ndata: {"count":${unreadCount()}}\n\n`),
        );
        request.signal.addEventListener('abort', () => {
          try {
            controller.close();
          } catch {
            // already closed
          }
        });
      },
    });
    return new HttpResponse(body, { headers: { 'Content-Type': 'text/event-stream' } });
  }),

  http.post('*/api/v1/notifications/read-all', async () => {
    await delay(MOCK_DELAY_MS);
    const now = new Date().toISOString();
    let count = 0;
    for (const row of notificationStore.notifications) {
      if (row.readAt === null) {
        row.readAt = now;
        count += 1;
      }
    }
    return HttpResponse.json({ count });
  }),

  http.post('*/api/v1/notifications/:notificationId/read', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const id = String(params.notificationId);
    const row = UUID.test(id)
      ? notificationStore.notifications.find((n) => n.id === id)
      : undefined;
    if (!row) return problem(404, 'MSG04');
    row.readAt ??= new Date().toISOString();
    return new HttpResponse(null, { status: 204 });
  }),

  http.get('*/api/v1/notifications', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const url = new URL(request.url);
    const unread = url.searchParams.get('unread');
    const page = wholeNumber(url.searchParams.get('page'), 0, 0, Number.MAX_SAFE_INTEGER);
    const size = wholeNumber(url.searchParams.get('size'), 20, 1, 100);
    if (
      (unread !== null && unread !== 'true' && unread !== 'false') ||
      page === null ||
      size === null
    ) {
      return problem(400, 'MSG06');
    }
    const rows = [...notificationStore.notifications]
      .filter((row) => unread !== 'true' || row.readAt === null)
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id.localeCompare(a.id));
    const body: NotificationPage = {
      content: rows.slice(page * size, page * size + size).map((row) => ({ ...row })),
      page: {
        size,
        number: page,
        totalElements: rows.length,
        totalPages: Math.ceil(rows.length / size),
      },
    };
    return HttpResponse.json(body);
  }),
];
