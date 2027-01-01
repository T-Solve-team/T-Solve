import { useQueryClient } from '@tanstack/react-query';
import {
  getGetProjectSettingsQueryKey,
  useGetProjectSettings,
  useListProjectIssueTypes,
  useUpdateProjectSettings,
} from '@/shared/api';
import { showMessage } from '@/shared/messages';

/** The settings of one Project for the Settings tab (AC-018.1). */
export function useProjectSettings(projectId: string) {
  return useGetProjectSettings(projectId);
}

/** The Jira issue types of one Project (AC-024.1); the field shows its own error (AC-024.10). */
export function useProjectIssueTypes(projectId: string) {
  return useListProjectIssueTypes(projectId, { query: { retry: false } });
}

/**
 * Save on the Settings tab (AC-018.2, AC-018.8): MSG05 and the stored settings in the cache on 200. The tab maps
 * the errors itself (field errors under their fields, other errors as their message), so the global toast is off.
 */
export function useSaveProjectSettings(projectId: string) {
  const queryClient = useQueryClient();
  return useUpdateProjectSettings({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSuccess: (stored) => {
        showMessage('MSG05');
        queryClient.setQueryData(getGetProjectSettingsQueryKey(projectId), stored);
      },
    },
  });
}
