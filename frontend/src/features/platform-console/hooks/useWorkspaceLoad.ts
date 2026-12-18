import { keepPreviousData } from '@tanstack/react-query';
import {
  useGetConsoleOverview,
  useListWorkspaceLoad,
  type ListWorkspaceLoadParams,
} from '@/shared/api';

/** Counts of the Console home (STORY-006). */
export function useConsoleOverview() {
  return useGetConsoleOverview();
}

/**
 * The Workspaces table (STORY-007), refreshed every `refreshSeconds` the backend gives. TanStack Query skips the
 * interval while the tab is hidden (refetchIntervalInBackground is false), as AC-007.7 asks.
 */
export function useWorkspaceLoad(params: ListWorkspaceLoadParams) {
  return useListWorkspaceLoad(params, {
    query: {
      placeholderData: keepPreviousData,
      refetchInterval: (query) => (query.state.data?.refreshSeconds ?? 30) * 1000,
    },
  });
}
