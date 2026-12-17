import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import {
  getGetJiraSyncRunQueryKey,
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

/** Swaps in the row the server returned, keeping the Jira name and category it does not send back. */
export function replaceRow(list: SiteProjectList | undefined, updated: SiteProjectRow) {
  if (!list) return list;
  return {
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
  const [syncingKeys, setSyncingKeys] = useState<string[]>([]);
  const [syncStartedAt, setSyncStartedAt] = useState(0);
  const [activatingKey, setActivatingKey] = useState<string | null>(null);

  const isSyncing = syncingKeys.length > 0;
  const syncRun = useGetJiraSyncRun({
    query: {
      enabled: isSyncing,
      refetchInterval: isSyncing ? SYNC_POLL_INTERVAL_MS : false,
      retry: false,
    },
  });

  useEffect(() => {
    if (!isSyncing) return undefined;
    const status = syncRun.data?.status;
    if ((status === 'SUCCEEDED' || status === 'FAILED') && syncRun.dataUpdatedAt >= syncStartedAt) {
      let cancelled = false;
      void queryClient
        .invalidateQueries({ queryKey: getListSiteProjectsQueryKey() })
        .finally(() => {
          if (!cancelled) {
            setSyncingKeys([]);
            setSyncStartedAt(0);
          }
        });
      return () => {
        cancelled = true;
      };
    }
    return undefined;
  }, [isSyncing, syncRun.data?.status, syncRun.dataUpdatedAt, syncStartedAt, queryClient]);

  useEffect(() => {
    if (!isSyncing) return undefined;
    let cancelled = false;
    const timer = setTimeout(() => {
      void queryClient
        .invalidateQueries({ queryKey: getListSiteProjectsQueryKey() })
        .finally(() => {
          if (!cancelled) {
            setSyncingKeys([]);
            setSyncStartedAt(0);
          }
        });
    }, SYNC_TIMEOUT_MS);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [isSyncing, syncStartedAt, queryClient]);

  const activateMutation = useActivateProject({
    mutation: { meta: { handlesOwnErrors: true } },
  });

  const deactivateMutation = useDeactivateProject({
    mutation: { meta: { handlesOwnErrors: true } },
  });

  function activate(jiraProjectKey: string) {
    setActivatingKey(jiraProjectKey);
    activateMutation.mutate(
      { data: { jiraProjectKey } },
      {
        onSuccess: (row) => {
          showMessage('MSG05');
          queryClient.setQueryData<SiteProjectList>(getListSiteProjectsQueryKey(), (current) =>
            replaceRow(current, row),
          );
          queryClient.removeQueries({ queryKey: getGetJiraSyncRunQueryKey() });
          setSyncStartedAt(Date.now());
          setSyncingKeys((current) =>
            current.includes(row.jiraProjectKey) ? current : [...current, row.jiraProjectKey],
          );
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
    syncingKeys,
    activatingKey,
    isDeactivating: deactivateMutation.isPending,
    activate,
    deactivate,
  };
}
