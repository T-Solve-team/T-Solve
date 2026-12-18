import { Flex, Typography } from 'antd';
import { KnowledgeGapStatus, type ApiError, type KnowledgeGap } from '@/shared/api';
import { formatDate } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import styles from './KnowledgeGapsTable.module.css';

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
    width: 260,
    render: (_, gap) => cells.link(paths.knowledgeGapDetail(gap.id), gap.title),
  },
  {
    key: 'department',
    title: 'Department',
    width: 140,
    render: (_, gap) => cells.text(gap.department?.name ?? 'No Department'),
  },
  {
    key: 'status',
    title: 'Status',
    width: 170,
    ellipsis: false,
    render: (_, gap) => {
      const isOpen = gap.status === KnowledgeGapStatus.OPEN;
      const statusClass = isOpen ? styles.statusOpen : styles.statusClosed;
      return (
        <Flex gap="small" align="center" wrap>
          <span className={`${styles.badge} ${statusClass}`}>{isOpen ? 'Open' : 'Closed'}</span>
          {gap.reopened && <span className={`${styles.badge} ${styles.reopened}`}>Reopened</span>}
        </Flex>
      );
    },
  },
  {
    key: 'signalCountLast30Days',
    title: 'Last 30 days',
    width: 110,
    align: 'right',
    render: (_, gap) => gap.signalCountLast30Days,
  },
  {
    key: 'signalCount',
    title: 'Total signals',
    width: 110,
    align: 'right',
    render: (_, gap) => gap.signalCount,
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
    width: 160,
    render: (_, gap) => (gap.assignee ? cells.text(gap.assignee.name) : '—'),
  },
  {
    key: 'dueDate',
    title: 'Due date',
    width: 170,
    ellipsis: false,
    render: (_, gap) => {
      if (!gap.dueDate) return '—';
      const formatted = formatDueDate(gap.dueDate);
      if (!gap.overdue) return formatted;
      return (
        <Flex gap="small" align="center" wrap>
          <Typography.Text type="danger">{formatted}</Typography.Text>
          <span className={`${styles.badge} ${styles.overdue}`}>Overdue</span>
        </Flex>
      );
    },
  },
];

const TABLE_WIDTH = 260 + 140 + 170 + 110 + 110 + 150 + 160 + 170;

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
