import { useQueryClient } from '@tanstack/react-query';
import {
  getListMyProjectsQueryKey,
  useCreateProject,
  useTestProjectConnection,
} from '@/shared/api';
import { showMessage } from '@/shared/messages';

/**
 * One row's connection test in the Add projects popup (AC-009.6): no toast, several run at once and each row keeps
 * its own answer or message.
 */
export function useProjectSettingsTest() {
  return useTestProjectConnection({ mutation: { meta: { handlesOwnErrors: true } } });
}

/** One row's Save in the Add projects popup (AC-009.12); the popup shows MSG05 once and refreshes (AC-009.13). */
export function useSaveProject() {
  return useCreateProject({ mutation: { meta: { handlesOwnErrors: true } } });
}

/** After the Saves of one click: MSG05 and a fresh Projects table when at least one Project was saved. */
export function useProjectsSaved() {
  const queryClient = useQueryClient();
  return () => {
    showMessage('MSG05');
    void queryClient.invalidateQueries({ queryKey: getListMyProjectsQueryKey() });
  };
}
