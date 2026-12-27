import type { ApiError, NeedsUpdateTicketItem, OpenVersionStatus } from '@/shared/api';
import type { TableSort } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import pageStyles from '../pages/ReviewPage.module.css';

const OPEN_VERSION_STATUS_LABELS: Record<OpenVersionStatus, string> = {
  DRAFT: 'Draft',
  PENDING_REVIEW: 'Pending review',
  CHANGES_REQUESTED: 'Changes requested',
  EXPIRED: 'Expired',
};

function formatSignals(item: NeedsUpdateTicketItem): string {
  const reports = `${item.reportCount} ${item.reportCount === 1 ? 'report' : 'reports'}`;
  const ratings =
    item.helpfulRate !== null
      ? `${Math.round(item.helpfulRate * 100)}% helpful (${item.ratingCount})`
      : 'No ratings';
  const wrongMarks = `${item.wrongMarkCount} wrong`;
  return `${reports} · ${ratings} · ${wrongMarks}`;
}

const COLUMNS: DataTableColumn<NeedsUpdateTicketItem>[] = [
  {
    key: 'sourceTicketId',
    title: 'Ticket ID',
    width: 130,
    sortable: true,
    render: (_, t) => cells.text(`${t.sourceTicketId} v${t.version}`),
  },
  {
    key: 'title',
    title: 'Title',
    width: 190,
    ellipsis: false,
    sortable: true,
    className: pageStyles.title,
    render: (_, t) => cells.link(paths.ticketDetail(t.ticketId), t.title),
  },
  {
    key: 'project',
    title: 'Project',
    width: 90,
    sortable: true,
    render: (_, t) => cells.text(t.project.name),
  },
  {
    key: 'writerName',
    title: 'Author',
    width: 100,
    render: (_, t) => cells.text(t.writerName) ?? '—',
  },
  {
    key: 'enteredAt',
    title: 'Since',
    width: 150,
    sortable: true,
    render: (_, t) => cells.dateTime(t.enteredNeedsUpdateAt) || '—',
  },
  {
    key: 'signals',
    title: 'Signals',
    width: 160,
    ellipsis: false,
    render: (_, t) => formatSignals(t),
  },
  {
    key: 'newVersion',
    title: 'New version',
    width: 130,
    ellipsis: false,
    // Who writes the update, and how far it is.
    render: (_, t) =>
      [t.assigneeName, t.openVersionStatus && OPEN_VERSION_STATUS_LABELS[t.openVersionStatus]]
        .filter(Boolean)
        .join(' · ') || '—',
  },
];

const TABLE_WIDTH = 48 + 130 + 190 + 90 + 100 + 150 + 160 + 130;

type NeedsUpdateTableProps = {
  rows: NeedsUpdateTicketItem[] | undefined;
  total: number;
  isLoading: boolean;
  error: ApiError | null;
  onRetry: () => void;
  page: number;
  onPageChange: (page: number) => void;
  sort: TableSort;
  onSortChange: (sort: TableSort | null) => void;
  selectedIds: string[];
  onSelectionChange: (ids: string[]) => void;
  isDisabled?: boolean;
};

/** Ticket table of the Needs update tab (STORY-018, AC-018.8). */
export function NeedsUpdateTable({
  rows,
  total,
  isLoading,
  error,
  onRetry,
  page,
  onPageChange,
  sort,
  onSortChange,
  selectedIds,
  onSelectionChange,
  isDisabled = false,
}: NeedsUpdateTableProps) {
  return (
    <DataTable<NeedsUpdateTicketItem>
      label="Needs update tickets"
      columns={COLUMNS}
      rows={rows}
      rowKey={(t) => t.ticketId}
      loading={isLoading}
      error={error}
      onRetry={onRetry}
      emptyCode="MSG04"
      pagination={{ page, total, onChange: onPageChange }}
      sort={sort}
      onSortChange={onSortChange}
      scrollX={TABLE_WIDTH}
      rowSelection={{
        selectedRowKeys: selectedIds,
        columnWidth: 48,
        onChange: (keys) => onSelectionChange(keys.map(String)),
        getCheckboxProps: (t) => ({
          'aria-label': `Select ${t.sourceTicketId}`,
          disabled: isDisabled,
        }),
      }}
    />
  );
}
