import { useInfiniteQuery, type InfiniteData } from '@tanstack/react-query';
import { useEffect } from 'react';
import {
  getListMyTicketsQueryKey,
  isUnauthorizedError,
  listMyTickets,
  markBackground,
  type ApiError,
  type ListMyTicketsParams,
  type MyTicketsResponse,
} from '@/shared/api';
import { showMessage } from '@/shared/messages';

export const MAX_MY_TICKETS_PARTS = 5;

export function useMyTickets(params: Omit<ListMyTicketsParams, 'pageToken'>, enabled = true) {
  const query = useInfiniteQuery<
    MyTicketsResponse,
    ApiError,
    InfiniteData<MyTicketsResponse>,
    ReturnType<typeof getListMyTicketsQueryKey>,
    string | undefined
  >({
    queryKey: getListMyTicketsQueryKey(params),
    initialPageParam: undefined,
    queryFn: ({ pageParam, signal, client, queryKey }) => {
      const state = client.getQueryState(queryKey);
      if (state?.data !== undefined && !state.fetchMeta?.fetchMore?.direction) {
        markBackground(signal);
      }
      return listMyTickets(
        { ...params, ...(pageParam ? { pageToken: pageParam } : {}) },
        { signal },
      );
    },
    getNextPageParam: (last, pages) =>
      pages.length < MAX_MY_TICKETS_PARTS ? (last.nextPageToken ?? undefined) : undefined,
    refetchInterval: 60_000,
    enabled,
  });

  useEffect(() => {
    if (query.isFetchNextPageError && query.error && !isUnauthorizedError(query.error)) {
      showMessage('MSG06');
    }
  }, [query.isFetchNextPageError, query.error, query.errorUpdatedAt]);

  const seen = new Set<string>();
  const issues =
    query.data?.pages
      .flatMap((part) => part.issues)
      .filter((issue) => {
        if (seen.has(issue.key)) return false;
        seen.add(issue.key);
        return true;
      }) ?? [];
  return { ...query, issues };
}
