import { Flex, Pagination } from 'antd';
import type { ReactNode } from 'react';
import type { ApiError, TicketSearchResult } from '@/shared/api';
import { PAGE_SIZE } from '@/shared/lib';
import { EmptyState, ErrorState, formatTotal, LoadingState } from '@/shared/ui';
import { SearchResultCard } from './SearchResultCard';

type SearchResultListProps = {
  query: string;
  results: TicketSearchResult[] | undefined;
  total: number;
  isLoading: boolean;
  error: ApiError | null;
  onRetry: () => void;
  page: number;
  onPageChange: (page: number) => void;
  /** The next steps offered when no Solution matches. */
  emptyAction?: ReactNode;
};

/** The results area of the Search: loading, error with Try again, MSG04, or the cards and their pages. */
export function SearchResultList({
  query,
  results,
  total,
  isLoading,
  error,
  onRetry,
  page,
  onPageChange,
  emptyAction,
}: SearchResultListProps) {
  if (isLoading) return <LoadingState />;
  if (error) return <ErrorState error={error} onRetry={onRetry} />;
  if (!results?.length) {
    return <EmptyState code="MSG_NEW_SEARCH_1" params={{ query }} action={emptyAction} />;
  }
  return (
    <Flex vertical gap="middle">
      {results.map((result) => (
        <SearchResultCard key={result.ticketId} result={result} />
      ))}
      <Pagination
        align="start"
        current={page}
        pageSize={PAGE_SIZE}
        total={total}
        onChange={onPageChange}
        showSizeChanger={false}
        showTotal={formatTotal}
      />
    </Flex>
  );
}
