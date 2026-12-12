import { useQueryClient } from '@tanstack/react-query';
import {
  getGetIssueAssistQueryKey,
  getListIssueAssistQueryKey,
  useDecideDuplicate,
  useGetIssueAssist,
  useListIssueAssist,
  useMarkSuggestionWrong,
  type ApiError,
  type ListIssueAssistParams,
} from '@/shared/api';

export function useIssueAssistList(params: ListIssueAssistParams, enabled: boolean) {
  return useListIssueAssist(params, { query: { enabled } });
}

export function useIssueAssist(issueKey: string) {
  return useGetIssueAssist(issueKey);
}

export function useIssueAssistActions(issueKey: string) {
  const client = useQueryClient();
  const refreshDetail = () =>
    client.invalidateQueries({ queryKey: getGetIssueAssistQueryKey(issueKey), exact: true });

  const duplicate = useDecideDuplicate<ApiError>({
    mutation: {
      onSuccess: () =>
        Promise.all([
          refreshDetail(),
          client.invalidateQueries({ queryKey: getListIssueAssistQueryKey() }),
        ]),
    },
  });
  const wrongMark = useMarkSuggestionWrong<ApiError>({
    mutation: {
      onSuccess: refreshDetail,
      onError: (error) => (error.status === 409 ? refreshDetail() : undefined),
      meta: { handlesOwnErrors: true },
    },
  });
  return { duplicate, wrongMark };
}
