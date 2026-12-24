/** Solutions screen — merges 6.1 Search, 6.2 Ticket List and My Solutions (KAN-503, STORY-001, STORY-002). */
import { Button, Flex } from 'antd';
import { useCallback } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import { SearchTicketsStatus, SolutionScope, TicketSource, TicketStatus } from '@/shared/api';
import { PAGE_SIZE, type TableSort } from '@/shared/lib';
import { paths, useListSearchParams } from '@/shared/routing';
import { SearchResultList } from '../components/SearchResultList';
import { SolutionFilters } from '../components/SolutionFilters';
import { SolutionsTable } from '../components/SolutionsTable';
import { useSolutionFilterOptions } from '../hooks/useSolutionFilterOptions';
import { useSolutionList } from '../hooks/useSolutionList';
import { useTicketSearch } from '../hooks/useTicketSearch';
import { SOLUTIONS_QUERY_MAX, type SolutionFilter } from '../model';
import styles from './SolutionsPage.module.css';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const SORT_FIELDS = new Set(['title', 'project', 'reviewDueDate', 'updatedAt']);
const DEFAULT_SORT: TableSort = { field: 'updatedAt', order: 'desc' };

function oneOf<T extends string>(allowed: Record<string, T>, value: string | null): T | undefined {
  return Object.values(allowed).find((v) => v === value);
}

function uuidOrUndefined(value: string | null): string | undefined {
  return value && UUID.test(value) ? value : undefined;
}

const FILTERS = ['projectId', 'departmentId', 'status', 'scope', 'source', 'mine'] as const;

export function SolutionsPage() {
  const navigate = useNavigate();
  const list = useListSearchParams(DEFAULT_SORT);
  const [, setSearchParams] = useSearchParams();
  const q = list.getFilter('q')?.trim().slice(0, SOLUTIONS_QUERY_MAX) ?? '';
  const hasQuery = q !== '';
  const projectId = uuidOrUndefined(list.getFilter('projectId'));
  const departmentId = uuidOrUndefined(list.getFilter('departmentId'));
  const rawStatus = list.getFilter('status');
  const status = oneOf(TicketStatus, rawStatus);
  const searchStatus = oneOf(SearchTicketsStatus, rawStatus);
  const scope = oneOf(SolutionScope, list.getFilter('scope'));
  const source = oneOf(TicketSource, list.getFilter('source'));
  const mine = list.getFilter('mine') === 'true';
  const sort = SORT_FIELDS.has(list.sort.field) ? list.sort : DEFAULT_SORT;

  const filterOptions = useSolutionFilterOptions();
  const solutions = useSolutionList(
    {
      projectId,
      departmentId,
      status,
      scope,
      source,
      mine: mine || undefined,
      ...list.apiPaging,
      sort: [`${sort.field},${sort.order}`],
    },
    !hasQuery,
  );
  const searchResults = useTicketSearch({
    q,
    projectId,
    departmentId,
    status: searchStatus,
    scope,
    source,
    mine: mine || undefined,
    page: list.page - 1,
    size: PAGE_SIZE,
  });

  const handleFilterChange = useCallback(
    (filter: SolutionFilter, value: string | null) => {
      if (filter !== 'q') {
        list.setFilter(filter, value);
        return;
      }
      // Adding a query resets to page 1 and drops any status other than Published/Needs update (AC-002.5, AC-002.16).
      setSearchParams((current) => {
        const next = new URLSearchParams(current);
        next.delete('page');
        if (value) {
          next.set('q', value);
          if (!oneOf(SearchTicketsStatus, next.get('status'))) next.delete('status');
        } else {
          next.delete('q');
        }
        return next;
      });
    },
    [list, setSearchParams],
  );

  const hasFilter =
    [projectId, departmentId, hasQuery ? searchStatus : status, scope, source].some(Boolean) ||
    mine;
  // What to do when nothing matches (AC-001.12, AC-002.12); the query and the sort stay.
  const clearFilters = hasFilter && (
    <Button
      onClick={() =>
        setSearchParams((current) => {
          const next = new URLSearchParams(current);
          for (const name of [...FILTERS, 'page']) next.delete(name);
          return next;
        })
      }
    >
      Clear filters
    </Button>
  );

  return (
    <Flex vertical gap="large">
      <div className={hasQuery ? styles.top : styles.browse}>
        <SolutionFilters
          projects={filterOptions.data?.projects ?? []}
          departments={filterOptions.data?.departments ?? []}
          q={q}
          hasQuery={hasQuery}
          projectId={projectId}
          departmentId={departmentId}
          status={hasQuery ? searchStatus : status}
          scope={scope}
          source={source}
          mine={mine}
          onChange={handleFilterChange}
        />
      </div>
      {hasQuery ? (
        <section aria-label="Results" className={styles.results}>
          <SearchResultList
            query={q}
            results={searchResults.data?.content}
            total={searchResults.data?.page.totalElements ?? 0}
            isLoading={searchResults.isPending}
            error={searchResults.isError ? searchResults.error : null}
            onRetry={() => void searchResults.refetch()}
            page={list.page}
            onPageChange={list.setPage}
            emptyAction={
              <Flex gap="small" wrap justify="center">
                {clearFilters}
                <Button onClick={() => void navigate(paths.chatbot)}>Ask the Chatbot</Button>
              </Flex>
            }
          />
        </section>
      ) : (
        <div className={styles.card}>
          <SolutionsTable
            rows={solutions.data?.content}
            total={solutions.data?.page.totalElements ?? 0}
            isLoading={solutions.isPending}
            error={solutions.isError ? solutions.error : null}
            onRetry={() => void solutions.refetch()}
            page={list.page}
            onPageChange={list.setPage}
            sort={sort}
            onSortChange={list.setSort}
            emptyAction={clearFilters || undefined}
          />
        </div>
      )}
    </Flex>
  );
}

export default SolutionsPage;
