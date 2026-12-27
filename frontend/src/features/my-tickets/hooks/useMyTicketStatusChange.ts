import { useQueryClient, type InfiniteData } from '@tanstack/react-query';
import {
  getListMyTicketsQueryKey,
  isUnauthorizedError,
  useChangeMyTicketStatus,
  type MyTicketsResponse,
} from '@/shared/api';
import { showMessage } from '@/shared/messages';

export function useMyTicketStatusChange() {
  const queryClient = useQueryClient();
  return useChangeMyTicketStatus({
    mutation: {
      retry: false,
      meta: { handlesOwnErrors: true },
      onSuccess: async (result, { issueKey }) => {
        const queryKey = getListMyTicketsQueryKey();
        const loadingWithoutData = new Set(
          queryClient
            .getQueryCache()
            .findAll({ queryKey, fetchStatus: 'fetching' })
            .filter((query) => query.state.data === undefined),
        );
        await queryClient.cancelQueries({ queryKey });
        queryClient.setQueriesData<InfiniteData<MyTicketsResponse>>({ queryKey }, (list) =>
          list
            ? {
                ...list,
                pages: list.pages.map((part) => ({
                  ...part,
                  issues: part.issues.map((issue) =>
                    issue.key === issueKey
                      ? { ...issue, status: result.status, hasOpenDraft: result.hasOpenDraft }
                      : issue,
                  ),
                })),
              }
            : list,
        );
        if (loadingWithoutData.size > 0) {
          void queryClient.refetchQueries({
            queryKey,
            type: 'active',
            predicate: (query) => loadingWithoutData.has(query) && query.state.data === undefined,
          });
        }
        // Jira's search index lags; keep the returned status until the next poll or Refresh.
        showMessage('MSG05');
      },
      onError: (error, { issueKey }) => {
        if (!isUnauthorizedError(error)) {
          showMessage(error.code, { issue_key: issueKey, ...error.params });
        }
        return queryClient.invalidateQueries({ queryKey: getListMyTicketsQueryKey() });
      },
    },
  });
}
