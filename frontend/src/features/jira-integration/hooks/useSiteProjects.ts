import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import {
  getListSiteProjectsQueryKey,
  isUnauthorizedError,
  useActivateProject,
  useDeactivateProject,
  useGetJiraSyncRun,
  useListSiteProjects,
  type SiteProjectList,
  type SiteProjectRow,
} from '@/shared/api';
import { showMessage } from '@/shared/messages';

/** Polling interval while waiting for the post-activation Jira sync to finish (AC-014.10). */
export const SYNC_POLL_INTERVAL_MS = 2_000;

/** Maximum wait before reloading the site projects list after activation (AC-014.10). */
export const SYNC_TIMEOUT_MS = 60_000;

type PendingSync = {
  key: string;
  previousStart: string | null | undefined;
  deadline: number;
};

/** Swaps in the row the server returned, keeping the Jira name and category it does not send back. */
export function replaceRow(list: SiteProjectList | undefined, updated: SiteProjectRow) {
  if (!list) return list;
  return {
    ...list,
    projects: list.projects.map((row) =>
      row.jiraProjectKey === updated.jiraProjectKey ||
      (updated.projectId !== null && row.projectId === updated.projectId)
        ? {
            ...updated,
            name: updated.name ?? row.name,
            categoryName: updated.categoryName ?? row.categoryName,
          }
        : row,
    ),
  };
}

/**
 * Admin view data and actions for `/jira-integration` (STORY-013, STORY-014, STORY-016):
 * lists the Jira site's projects, activates a project and reloads when the Jira sync finishes
 * or after 60 s (AC-014.10), and deactivates a project (AC-016.4).
 */
export function useSiteProjects() {
  const queryClient = useQueryClient();
  const query = useListSiteProjects();
  const [pending, setPending] = useState<PendingSync[]>([]);
  const [activatingKey, setActivatingKey] = useState<string | null>(null);

  const isSyncing = pending.length > 0;
  const syncRun = useGetJiraSyncRun({
    query: {
      enabled: isSyncing,
      staleTime: 0,
      refetchInterval: isSyncing ? SYNC_POLL_INTERVAL_MS : false,
      retry: false,
    },
  });

  useEffect(() => {
    if (pending.length === 0) return;
    const { status, startedAt } = syncRun.data ?? {};
    const finished = status === 'SUCCEEDED' || status === 'FAILED';
    const ready = pending.filter(
      ({ previousStart }) =>
        finished &&
        startedAt &&
        (previousStart === null ||
          (previousStart !== undefined && Date.parse(startedAt) > Date.parse(previousStart))),
    );

    function reload(completed: PendingSync[]) {
      void queryClient
        .invalidateQueries({ queryKey: getListSiteProjectsQueryKey() })
        .finally(() => {
          setPending((current) => current.filter((item) => !completed.includes(item)));
        });
    }

    if (ready.length > 0) reload(ready);

    const waiting = pending.filter((item) => !ready.includes(item));
    if (waiting.length === 0) return;
    const next = Math.min(...waiting.map((item) => item.deadline));
    const timer = setTimeout(
      () => reload(waiting.filter((item) => item.deadline <= next)),
      next - performance.now(),
    );
    return () => clearTimeout(timer);
  }, [pending, syncRun.data, queryClient]);

  const activateMutation = useActivateProject({
    mutation: {
      meta: { handlesOwnErrors: true },
      onMutate: async () => {
        // While a run is queued, the API still returns its predecessor. Only null means no prior run.
        const previous = await syncRun.refetch();
        return previous.isSuccess ? previous.data.startedAt : undefined;
      },
    },
  });

  const deactivateMutation = useDeactivateProject({
    mutation: { meta: { handlesOwnErrors: true } },
  });

  function activate(jiraProjectKey: string) {
    setActivatingKey(jiraProjectKey);
    activateMutation.mutate(
      { data: { jiraProjectKey } },
      {
        onSuccess: (row, _variables, previousStart) => {
          showMessage('MSG05');
          queryClient.setQueryData<SiteProjectList>(getListSiteProjectsQueryKey(), (current) =>
            replaceRow(current, row),
          );
          const deadline = performance.now() + SYNC_TIMEOUT_MS;
          const activation = { key: row.jiraProjectKey, previousStart, deadline };
          setPending((current) => [...current, activation]);
        },
        onError: (error) => {
          if (!isUnauthorizedError(error)) showMessage(error.code, error.params);
        },
        onSettled: () => setActivatingKey(null),
      },
    );
  }

  function deactivate(projectId: string, onDone?: () => void) {
    deactivateMutation.mutate(
      { projectId },
      {
        onSuccess: (updated) => {
          showMessage('MSG05');
          queryClient.setQueryData<SiteProjectList>(getListSiteProjectsQueryKey(), (current) =>
            replaceRow(current, updated),
          );
          void queryClient.invalidateQueries({ queryKey: getListSiteProjectsQueryKey() });
        },
        onError: (error) => {
          if (!isUnauthorizedError(error)) showMessage(error.code, error.params);
        },
        onSettled: () => onDone?.(),
      },
    );
  }

  return {
    query,
    syncingKeys: pending.map((item) => item.key),
    activatingKey,
    isDeactivating: deactivateMutation.isPending,
    activate,
    deactivate,
  };
}
