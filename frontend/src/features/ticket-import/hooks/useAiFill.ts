import { useQueryClient } from '@tanstack/react-query';
import {
  getGetImportPreviewQueryKey,
  getGetImportPreviewRowsQueryKey,
  useStartImportPreviewAiFill,
  useStopImportPreviewAiFill,
} from '@/shared/api';

/**
 * Start and Stop of AI fill (AC-019.2, AC-019.4). The global handler shows the message of a rejected one; the
 * Summary is read again either way. `useImportPreview` follows the run and refreshes the rows when it ends.
 */
export function useAiFill(previewId: number) {
  const queryClient = useQueryClient();
  const refreshSummary = () =>
    queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(previewId) });
  const start = useStartImportPreviewAiFill({
    mutation: {
      onSuccess: () =>
        Promise.all([
          refreshSummary(),
          queryClient.invalidateQueries({ queryKey: getGetImportPreviewRowsQueryKey(previewId) }),
        ]),
      onError: refreshSummary,
    },
  });
  const stop = useStopImportPreviewAiFill({ mutation: { onSettled: refreshSummary } });
  return { start, stop };
}
