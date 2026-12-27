import { Flex } from 'antd';
import type { ApiError, ReviewQueueItem } from '@/shared/api';
import { useSession } from '@/shared/auth';
import type { TableSort } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import { ReviewDueDate } from './ReviewDueDate';
import { VersionTag } from './VersionTag';
import pageStyles from '../pages/ReviewPage.module.css';

/** The columns a Project Manager decides by; the rest is on Ticket Detail (AC-001.7). Sort keys are the API field names. */
const columns = (timeZone: string | undefined): DataTableColumn<ReviewQueueItem>[] => [
  {
    key: 'sourceTicketId',
    title: 'Ticket ID',
    width: 150,
    sortable: true,
    render: (_, t) => (
      <Flex gap="small" align="center" wrap>
        {cells.link(paths.ticketDetail(t.ticketId), t.sourceTicketId)}
        {t.source === 'UPDATE' && t.version !== undefined && (
          <VersionTag
            version={t.version}
            replacesTicketId={t.replacesTicketId}
            replacesVersion={t.replacesVersion}
          />
        )}
      </Flex>
    ),
  },
  {
    key: 'title',
    title: 'Title',
    width: 280,
    ellipsis: false,
    sortable: true,
    className: pageStyles.title,
    render: (_, t) => t.title,
  },
  {
    key: 'reviewDueDate',
    title: 'Review due',
    width: 150,
    sortable: true,
    render: (_, t) => <ReviewDueDate value={t.reviewDueDate} timeZone={timeZone} />,
  },
  {
    key: 'project',
    title: 'Project',
    width: 120,
    sortable: true,
    render: (_, t) => cells.text(t.project.name),
  },
  {
    key: 'authorName',
    title: 'Author',
    width: 150,
    sortable: true,
    render: (_, t) => cells.text(t.authorName),
  },
];
const TABLE_WIDTH = 48 + 150 + 280 + 150 + 120 + 150;

type ReviewQueueTableProps = {
  rows: ReviewQueueItem[] | undefined;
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

/** The ticket table of the Review Queue, with row selection across pages. */
export function ReviewQueueTable({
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
}: ReviewQueueTableProps) {
  const { session } = useSession();
  return (
    <DataTable<ReviewQueueItem>
      label="Review Queue tickets"
      columns={columns(session?.timeZone)}
      rows={rows}
      rowKey={(t) => t.ticketId}
      loading={isLoading}
      error={error}
      onRetry={onRetry}
      emptyCode="MSG13"
      pagination={{ page, total, onChange: onPageChange }}
      sort={sort}
      onSortChange={onSortChange}
      scrollX={TABLE_WIDTH}
      rowSelection={{
        selectedRowKeys: selectedIds,
        preserveSelectedRowKeys: true, // the selection survives paging; the header takes the page shown (AC-001.3)
        columnWidth: 48,
        onChange: (keys) => onSelectionChange(keys.map(String)),
        getTitleCheckboxProps: () => ({ 'aria-label': 'Select this page' }),
        getCheckboxProps: (t) => ({
          'aria-label': `Select ${t.sourceTicketId}`,
          disabled: isDisabled,
        }),
      }}
    />
  );
}
