import { Flex, Typography } from 'antd';
import { KnowledgeGapStatus, type ApiError, type KnowledgeGap } from '@/shared/api';
import { formatDate } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** Formats a Workspace calendar day without shifting across host time zones. */
function formatDueDate(value: string): string {
  return formatDate(ISO_DATE.test(value) ? `${value}T00:00:00+07:00` : value);
}

/** Columns of the Knowledge gaps list (AC-003.1, AC-010.2, AC-010.9). Server order only (AC-003.4). */
const COLUMNS: DataTableColumn<KnowledgeGap>[] = [
  {
    key: 'title',
    title: 'Title',
    width: 210,
    ellipsis: false,
    render: (_, gap) => cells.link(paths.knowledgeGapDetail(gap.id), gap.title),
  },
  {
    key: 'department',
    title: 'Department',
    width: 120,
    render: (_, gap) => cells.text(gap.department?.name ?? 'No Department'),
  },
  {
    key: 'status',
    title: 'Status',
    width: 110,
    ellipsis: false,
    render: (_, gap) => (
      <Flex gap="small" align="center" wrap>
        {gap.status === KnowledgeGapStatus.OPEN ? 'Open' : cells.tag('CLOSED')}
        {gap.reopened && cells.tag('REOPENED')}
      </Flex>
    ),
  },
  {
    key: 'signals',
    title: 'Signals (30 days)',
    width: 140,
    render: (_, gap) => `${gap.signalCountLast30Days} (${gap.signalCount} total)`,
  },
  {
    key: 'lastSignalAt',
    title: 'Last signal',
    width: 150,
    render: (_, gap) => cells.dateTime(gap.lastSignalAt) || '—',
  },
  {
    key: 'assignee',
    title: 'Assignee',
    width: 140,
    render: (_, gap) => (gap.assignee ? cells.text(gap.assignee.name) : '—'),
  },
  {
    key: 'dueDate',
    title: 'Due date',
    width: 130,
    ellipsis: false,
    render: (_, gap) => {
      if (!gap.dueDate) return '—';
      const formatted = formatDueDate(gap.dueDate);
      if (!gap.overdue) return formatted;
      return (
        <Flex gap="small" align="center" wrap>
          <Typography.Text type="danger">{formatted}</Typography.Text>
          {cells.tag('OVERDUE')}
        </Flex>
      );
    },
  },
];

const TABLE_WIDTH = 210 + 120 + 110 + 140 + 150 + 140 + 130;

type KnowledgeGapsTableProps = {
  rows: KnowledgeGap[] | undefined;
  total: number;
  isLoading: boolean;
  error: ApiError | null;
  onRetry: () => void;
  page: number;
  onPageChange: (page: number) => void;
};

/** The Knowledge gaps table in the server's order (AC-010.2, AC-010.8, AC-010.9). */
export function KnowledgeGapsTable({
  rows,
  total,
  isLoading,
  error,
  onRetry,
  page,
  onPageChange,
}: KnowledgeGapsTableProps) {
  return (
    <DataTable<KnowledgeGap>
      label="Knowledge gaps"
      columns={COLUMNS}
      rows={rows}
      rowKey={(gap) => gap.id}
      loading={isLoading}
      error={error}
      onRetry={onRetry}
      emptyCode="MSG_NEW_KG_4"
      pagination={{ page, total, onChange: onPageChange }}
      scrollX={TABLE_WIDTH}
    />
  );
}
