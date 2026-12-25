import { keepPreviousData } from '@tanstack/react-query';
import {
  useGetConsoleOverview,
  useListWorkspaceLoad,
  type ListWorkspaceLoadParams,
} from '@/shared/api';

/**
 * Counts of the Console home (STORY-006) and the Grafana menu addresses. The Workspaces page passes the table's
 * `refreshSeconds`, so both refresh together and pause together (AC-007.7).
 */
export function useConsoleOverview(refreshSeconds?: number) {
  return useGetConsoleOverview({
    query: { refetchInterval: refreshSeconds ? refreshSeconds * 1000 : false },
  });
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
