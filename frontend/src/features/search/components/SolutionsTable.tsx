import type { ApiError, TicketSummary } from '@/shared/api';
import { PAGE_SIZE, TICKET_SOURCE_LABELS, type TableSort } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import { SOLUTION_SCOPE_LABELS } from '../model';

/** Columns of the Solutions table (AC-001.1, AC-001.3, AC-001.8). Sort keys are the API field names. */
const COLUMNS: DataTableColumn<TicketSummary>[] = [
  {
    key: 'title',
    title: 'Title',
    width: 240,
    sortable: true,
    render: (_, t) => cells.link(paths.ticketDetail(t.ticketId), t.title),
  },
  {
    key: 'project',
    title: 'Project',
    width: 110,
    sortable: true,
    render: (_, t) => cells.text(t.project.name),
  },
  {
    key: 'department',
    title: 'Department',
    width: 110,
    render: (_, t) => cells.text(t.department.name),
  },
  {
    key: 'solutionScope',
    title: 'Scope',
    width: 140,
    render: (_, t) => SOLUTION_SCOPE_LABELS[t.solutionScope],
  },
  {
    key: 'source',
    title: 'Source',
    width: 120,
    render: (_, t) => TICKET_SOURCE_LABELS[t.source],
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
    width: 140,
    render: (_, t) =>
      t.helpfulRate !== null ? `${t.helpfulRate}% helpful (${t.ratingCount})` : '—',
  },
  {
    key: 'reviewDueDate',
    title: 'Review due date',
    width: 150,
    sortable: true,
    render: (_, t) => cells.dateTime(t.reviewDueDate) || '—',
  },
  {
    key: 'updatedAt',
    title: 'Updated',
    width: 150,
    sortable: true,
    render: (_, t) => cells.dateTime(t.updatedAt),
  },
];
const TABLE_WIDTH = 64 + 240 + 110 + 110 + 140 + 120 + 150 + 140 + 150 + 150;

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
}: SolutionsTableProps) {
  return (
    <DataTable<TicketSummary>
      label="Solutions"
      columns={[
        {
          key: 'rowNumber',
          title: 'No.',
          width: 64,
          ellipsis: false,
          render: (_, _t, index) => (page - 1) * PAGE_SIZE + index + 1,
        },
        ...COLUMNS,
      ]}
      rows={rows}
      rowKey={(t) => t.ticketId}
      loading={isLoading}
      error={error}
      onRetry={onRetry}
      pagination={{ page, total, onChange: onPageChange }}
      sort={sort}
      onSortChange={onSortChange}
      scrollX={TABLE_WIDTH}
    />
  );
}
