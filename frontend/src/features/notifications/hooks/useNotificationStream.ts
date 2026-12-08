import { useQueryClient, type QueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import {
  getGetUnreadNotificationCountQueryKey,
  getListNotificationsQueryKey,
  isApiError,
  readEventStream,
  reportApiError,
  type StreamEvent,
} from '@/shared/api';

const STREAM_URL = '/api/v1/notifications/stream';
const UNREAD_COUNT_EVENT = 'unread-count';
/** The wait before the first reconnect, doubled after each failure up to the cap (AC-002.9). */
export const RECONNECT_FIRST_MS = 3_000;
export const RECONNECT_MAX_MS = 60_000;

/** The count of an `unread-count` event, or null when the event is not one or its data is not `{count}`. */
function parseCount(event: StreamEvent): number | null {
  if (event.event !== UNREAD_COUNT_EVENT) return null;
  try {
    const body: unknown = JSON.parse(event.data);
    if (typeof body !== 'object' || body === null || !('count' in body)) return null;
    const { count } = body;
    return typeof count === 'number' && Number.isInteger(count) && count >= 0 ? count : null;
  } catch {
    return null;
  }
}

/**
 * Keeps one unread-count stream open for the signed-in shell (AC-002.3, AC-002.5, AC-002.9, AC-002.10).
 * - Every count it receives replaces the badge's count and reloads the open dropdown and list. A REST count still
 *   on its way is cancelled first, so an older answer never overwrites the stream.
 * - When the stream connects, a count request that failed is asked for again; no message is shown.
 * - When it closes or fails it opens again after 3 s, then doubling waits up to 60 s, without a message. The wait
 *   starts over once a connection has delivered a count.
 * - A 401 from the stream request itself stops it for good and goes to the app's signed-out handling.
 */
export function useNotificationStream(): void {
  const queryClient = useQueryClient();

  useEffect(() => {
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout> | undefined;
    let failures = 0;
    const latest = { count: 0 };

    const connect = async () => {
      try {
        await readEventStream(STREAM_URL, {
          signal: controller.signal,
          onOpen: () => retryFailedCount(queryClient),
          onEvent: (event) => {
            const count = parseCount(event);
            if (count === null) return;
            failures = 0;
            void applyCount(queryClient, count, latest);
          },
        });
      } catch (error) {
        if (controller.signal.aborted) return;
        if (isApiError(error) && error.status === 401) {
          reportApiError(queryClient, error);
          return;
        }
      }
      if (controller.signal.aborted) return;
      const wait = Math.min(RECONNECT_FIRST_MS * 2 ** failures, RECONNECT_MAX_MS);
      failures += 1;
      timer = setTimeout(() => void connect(), wait);
    };

    void connect();
    return () => {
      controller.abort();
      clearTimeout(timer);
    };
  }, [queryClient]);
}

function retryFailedCount(queryClient: QueryClient): void {
  const key = getGetUnreadNotificationCountQueryKey();
  if (queryClient.getQueryState(key)?.status === 'error') {
    void queryClient.invalidateQueries({ queryKey: key });
  }
}

async function applyCount(
  queryClient: QueryClient,
  count: number,
  latest: { count: number },
): Promise<void> {
  const key = getGetUnreadNotificationCountQueryKey();
  latest.count = count;
  await queryClient.cancelQueries({ queryKey: key, exact: true });
  // A newer event may have arrived while the cancel settled: it applies itself.
  if (latest.count === count) queryClient.setQueryData(key, { count });
  void queryClient.invalidateQueries({ queryKey: getListNotificationsQueryKey() });
}
