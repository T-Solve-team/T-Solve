import { keepPreviousData, useQueryClient, type QueryClient } from '@tanstack/react-query';
import {
  getGetKnowledgeGapQueryKey,
  getListKnowledgeGapsQueryKey,
  useAssignKnowledgeGap,
  useRenameKnowledgeGap,
  useSearchKnowledgeGapAssignees,
} from '@/shared/api';
import { showMessage } from '@/shared/messages';

/** Refreshes the Knowledge gaps list and the updated detail query after an action succeeds. */
function invalidateKnowledgeGap(queryClient: QueryClient, gapId: string) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: getListKnowledgeGapsQueryKey() }),
    queryClient.invalidateQueries({ queryKey: getGetKnowledgeGapQueryKey(gapId) }),
  ]);
}

/** Searches Active PM / TR / KM Accounts eligible for assignment (AC-004.4, AC-010.5). */
export function useKnowledgeGapAssigneeSearch(query: string, enabled: boolean) {
  const trimmed = query.trim();
  return useSearchKnowledgeGapAssignees(trimmed ? { q: trimmed } : undefined, {
    query: {
      enabled,
      placeholderData: keepPreviousData,
    },
  });
}

/** Assigns a Knowledge gap with a due date; the modal renders errors and keeps input (AC-010.5, AC-010.7). */
export function useAssignKnowledgeGapAction() {
  const queryClient = useQueryClient();
  return useAssignKnowledgeGap({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSuccess: (updated, variables) => {
        queryClient.setQueryData(getGetKnowledgeGapQueryKey(variables.gapId), updated);
        showMessage('MSG05');
        return invalidateKnowledgeGap(queryClient, variables.gapId);
      },
    },
  });
}

/** Renames a Knowledge gap; the modal renders errors and keeps input (AC-010.5, AC-010.7). */
export function useRenameKnowledgeGapAction() {
  const queryClient = useQueryClient();
  return useRenameKnowledgeGap({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSuccess: (updated, variables) => {
        queryClient.setQueryData(getGetKnowledgeGapQueryKey(variables.gapId), updated);
        showMessage('MSG05');
        return invalidateKnowledgeGap(queryClient, variables.gapId);
      },
    },
  });
}
