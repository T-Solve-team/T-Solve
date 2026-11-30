import { getGetWikiDocumentUrl, useGetWikiDocument } from '@/shared/api';
import { refetchWhileIndexing } from '../indexStatus';

export function useWikiDocument(documentId: string) {
  return useGetWikiDocument(documentId, {
    query: { enabled: documentId !== '', refetchInterval: refetchWhileIndexing },
  });
}

/** Browser download keeps the session cookie and streams the original file (W19, Task 6). */
export function wikiDocumentFileUrl(documentId: string): string {
  return `${getGetWikiDocumentUrl(documentId)}/file`;
}
