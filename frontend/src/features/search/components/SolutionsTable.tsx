import type { ReactNode } from 'react';
import type { ApiError, TicketSummary } from '@/shared/api';
import { formatDate, type TableSort } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import { SOLUTION_SCOPE_LABELS } from '../model';

/** Columns of the Solutions table (AC-001.1, AC-001.3, AC-001.8). Sort keys are the API field names. */
const COLUMNS: DataTableColumn<TicketSummary>[] = [
  {
    key: 'title',
    title: 'Title',
    width: 230,
    ellipsis: false,
    sortable: true,
    render: (_, t) => cells.link(paths.ticketDetail(t.ticketId), t.title),
  },
  {
    key: 'project',
    title: 'Project',
    width: 100,
    sortable: true,
    render: (_, t) => cells.text(t.project.name),
  },
  {
    key: 'solutionScope',
    title: 'Visible to',
    width: 130,
    render: (_, t) => SOLUTION_SCOPE_LABELS[t.solutionScope],
  },
  {
    key: 'status',
    title: 'Status',
    width: 150,
    render: (_, t) => cells.tag(t.status),
  },
  {
    key: 'helpfulRate',
    title: 'Helpful',
    width: 90,
    render: (_, t) => (t.helpfulRate !== null ? `${t.helpfulRate}% (${t.ratingCount})` : '—'),
  },
  {
    key: 'reviewDueDate',
    title: 'Review due',
    width: 150,
    sortable: true,
    render: (_, t) => formatDate(t.reviewDueDate) || '—',
  },
  {
    key: 'updatedAt',
    title: 'Updated',
    width: 150,
    sortable: true,
    render: (_, t) => cells.dateTime(t.updatedAt),
  },
];
const TABLE_WIDTH = 230 + 100 + 130 + 150 + 90 + 150 + 150;

type SolutionsTableProps = {
  rows: TicketSummary[] | undefined;
  total: number;
  isLoading: boolean;
  error: ApiError | null;
  onRetry: () => void;
  page: number;
  onPageChange: (page: number) => void;
  sort: TableSort;
  onSortChange: (sort: TableSort | null) => void;
  /** The next step offered when no Solution matches. */
  emptyAction?: ReactNode;
};

/** The Solutions table shown when there is no search query (STORY-001). */
export function SolutionsTable({
  rows,
  total,
  isLoading,
  error,
  onRetry,
  page,
  onPageChange,
  sort,
  onSortChange,
  emptyAction,
}: SolutionsTableProps) {
  return (
    <DataTable<TicketSummary>
      label="Solutions"
      columns={COLUMNS}
      rows={rows}
      rowKey={(t) => t.ticketId}
      loading={isLoading}
      error={error}
      onRetry={onRetry}
      pagination={{ page, total, onChange: onPageChange }}
      sort={sort}
      onSortChange={onSortChange}
      emptyAction={emptyAction}
      scrollX={TABLE_WIDTH}
      stacked
    />
  );
}
