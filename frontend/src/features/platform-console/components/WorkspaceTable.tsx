import { Button, Flex, Typography } from 'antd';
import type { WorkspaceLoadRow } from '@/shared/api';
import { formatDateTime, type TableSort } from '@/shared/lib';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import { aiCalls, figure, percent, perMinute, setupText, storage } from '../hooks/workspace-load';
import { HealthFlags } from './HealthFlag';
import { ResendInvitationButton } from './ResendInvitationButton';
import phone from './PhoneStack.module.css';
import styles from './WorkspaceTable.module.css';

const STATUS = { ACTIVE: 'Active', SUSPENDED: 'Suspended' } as const;

type Figure = keyof Pick<
  WorkspaceLoadRow,
  | 'users'
  | 'requestsPerMinute'
  | 'errorRate'
  | 'activeUsers7d'
  | 'activeUsers24h'
  | 'jobsWaiting'
  | 'jobsFailed24h'
  | 'aiCallsToday'
  | 'storageBytes'
>;

/** A load figure column: right-aligned, equal-width digits so rows compare at a glance; "—" when missing. */
function figureColumn(
  key: Figure,
  title: string,
  width: number,
  format?: (value: number) => string,
): DataTableColumn<WorkspaceLoadRow> {
  return {
    key,
    title,
    width,
    sortable: true,
    className: styles.figure,
    render: (_, row) => figure(row[key], format),
  };
}

/** Result first, so a failed synchronisation stands out; then when it ran. */
function LastSync({ row }: { row: WorkspaceLoadRow }) {
  if (row.lastSyncAt === null) return figure(null);
  const failed = row.lastSyncResult === 'FAILED';
  return (
    <span>
      <Typography.Text type={failed ? 'danger' : undefined} strong={failed}>
        {failed ? 'Failed' : 'Succeeded'}
      </Typography.Text>{' '}
      <Typography.Text type="secondary">· {cells.dateTime(row.lastSyncAt)}</Typography.Text>
    </span>
  );
}

/** Sortable on the server by the row field name (AC-007.5); `now` dates the setup age. */
const loadColumns = (now: string): DataTableColumn<WorkspaceLoadRow>[] => [
  {
    key: 'companyName',
    title: 'Workspace',
    width: 270,
    sortable: true,
    render: (_, row) => (
      <Typography.Text ellipsis={{ tooltip: true }}>
        <Typography.Text strong>{row.companyName}</Typography.Text>{' '}
        <Typography.Text type="secondary">
          {row.siteName} · {row.googleDomain}
        </Typography.Text>
      </Typography.Text>
    ),
  },
  {
    key: 'flags',
    title: 'Health',
    width: 170,
    // A suspended company is not running, so it has no health to state (AC-007.3).
    render: (_, row) =>
      row.status === 'SUSPENDED' ? figure(null) : <HealthFlags flags={row.flags} />,
  },
  {
    key: 'grafanaUrl',
    title: 'Grafana',
    width: 90,
    render: (_, row) =>
      row.grafanaUrl && (
        <a href={row.grafanaUrl} target="_blank" rel="noreferrer">
          Open
        </a>
      ),
  },
  {
    key: 'setupStage',
    title: 'Setup',
    width: 185,
    sortable: true,
    render: (_, row) => setupText(row, now),
  },
  {
    key: 'status',
    title: 'Status',
    width: 100,
    sortable: true,
    render: (_, row) => STATUS[row.status],
  },
  figureColumn('users', 'Users', 80),
  {
    key: 'lastSignInAt',
    title: 'Last sign-in',
    width: 160,
    sortable: true,
    className: styles.figure,
    render: (_, row) => figure(row.lastSignInAt, formatDateTime),
  },
  figureColumn('activeUsers7d', 'Signed in 7 days', 170),
  figureColumn('requestsPerMinute', 'Requests / min', 130, perMinute),
  figureColumn('errorRate', 'Error rate', 110, percent),
  figureColumn('activeUsers24h', 'Active users 24 h', 165),
  figureColumn('jobsWaiting', 'Jobs waiting', 120),
  figureColumn('jobsFailed24h', 'Jobs failed 24 h', 155),
  { ...figureColumn('aiCallsToday', 'AI calls today', 150), render: (_, row) => aiCalls(row) },
  figureColumn('storageBytes', 'Storage', 110, storage),
  {
    key: 'lastSyncAt',
    title: 'Last tracker sync',
    width: 230,
    sortable: true,
    className: phone.full,
    render: (_, row) => <LastSync row={row} />,
  },
];

type WorkspaceTableProps = {
  rows: readonly WorkspaceLoadRow[] | undefined;
  /** When the list was read. */
  updatedAt: string;
  loading: boolean;
  sort: TableSort | null;
  onSortChange: (sort: TableSort | null) => void;
  /** Suspend an Active Workspace or reactivate a Suspended one (STORY-008). */
  onAction: (row: WorkspaceLoadRow) => void;
};

/** Every Workspace with its load and health (STORY-007) and its Operator actions; not paged. */
export function WorkspaceTable({
  rows,
  updatedAt,
  loading,
  sort,
  onSortChange,
  onAction,
}: WorkspaceTableProps) {
  const columns: DataTableColumn<WorkspaceLoadRow>[] = [
    ...loadColumns(updatedAt),
    {
      key: 'actions',
      title: 'Actions',
      width: 176,
      fixed: 'right',
      ellipsis: false,
      className: phone.full,
      render: (_, row) => (
        <Flex vertical align="start">
          <Flex gap="middle" align="center">
            <Button
              type="link"
              size="small"
              danger={row.status === 'ACTIVE'}
              className={styles.action}
              onClick={() => onAction(row)}
            >
              {row.status === 'ACTIVE' ? 'Suspend' : 'Reactivate'}
            </Button>
            {cells.link(`/audit?workspaceId=${row.workspaceId}`, 'Audit')}
          </Flex>
          {!row.adminSignedIn && <ResendInvitationButton workspaceId={row.workspaceId} />}
        </Flex>
      ),
    },
  ];

  return (
    <div className={phone.phone}>
      <DataTable<WorkspaceLoadRow>
        label="Workspaces"
        columns={columns}
        rows={rows}
        rowKey={(row) => row.workspaceId}
        loading={loading}
        sort={sort}
        onSortChange={onSortChange}
        // The exact sum of the widths, or antd stretches the columns.
        scrollX={columns.reduce((total, column) => total + Number(column.width), 0)}
        stacked
      />
    </div>
  );
}
