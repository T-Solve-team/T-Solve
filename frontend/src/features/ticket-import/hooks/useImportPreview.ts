import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef } from 'react';
import {
  getGetImportPreviewQueryKey,
  getGetImportPreviewRowQueryKey,
  getGetImportPreviewRowsQueryKey,
  getImportPreviewRows,
  getListImportDraftsQueryKey,
  useConfirmImport,
  useFillImportPreviewSolution,
  useGetImportPreview,
  useGetImportPreviewRow,
  useGetImportPreviewRows,
  usePublishImportPreviewRow,
  useRemoveImportPreviewRows,
  useSaveImportDraft,
} from '@/shared/api';
import { PAGE_SIZE } from '@/shared/lib';
import { isMsgCode, showAcknowledgement, showMessage } from '@/shared/messages';
import { SECTIONS } from '../lib/import-row';

/** How often the Summary and the rows are read again while AI fill runs (AC-019.2). */
export const AI_FILL_POLL_MS = 5_000;

/** The Summary. It follows a running AI fill; when the run ends, the Summary and the rows are read once more (AC-019.3). */
export function useImportPreview(previewId: number) {
  const queryClient = useQueryClient();
  const preview = useGetImportPreview(previewId, {
    query: {
      refetchInterval: ({ state }) =>
        state.data?.aiFill?.status === 'RUNNING' ? AI_FILL_POLL_MS : false,
    },
  });
  const isAiFillRunning = preview.data?.aiFill?.status === 'RUNNING';
  const wasAiFillRunning = useRef(false);
  useEffect(() => {
    if (wasAiFillRunning.current && !isAiFillRunning) {
      void queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(previewId) });
      void queryClient.invalidateQueries({ queryKey: getGetImportPreviewRowsQueryKey(previewId) });
    }
    wasAiFillRunning.current = isAiFillRunning;
  }, [isAiFillRunning, previewId, queryClient]);
  return preview;
}

/** One page of the preview's rows, 20 per page; `page` counts from 1 like the table. */
export function useImportPreviewRows(previewId: number, page: number, isAiFillRunning: boolean) {
  return useGetImportPreviewRows(
    previewId,
    { page: page - 1, size: PAGE_SIZE },
    { query: { refetchInterval: isAiFillRunning ? AI_FILL_POLL_MS : false } },
  );
}

/**
 * One row for its popup. Read again each time the popup opens, because AI fill can have drafted the row since, and
 * never by itself while it is open: the fields keep what they started with. Reading an AI-drafted row marks it opened
 * (AC-018.13), so the Summary and the rows are then read again.
 */
export function useImportPreviewRow(previewId: number, rowNo: number) {
  const queryClient = useQueryClient();
  const row = useGetImportPreviewRow(previewId, rowNo, {
    query: { gcTime: 0, staleTime: Infinity },
  });
  const isAiDrafted = row.data?.aiDrafted === true;
  useEffect(() => {
    if (!isAiDrafted) return;
    void queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(previewId) });
    void queryClient.invalidateQueries({ queryKey: getGetImportPreviewRowsQueryKey(previewId) });
  }, [isAiDrafted, previewId, rowNo, queryClient]);
  return row;
}

/** Remove (AC-009.3): refetches the Summary and every page of rows. Errors: global toast. */
export function useRemovePreviewRows(previewId: number) {
  const queryClient = useQueryClient();
  return useRemoveImportPreviewRows({
    mutation: {
      onSuccess: () =>
        Promise.all([
          queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(previewId) }),
          // Without params the key is the prefix of every page's key.
          queryClient.invalidateQueries({ queryKey: getGetImportPreviewRowsQueryKey(previewId) }),
        ]),
    },
  });
}

/** The most rows the backend gives in one page. */
const MAX_PAGE_SIZE = 100;

/**
 * How many of the selected rows hold text that Fill solution replaces, for MSG36: a Solution (AC-015.5) or an
 * incomplete AI draft (AC-019.9). Read from the backend, not the cache: AI fill can have drafted a row on a page that
 * is not shown (BUG-494). The popup handles its own errors.
 */
export function useCountSolutions(previewId: number) {
  return useMutation({
    meta: { handlesOwnErrors: true },
    mutationFn: async (rowNumbers: number[]) => {
      const selected = new Set(rowNumbers);
      const found = new Set<number>();
      // Rows are ordered by number, so row n is never after position n.
      const pages = Math.ceil(Math.max(...rowNumbers) / MAX_PAGE_SIZE);
      for (let page = 0; page < pages; page += 1) {
        const rows = await getImportPreviewRows(previewId, { page, size: MAX_PAGE_SIZE });
        for (const row of rows.content) {
          const hasDraft = row.aiDrafted && SECTIONS.some(([, field]) => row[field]);
          if (selected.has(row.rowNo) && (row.status === 'VALID' || hasDraft)) found.add(row.rowNo);
        }
      }
      return found.size;
    },
  });
}

/**
 * Fill solution (AC-015.2): refetches the Summary and every page of rows. The popup handles its own errors, so a
 * rejected Solution stays in the form (AC-015.3).
 */
export function useFillPreviewSolution(previewId: number) {
  const queryClient = useQueryClient();
  return useFillImportPreviewSolution({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSuccess: (_, { data }) =>
        Promise.all([
          queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(previewId) }),
          queryClient.invalidateQueries({ queryKey: getGetImportPreviewRowsQueryKey(previewId) }),
          // The popup reads one row: a saved row shows its Solution when opened again.
          ...data.rowNumbers.map((rowNo) =>
            queryClient.invalidateQueries({
              queryKey: getGetImportPreviewRowQueryKey(previewId, rowNo),
            }),
          ),
        ]),
    },
  });
}

/**
 * Apply & publish (AC-017.9): MSG32, then the Summary, every page of rows and the Drafts list (its row count) are
 * read again — the row has left the preview (BUG-351). The popup handles its own errors and keeps what was written
 * (AC-017.10). A 404 also reads the preview again: only a preview that is gone makes a Jira page leave (BUG-350).
 */
export function usePublishPreviewRow(previewId: number) {
  const queryClient = useQueryClient();
  const refresh = () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(previewId) }),
      queryClient.invalidateQueries({ queryKey: getGetImportPreviewRowsQueryKey(previewId) }),
    ]);
  return usePublishImportPreviewRow({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSuccess: ({ created, skipped }) => {
        showMessage('MSG32', { created, skipped });
        return Promise.all([
          refresh(),
          queryClient.invalidateQueries({ queryKey: getListImportDraftsQueryKey() }),
        ]);
      },
      onError: (error) => (error.status === 404 ? refresh() : undefined),
    },
  });
}

/**
 * Confirm / Finish (AC-009.6, AC-009.7): MSG32 on success, and for Jira MSG38 with the skipped issues, which stays
 * until the user closes it (AC-003.2); the page shows the error and stays.
 */
export function useConfirmPreview() {
  return useConfirmImport({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSuccess: ({ created, skipped, notice }) => {
        showMessage('MSG32', { created, skipped });
        if (notice && isMsgCode(notice.code)) void showAcknowledgement(notice.code, notice.params);
      },
    },
  });
}

/** Save as draft of a Jira preview (AC-004.1): MSG41; the Summary and the Drafts list are read again. Errors: global toast. */
export function useSaveDraft(previewId: number) {
  const queryClient = useQueryClient();
  return useSaveImportDraft({
    mutation: {
      onSuccess: () => {
        showMessage('MSG41');
        return Promise.all([
          queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(previewId) }),
          queryClient.invalidateQueries({ queryKey: getListImportDraftsQueryKey() }),
        ]);
      },
    },
  });
}
