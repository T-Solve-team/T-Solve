import type { WikiIndexStatus } from '@/shared/api';
import type { StatusTagStatus } from '@/shared/ui';

export const indexStatusTags: Record<WikiIndexStatus, StatusTagStatus> = {
  PENDING: 'INDEXING',
  INDEXED: 'INDEXED',
  FAILED: 'INDEX_FAILED',
};

export const INDEX_POLL_MS = 3000;

type Indexed = { indexStatus: WikiIndexStatus };

/** The worker indexes after upload: poll while a shown document is still PENDING, then stop. */
export function refetchWhileIndexing(query: { state: { data?: Indexed | Indexed[] } }) {
  const data = query.state.data;
  const rows = data === undefined ? [] : Array.isArray(data) ? data : [data];
  return rows.some((row) => row.indexStatus === 'PENDING') ? INDEX_POLL_MS : false;
}
