/** Solutions screen — merges 6.1 Search, 6.2 Ticket List and My Solutions (KAN-503, STORY-001). */
import { Flex } from 'antd';
import { SolutionScope, TicketSource, TicketStatus } from '@/shared/api';
import type { TableSort } from '@/shared/lib';
import { useListSearchParams } from '@/shared/routing';
import { SolutionFilters } from '../components/SolutionFilters';
import { SolutionsTable } from '../components/SolutionsTable';
import { useSolutionFilterOptions } from '../hooks/useSolutionFilterOptions';
import { useSolutionList } from '../hooks/useSolutionList';
import { SOLUTIONS_QUERY_MAX } from '../model';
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

export function SolutionsPage() {
  const list = useListSearchParams(DEFAULT_SORT);
  const q = list.getFilter('q')?.trim().slice(0, SOLUTIONS_QUERY_MAX) ?? '';
  const projectId = uuidOrUndefined(list.getFilter('projectId'));
  const departmentId = uuidOrUndefined(list.getFilter('departmentId'));
  const status = oneOf(TicketStatus, list.getFilter('status'));
  const scope = oneOf(SolutionScope, list.getFilter('scope'));
  const source = oneOf(TicketSource, list.getFilter('source'));
  const mine = list.getFilter('mine') === 'true';
  const sort = SORT_FIELDS.has(list.sort.field) ? list.sort : DEFAULT_SORT;

  const filterOptions = useSolutionFilterOptions();
  const solutions = useSolutionList({
    projectId,
    departmentId,
    status,
    scope,
    source,
    mine: mine || undefined,
    ...list.apiPaging,
    sort: [`${sort.field},${sort.order}`],
  });

  return (
    <Flex vertical gap="large">
      <SolutionFilters
        projects={filterOptions.data?.projects ?? []}
        departments={filterOptions.data?.departments ?? []}
        q={q}
        projectId={projectId}
        departmentId={departmentId}
        status={status}
        scope={scope}
        source={source}
        mine={mine}
        onChange={list.setFilter}
      />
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
        />
      </div>
    </Flex>
  );
}

export default SolutionsPage;
